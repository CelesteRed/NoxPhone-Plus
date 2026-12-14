package dev.phonemod.phone.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.fabricmc.loader.api.FabricLoader;

public final class Json {
   public static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
   public static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
      Thread t = new Thread(r, "phone-io");
      t.setDaemon(true);
      return t;
   });

   private Json() {
   }

   public static Path dir() {
      Path p = FabricLoader.getInstance().getGameDir().resolve("phone");

      try {
         Files.createDirectories(p);
      } catch (IOException var2) {
      }

      return p;
   }

   public static Path dir(String sub) {
      Path p = dir().resolve(sub);

      try {
         Files.createDirectories(p);
      } catch (IOException var3) {
      }

      return p;
   }

   public static <T> T read(Path file, Type type, T fallback) {
      try {
         if (!Files.exists(file)) {
            return fallback;
         } else {
            T t = GSON.fromJson(Files.readString(file), type);
            return t == null ? fallback : t;
         }
      } catch (Exception var6) {
         System.err.println("[phone] Could not read local data");

         try {
            Files.copy(file, file.resolveSibling(file.getFileName() + ".broken-" + System.currentTimeMillis()));
         } catch (Exception var5) {
         }

         return fallback;
      }
   }

   public static void writeAsync(Path file, Object value) {
      String json = GSON.toJson(value);
      IO.submit(() -> {
         try {
            Files.createDirectories(file.getParent());
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(tmp, json);
            try {
               Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (java.nio.file.AtomicMoveNotSupportedException unsupported) {
               Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            }
         } catch (IOException var3) {
            System.err.println("[phone] Could not save local data");
         }
      });
   }
}
