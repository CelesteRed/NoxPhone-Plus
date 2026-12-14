package dev.phonemod.phone.media;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.phonemod.phone.data.Json;
import dev.phonemod.phone.data.Settings;
import java.awt.image.BufferedImage;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

public final class Skins {
   private static final Map<UUID, Skins.Skin> SKINS = new ConcurrentHashMap<>();
   private static final Map<UUID, Boolean> LOADING = new ConcurrentHashMap<>();

   private Skins() {
   }

   public static Identifier texture(UUID uuid) {
      if (uuid == null) {
         return null;
      } else {
         Skins.Skin s = get(uuid);
         return s != null && s.uploaded ? s.tex.id : null;
      }
   }

   public static Skins.Skin get(UUID uuid) {
      if (uuid == null) {
         return null;
      } else {
         Skins.Skin s = SKINS.get(uuid);
         if (s != null) {
            return s;
         } else {
            if (Settings.get().offlineMode) return null;
            if (LOADING.putIfAbsent(uuid, Boolean.TRUE) == null) {
               Images.WORKER.submit(() -> load(uuid));
            }

            return null;
         }
      }
   }

   private static void load(UUID uuid) {
      try {
         try {
            String id = uuid.toString().replace("-", "");
            Path cache = Json.dir("cache").resolve("skin_" + id + ".png");
            Path meta = Json.dir("cache").resolve("skin_" + id + ".slim");
            byte[] png;
            boolean slim;
            if (Files.exists(cache) && System.currentTimeMillis() - Files.getLastModifiedTime(cache).toMillis() < 86400000L) {
               png = MediaLimits.file(cache, 256 * 1024);
               slim = Files.exists(meta);
            } else {
               if (Settings.get().offlineMode) return;
               byte[] response = Settings.internet().get(URI.create("https://sessionserver.mojang.com/session/minecraft/profile/" + id), 128 * 1024);
               JsonObject profile = JsonParser.parseString(new String(response, StandardCharsets.UTF_8)).getAsJsonObject();
               String b64 = profile.getAsJsonArray("properties").get(0).getAsJsonObject().get("value").getAsString();
               JsonObject textures = JsonParser.parseString(new String(Base64.getDecoder().decode(b64), StandardCharsets.UTF_8))
                  .getAsJsonObject()
                  .getAsJsonObject("textures");
               if (textures == null || !textures.has("SKIN")) {
                  fallback(uuid);
                  return;
               }

               JsonObject skin = textures.getAsJsonObject("SKIN");
               String url = skin.get("url").getAsString().replace("http://", "https://");
               slim = skin.has("metadata") && skin.getAsJsonObject("metadata").has("model");
               URI texture = URI.create(url);
               if (!"textures.minecraft.net".equalsIgnoreCase(texture.getHost())) throw new IllegalArgumentException("Unexpected skin host");
               png = Settings.internet().get(texture, 256 * 1024);
               Files.write(cache, png);
               if (slim) {
                  Files.writeString(meta, "1");
               } else {
                  Files.deleteIfExists(meta);
               }
            }

            BufferedImage bi = Images.decode(png);
            int[] px = new int[4096];
            int h = Math.min(64, bi.getHeight());

            for (int y = 0; y < h; y++) {
               for (int x = 0; x < 64; x++) {
                  px[y * 64 + x] = bi.getRGB(x, y);
               }
            }

            if (bi.getHeight() == 32) {
               legacy(px);
            }

            notchHack(px);
            publish(uuid, px, slim);
         } catch (Exception var16) {
            if (!Settings.get().offlineMode) fallback(uuid);
         }
      } finally {
         LOADING.remove(uuid);
      }
   }

   private static void legacy(int[] px) {
      for (int y = 16; y < 32; y++) {
         for (int x = 0; x < 16; x++) {
            px[(y + 32) * 64 + x + 16] = px[y * 64 + x];
         }
      }

      for (int y = 16; y < 32; y++) {
         for (int x = 40; x < 56; x++) {
            px[(y + 32) * 64 + x - 8] = px[y * 64 + x];
         }
      }
   }

   private static void notchHack(int[] px) {
      for (int y = 0; y < 16; y++) {
         for (int x = 32; x < 64; x++) {
            if (px[y * 64 + x] >>> 24 < 128) {
               return;
            }
         }
      }

      for (int y = 0; y < 16; y++) {
         for (int xx = 32; xx < 64; xx++) {
            px[y * 64 + xx] = 0;
         }
      }
   }

   private static void fallback(UUID uuid) {
      int[] px = new int[4096];
      Arrays.fill(px, 0);
      int skin = -3762560;
      int shirt = -16734040;
      int pants = -12895345;
      int hair = -12966896;
      int eye = -11912536;

      for (int y = 0; y < 64; y++) {
         for (int x = 0; x < 64; x++) {
            int c = 0;
            if (y < 16 && x < 32) {
               c = skin;
            }

            if (y < 8 && x >= 8 && x < 24) {
               c = hair;
            }

            if (y >= 8 && y < 10 && x < 32) {
               c = hair;
            }

            if (y >= 16 && y < 32 && x >= 16 && x < 40) {
               c = shirt;
            }

            if (y >= 16 && y < 32 && x >= 40 && x < 56) {
               c = y < 20 ? shirt : skin;
            }

            if (y >= 16 && y < 32 && x < 16) {
               c = pants;
            }

            if (y >= 48 && x >= 16 && x < 32) {
               c = pants;
            }

            if (y >= 48 && x >= 32 && x < 48) {
               c = y < 52 ? shirt : skin;
            }

            if (c != 0) {
               px[y * 64 + x] = c;
            }
         }
      }

      px[778] = px[777] = eye;
      px[781] = px[782] = eye;
      publish(uuid, px, false);
      LOADING.remove(uuid);
   }

   private static void publish(UUID uuid, int[] px, boolean slim) {
      Skins.Skin s = new Skins.Skin(px, slim, new DynImage("skin_" + uuid.toString().substring(0, 8)));
      SKINS.put(uuid, s);
      Minecraft.getInstance().execute(() -> {
         s.tex.set(px, 64, 64);
         s.uploaded = true;
      });
   }

   public static final class Skin {
      public final int[] pixels;
      public final boolean slim;
      final DynImage tex;
      volatile boolean uploaded;

      Skin(int[] px, boolean slim, DynImage tex) {
         this.pixels = px;
         this.slim = slim;
         this.tex = tex;
      }
   }
}
