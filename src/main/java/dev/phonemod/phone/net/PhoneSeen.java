package dev.phonemod.phone.net;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.phonemod.phone.Phone;
import dev.phonemod.phone.data.Settings;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;

public final class PhoneSeen {
   private static final Map<UUID, PhoneSeen.Holding> OTHERS = new ConcurrentHashMap<>();
   private static final Map<Integer, PhoneSeen.Holding> BY_ENTITY = new ConcurrentHashMap<>();
   private static int sentState = -1;
   private static int sentCase;
   private static String cachedAddress;
   private static String cachedHash;
   private static String sentSrv = "";
   private static long sentAt;

   private PhoneSeen() {
   }

   public static void handle(Frames.Frame f) {
      if (f.type().equals("pstates")) {
         OTHERS.clear();

         for (JsonElement e : f.json().getAsJsonArray("list")) {
            put(e.getAsJsonObject());
         }
      } else if (f.type().equals("pstate")) {
         put(f.json());
      } else if (f.type().equals("disconnected") || f.type().equals("welcome")) {
         OTHERS.clear();
         BY_ENTITY.clear();
         sentState = -1;
      }
   }

   private static void put(JsonObject o) {
      String raw = o.has("uuid") && o.get("uuid").isJsonPrimitive() ? o.get("uuid").getAsString() : null;
      UUID u;
      try {
         u = raw == null ? null : UUID.fromString(raw);
      } catch (IllegalArgumentException malformed) {
         u = null;
      }
      if (u == null) return;
      int s = o.has("s") ? o.get("s").getAsInt() : 0;
      int c = o.has("case") ? o.get("case").getAsInt() : -2613206;
      if (s == 0) {
         OTHERS.remove(u);
      } else {
         OTHERS.put(u, new PhoneSeen.Holding(s, c, u));
      }
   }

   public static int myState() {
      return switch (Phone.get().mode()) {
         case AWAY -> 0;
         case HELD -> 1;
         case FOCUS -> 2;
      };
   }

   public static PhoneSeen.Holding of(UUID uuid) {
      Minecraft mc = Minecraft.getInstance();
      if (mc.player != null && mc.player.getUUID().equals(uuid)) {
         int s = myState();
         return s == 0 ? null : new PhoneSeen.Holding(s, Settings.get().caseColor, uuid);
      } else {
         return OTHERS.get(uuid);
      }
   }

   public static void rememberEntity(int id, PhoneSeen.Holding h) {
      if (h == null) {
         BY_ENTITY.remove(id);
      } else {
         BY_ENTITY.put(id, h);
      }
   }

   public static PhoneSeen.Holding forEntity(int id) {
      return Phone.get().inWorld() ? BY_ENTITY.get(id) : null;
   }

   public static void tick() {
      Minecraft mc = Minecraft.getInstance();
      String srv = null;
      if (Settings.get().shareServer && mc.getCurrentServer() != null && mc.level != null) {
         String address = mc.getCurrentServer().ip;
         if (!address.equals(cachedAddress)) {
            cachedHash = hash(address.toLowerCase(java.util.Locale.ROOT));
            cachedAddress = address;
         }
         srv = cachedHash;
      } else {
         cachedHash = cachedAddress = null;
      }
      if (!RelayClient.get().connected()) {
         if (mc.level == null) BY_ENTITY.clear();
         return;
      }

      int state = srv == null ? 0 : myState();
      int caseColor = Settings.get().caseColor;
      long now = System.currentTimeMillis();
      boolean changed = state != sentState || caseColor != sentCase || !Objects.equals(srv, sentSrv);
      if (changed || now - sentAt >= 60000L) {
         JsonObject o = RelayClient.msg("pstate");
         o.addProperty("s", state);
         o.addProperty("case", caseColor);
         if (srv != null) {
            o.addProperty("srv", srv);
         }

         if (RelayClient.get().send(o, null, srv == null ? null : () -> Settings.get().shareServer)) {
            sentState = state;
            sentCase = caseColor;
            sentSrv = srv;
            sentAt = now;
         }

         if (mc.level == null) {
            BY_ENTITY.clear();
         }
      }
   }

   private static String hash(String s) {
      try {
         byte[] d = MessageDigest.getInstance("SHA-256").digest(("phone:" + s).getBytes(StandardCharsets.UTF_8));
         return HexFormat.of().formatHex(d, 0, 12);
      } catch (Exception var2) {
         return null;
      }
   }

   public record Holding(int state, int caseColor, UUID uuid) {
   }
}
