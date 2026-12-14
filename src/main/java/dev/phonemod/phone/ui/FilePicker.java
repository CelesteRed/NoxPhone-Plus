package dev.phonemod.phone.ui;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Util;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

public final class FilePicker {
   private static volatile boolean open;

   private FilePicker() {
   }

   public static boolean busy() {
      return open;
   }

   public static void open(String title, String[] patterns, String description, Consumer<Path> done, Runnable failed) {
      if (!open) {
         open = true;
         Thread t = new Thread(() -> {
            String chosen = null;
            boolean ok = true;

            try (MemoryStack stack = MemoryStack.stackPush()) {
               PointerBuffer filters = stack.mallocPointer(patterns.length);

               for (String p : patterns) {
                  filters.put(stack.UTF8(p));
               }

               filters.flip();
               String home = System.getProperty("user.home") + File.separator;
               chosen = TinyFileDialogs.tinyfd_openFileDialog(title, home, filters, description, false);
            } catch (Throwable var20) {
               ok = false;
               System.err.println("[phone] file picker: " + var20);
            } finally {
               open = false;
            }

            String path = chosen;
            boolean worked = ok;
            Minecraft.getInstance().execute(() -> {
               if (!worked) {
                  if (failed != null) {
                     failed.run();
                  }
               } else if (path != null) {
                  Path px = Path.of(path);
                  if (Files.isRegularFile(px)) {
                     done.accept(px);
                  }
               }
            });
         }, "phone-file-picker");
         t.setDaemon(true);
         t.start();
      }
   }

   public static void reveal(Path dir) {
      try {
         Util.getPlatform().openPath(dir);
      } catch (Throwable var2) {
      }
   }
}
