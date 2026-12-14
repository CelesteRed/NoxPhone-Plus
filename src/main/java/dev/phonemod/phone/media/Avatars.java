package dev.phonemod.phone.media;

import com.google.gson.JsonObject;
import dev.phonemod.phone.data.Json;
import dev.phonemod.phone.net.RelayClient;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

public final class Avatars {
   private static final int SIZE = 128;
   private static final Map<String, Long> VERSIONS = new ConcurrentHashMap<>();
   private static final Map<String, Avatars.Pending> CUSTOM = new ConcurrentHashMap<>();
   private static final Map<String, Long> REQUESTED = new ConcurrentHashMap<>();
   private static final Map<UUID, Avatars.Round> ROUND = new ConcurrentHashMap<>();
   private static final Map<UUID, Avatars.Round> SQUARE = new ConcurrentHashMap<>();

   private Avatars() {
   }

   public static void version(String uuid, long av) {
      if (uuid != null) {
         Long old = VERSIONS.put(uuid, av);
         if (old == null || old != av) {
            if (av == 0L) {
               CUSTOM.remove(uuid);
            } else {
               load(uuid, av);
            }
         }
      }
   }

   public static long version(String uuid) {
      return VERSIONS.getOrDefault(uuid, 0L);
   }

   private static Path cacheFile(String uuid, long av) {
      return Json.dir(dev.phonemod.phone.data.Settings.get().relayFile("cache", "")).resolve("avatar_" + uuid.replace("-", "") + "_" + av + ".img");
   }

   private static void load(String uuid, long av) {
      Path p = cacheFile(uuid, av);
      if (Files.exists(p)) {
         Images.WORKER.submit(() -> {
            try {
               decoded(uuid, av, MediaLimits.file(p, MediaLimits.IMAGE_BYTES));
            } catch (Exception var5x) {
            }
         });
      } else {
         Long asked = REQUESTED.get(uuid + av);
         if (asked == null || System.currentTimeMillis() - asked >= 30000L) {
            REQUESTED.put(uuid + av, System.currentTimeMillis());
            JsonObject o = RelayClient.msg("get_avatar");
            o.addProperty("uuid", uuid);
            RelayClient.get().send(o, null);
         }
      }
   }

   public static void received(String uuid, long av, byte[] data) {
      VERSIONS.put(uuid, av);
      if (av != 0L && data.length != 0) {
         Images.WORKER.submit(() -> {
            try {
               Files.write(cacheFile(uuid, av), data);
               decoded(uuid, av, data);
            } catch (Exception var5) {
               System.err.println("[phone] bad picture for " + uuid + ": " + var5);
            }
         });
      } else {
         CUSTOM.remove(uuid);
      }
   }

   private static void decoded(String uuid, long av, byte[] data) throws Exception {
      BufferedImage src = Images.decode(data);
      CUSTOM.put(uuid, new Avatars.Pending(av, square(src, 128)));
   }

   static int[] square(BufferedImage src, int size) {
      return square(src, size, 1.0F, 0.5F, 0.5F);
   }

   static int[] square(BufferedImage src, int size, float zoom, float fx, float fy) {
      int w = src.getWidth();
      int h = src.getHeight();
      int s = Math.max(1, Math.round(Math.min(w, h) / Math.max(1.0F, zoom)));
      int sx = Math.max(0, Math.min(w - s, Math.round(fx * w - s / 2.0F)));
      int sy = Math.max(0, Math.min(h - s, Math.round(fy * h - s / 2.0F)));
      BufferedImage out = new BufferedImage(size, size, 1);
      Graphics2D g = out.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
      g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
      g.drawImage(src, 0, 0, size, size, sx, sy, sx + s, sy + s, null);
      g.dispose();
      return out.getRGB(0, 0, size, size, null, 0, size);
   }

   public static void setMine(Path photo) {
      setMine(photo, 1.0F, 0.5F, 0.5F);
   }

   public static void setMine(Path photo, float zoom, float fx, float fy) {
      long session = RelayClient.get().sessionId();
      Images.WORKER.submit(() -> {
         try {
            byte[] jpg = new byte[0];
            if (photo != null) {
               byte[] raw = Video.isVideo(photo) ? Video.poster(photo) : MediaLimits.file(photo, MediaLimits.IMAGE_BYTES);
               int[] px = square(Images.decode(raw), 256, zoom, fx, fy);
               jpg = Images.jpeg(Images.fromPixels(px, 256, 256), 0.85F);
            }

            byte[] send = jpg;
            Minecraft.getInstance().execute(() -> {
               RelayClient.get().sendForSession(session, RelayClient.msg("set_avatar"), send);
            });
            String me = Minecraft.getInstance().getUser().getProfileId().toString();
            long temp = photo == null ? 0L : -System.currentTimeMillis();
            if (photo == null) {
               VERSIONS.put(me, 0L);
               CUSTOM.remove(me);
            } else {
               VERSIONS.put(me, temp);
               CUSTOM.put(me, new Avatars.Pending(temp, square(Images.decode(send), 128)));
            }
         } catch (Exception var9) {
            System.err.println("[phone] couldn't set picture: " + var9);
         }
      });
   }

   public static void mineSaved(long av) {
      String me = Minecraft.getInstance().getUser().getProfileId().toString();
      Avatars.Pending p = CUSTOM.get(me);
      VERSIONS.put(me, av);
      if (p != null) {
         CUSTOM.put(me, new Avatars.Pending(av, p.px));
      }
   }

   public static boolean hasCustom(String uuid) {
      return CUSTOM.containsKey(uuid);
   }

   public static Identifier round(UUID id) {
      return pic(id, false);
   }

   public static Identifier square(UUID id) {
      return pic(id, true);
   }

   private static Identifier pic(UUID id, boolean square) {
      if (id == null) {
         return null;
      } else {
         Avatars.Round r = square ? SQUARE.computeIfAbsent(id, u -> new Avatars.Round(u, "sq_")) : ROUND.computeIfAbsent(id, Avatars.Round::new);
         Avatars.Pending custom = CUSTOM.get(id.toString());
         Skins.Skin skin = custom == null ? Skins.get(id) : null;
         String key = custom != null ? "c" + custom.version : (skin != null ? "s" : "");
         if (!key.isEmpty() && !key.equals(r.key) && !r.busy) {
            r.busy = true;
            int[] src = custom != null ? custom.px : null;
            int[] skinPx = skin != null ? skin.pixels : null;
            Images.WORKER.submit(() -> {
               int[] raw = src != null ? src : face(skinPx);
               int[] out = square ? roundedSquare(raw) : mask(raw);
               Minecraft.getInstance().execute(() -> {
                  r.img.set(out, 128, 128);
                  r.key = key;
                  r.busy = false;
               });
            });
         }

         return r.img.ready() ? r.img.id : null;
      }
   }

   private static int[] face(int[] skin) {
      int[] out = new int[16384];
      int cell = 16;

      for (int y = 0; y < 128; y++) {
         for (int x = 0; x < 128; x++) {
            int sx = x / cell;
            int sy = y / cell;
            int c = skin[(8 + sy) * 64 + 8 + sx] | 0xFF000000;
            int hat = skin[(8 + sy) * 64 + 40 + sx];
            if (hat >>> 24 > 16) {
               c = hat | 0xFF000000;
            }

            out[y * 128 + x] = c;
         }
      }

      return out;
   }

   private static int[] roundedSquare(int[] px) {
      int[] out = new int[16384];
      float r = 17.92F;

      for (int y = 0; y < 128; y++) {
         for (int x = 0; x < 128; x++) {
            float cx = Math.max(r, Math.min(128.0F - r, x + 0.5F));
            float cy = Math.max(r, Math.min(128.0F - r, y + 0.5F));
            float dx = x + 0.5F - cx;
            float dy = y + 0.5F - cy;
            float a = Math.max(0.0F, Math.min(1.0F, r - (float)Math.sqrt(dx * dx + dy * dy) + 0.5F));
            int p = px[y * 128 + x];
            out[y * 128 + x] = (int)(a * 255.0F) << 24 | p & 16777215;
         }
      }

      return out;
   }

   private static int[] mask(int[] px) {
      int[] out = new int[16384];
      float r = 64.0F;
      float c = 64.0F;

      for (int y = 0; y < 128; y++) {
         for (int x = 0; x < 128; x++) {
            float dx = x + 0.5F - c;
            float dy = y + 0.5F - c;
            float d = (float)Math.sqrt(dx * dx + dy * dy);
            float a = Math.max(0.0F, Math.min(1.0F, r - d + 0.5F));
            int p = px[y * 128 + x];
            out[y * 128 + x] = (int)(a * 255.0F) << 24 | p & 16777215;
         }
      }

      return out;
   }

   private record Pending(long version, int[] px) {
   }

   private static final class Round {
      final DynImage img;
      String key = "";
      boolean busy;

      Round(UUID id) {
         this(id, "face_");
      }

      Round(UUID id, String prefix) {
         this.img = new DynImage(prefix + id.toString().substring(0, 8), true);
      }
   }
}
