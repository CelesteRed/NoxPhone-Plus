package dev.phonemod.phone.net;

import com.google.gson.JsonObject;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.Strictness;
import java.nio.ByteBuffer;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

public final class Frames {
   public static final int MAX_FRAME = 4194304;
   static final int MEDIA_CHUNK = 512 * 1024;
   private static final int MAX_JSON = 512 * 1024;
   private static final Gson JSON = new GsonBuilder().setStrictness(Strictness.STRICT).create();

   private Frames() {
   }

   public static Frames.Frame read(DataInputStream in) throws IOException {
      int total = in.readInt();
      if (total >= 4 && total <= MAX_FRAME) {
         int jsonLen = in.readInt();
         if (jsonLen > 0 && jsonLen <= MAX_JSON && jsonLen <= total - 4) {
            byte[] js = new byte[jsonLen];
            in.readFully(js);
            JsonObject o;
            try {
               String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(js)).toString();
               o = JSON.fromJson(text, JsonObject.class);
               if (o == null || !o.has("t") || !o.get("t").getAsJsonPrimitive().isString()
                  || o.get("t").getAsString().isBlank() || o.get("t").getAsString().length() > 64) {
                  throw new IOException("Invalid frame type");
               }
            } catch (RuntimeException malformed) {
               throw new IOException("Invalid frame JSON");
            }
            int size = total - 4 - jsonLen;
            String type = o.get("t").getAsString();
            if ("a".equals(type) && size > 24000 || "pg_audio".equals(type) && size > 1275
                || "pg_screen".equals(type) && size > MEDIA_CHUNK || "media".equals(type) && size > MEDIA_CHUNK) {
               throw new IOException("Oversized media packet");
            }
            byte[] data = new byte[size];
            in.readFully(data);
            return new Frames.Frame(o, data);
         } else {
            throw new IOException("bad json length " + jsonLen);
         }
      } else {
         throw new IOException("bad frame length " + total);
      }
   }

   public static void write(DataOutputStream out, JsonObject json, byte[] data) throws IOException {
      byte[] js = json.toString().getBytes(StandardCharsets.UTF_8);
      int dl = data == null ? 0 : data.length;
      if (js.length > MAX_JSON || dl > MAX_FRAME - 4 - js.length) throw new IOException("Frame too large");
      out.writeInt(4 + js.length + dl);
      out.writeInt(js.length);
      out.write(js);
      if (dl > 0) {
         out.write(data);
      }

      out.flush();
   }

   public record Frame(JsonObject json, byte[] data) {
      public String type() {
         return this.json.has("t") ? this.json.get("t").getAsString() : "";
      }

      public String str(String k) {
         return this.json.has(k) && this.json.get(k).isJsonPrimitive() ? this.json.get(k).getAsString() : null;
      }

      public boolean bool(String k) {
         return this.json.has(k) && this.json.get(k).isJsonPrimitive() && this.json.get(k).getAsBoolean();
      }
   }
}
