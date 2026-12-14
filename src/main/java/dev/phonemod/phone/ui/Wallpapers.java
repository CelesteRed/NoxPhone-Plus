package dev.phonemod.phone.ui;

import dev.phonemod.phone.Ids;
import dev.phonemod.phone.data.Json;
import dev.phonemod.phone.media.DynImage;
import dev.phonemod.phone.media.Images;
import dev.phonemod.phone.media.Photos;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

public final class Wallpapers {
   public static final int TEX_W = 540;
   public static final int TEX_H = 1140;
   public static final List<String> BUILT_IN = List.of("meadow", "aurora", "sunset", "ocean", "nether", "end", "cherry", "midnight");

   private Wallpapers() {
   }

   public static String label(String id) {
      return Character.toUpperCase(id.charAt(0)) + id.substring(1);
   }

   public static Path dir() {
      return Json.dir("wallpapers");
   }

   public static List<Path> custom() {
      List<Path> out = new ArrayList<>();

      try (Stream<Path> s = Files.list(dir())) {
         s.filter(p -> {
            String n = p.getFileName().toString().toLowerCase();
            return n.endsWith(".png") || n.endsWith(".jpg") || n.endsWith(".jpeg");
         }).sorted(Comparator.reverseOrder()).forEach(out::add);
      } catch (Exception var6) {
      }

      return out;
   }

   public static void draw(G g, String ref, int x, int y, int w, int h) {
      if (ref == null || !ref.startsWith("p:") && !ref.startsWith("f:")) {
         String id = ref != null && ref.startsWith("w:") ? ref.substring(2) : "meadow";
         if (!BUILT_IN.contains(id)) {
            id = "meadow";
         }

         g.cover(Ids.of("textures/wallpaper/" + id + ".png"), x, y, w, h, 540, 1140);
      } else {
         Path file = ref.startsWith("f:") ? dir().resolve(ref.substring(2)) : Photos.photo(ref.substring(2));
         DynImage img = Images.file(file, ref.startsWith("f:") ? 2280 : 1140);
         if (img != null) {
            g.cover(img.id, x, y, w, h, img.width(), img.height());
         } else {
            g.fill(x, y, w, h, -14671840);
         }
      }
   }
}
