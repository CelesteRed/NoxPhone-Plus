package dev.phonemod.phone.media;

import dev.phonemod.phone.data.Json;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import javax.imageio.ImageIO;

public final class Photos {
   private static final DateTimeFormatter NAME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");
   private static List<Path> cache;

   private Photos() {
   }

   public static Path dir() {
      return Json.dir("photos");
   }

   public static Path mediaDir() {
      return Json.dir(dev.phonemod.phone.data.Settings.get().relayFile("media", ""));
   }

   public static synchronized List<Path> list() {
      if (cache == null) {
         List<Path> l = new ArrayList<>();

         try (Stream<Path> s = Files.list(dir())) {
            s.filter(p -> {
               String n = p.getFileName().toString().toLowerCase();
               return n.endsWith(".png") || n.endsWith(".jpg") || n.endsWith(".pvid");
            }).forEach(l::add);
         } catch (IOException var6) {
         }

         l.sort((a, b) -> b.getFileName().toString().compareTo(a.getFileName().toString()));
         cache = l;
      }

      return cache;
   }

   public static synchronized void refresh() {
      cache = null;
   }

   public static List<Path> images() {
      List<Path> out = new ArrayList<>();

      for (Path p : list()) {
         if (!Video.isVideo(p)) {
            out.add(p);
         }
      }

      return out;
   }

   public static Path save(Images.Pixels p) throws IOException {
      String base = LocalDateTime.now().format(NAME);
      Path f = dir().resolve(base + ".png");
      int n = 1;

      while (Files.exists(f)) {
         f = dir().resolve(base + "_" + n++ + ".png");
      }

      ImageIO.write(Images.fromPixels(p.argb(), p.w(), p.h()), "png", f.toFile());
      refresh();
      return f;
   }

   public static void delete(Path p) {
      try {
         Files.deleteIfExists(p);
      } catch (IOException var2) {
      }

      Images.forget(p);
      refresh();
   }

   public static Path photo(String name) {
      return dir().resolve(name);
   }
}
