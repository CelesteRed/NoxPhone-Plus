package dev.phonemod.phone.ui;

import dev.phonemod.phone.Ids;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.resources.Identifier;

public final class Emoji {
   public static final Identifier ATLAS = Ids.of("textures/emoji/atlas.png");
   public static final List<String> CATEGORIES = List.of("recent", "smileys", "people", "hearts", "nature", "food", "activity");
   public static final Map<String, String> TITLES = Map.of(
      "recent",
      "FREQUENTLY USED",
      "smileys",
      "SMILEYS & EMOTION",
      "people",
      "PEOPLE & BODY",
      "hearts",
      "HEARTS & SYMBOLS",
      "nature",
      "ANIMALS & NATURE",
      "food",
      "FOOD & DRINK",
      "activity",
      "ACTIVITIES & OBJECTS"
   );
   private static final Map<Integer, Emoji.Entry> BY_CP = new HashMap<>();
   private static final Map<String, List<Emoji.Entry>> BY_CAT = new LinkedHashMap<>();
   private static int cols = 16;
   private static int size = 64;
   private static int atlasW = 1024;
   private static int atlasH = 64;

   private Emoji() {
   }

   public static Emoji.Entry get(int cp) {
      return BY_CP.get(cp);
   }

   public static boolean isJoiner(int cp) {
      return cp == 65039 || cp == 65038 || cp == 8205 || cp >= 127995 && cp <= 127999;
   }

   public static List<Emoji.Entry> category(String c) {
      return BY_CAT.getOrDefault(c, List.of());
   }

   public static List<Emoji.Entry> search(String q) {
      String s = q.toLowerCase(Locale.ROOT).trim();
      List<Emoji.Entry> out = new ArrayList<>();

      for (List<Emoji.Entry> l : BY_CAT.values()) {
         for (Emoji.Entry e : l) {
            if (e.name.contains(s)) {
               out.add(e);
            }
         }
      }

      return out;
   }

   public static void draw(G g, Emoji.Entry e, float x, float y, float sz) {
      int u = e.index % cols * size;
      int v = e.index / cols * size;
      g.region(ATLAS, x, y, sz, sz, u, v, size, size, atlasW, atlasH);
   }

   static {
      try (InputStream in = Emoji.class.getResourceAsStream("/assets/phone/emoji.txt")) {
         if (in != null) {
            BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            int count = 0;

            String line;
            while ((line = r.readLine()) != null) {
               if (!line.startsWith("#") && !line.isBlank()) {
                  String[] p = line.split(" ", 4);
                  if (p[0].equals("cols")) {
                     cols = Integer.parseInt(p[1]);
                     size = Integer.parseInt(p[3].split(" ")[0]);
                     count = Integer.parseInt(line.substring(line.lastIndexOf(32) + 1));
                  } else {
                     Emoji.Entry e = new Emoji.Entry(Integer.parseInt(p[0], 16), Integer.parseInt(p[1]), p[2], p.length > 3 ? p[3] : "");
                     BY_CP.put(e.codepoint, e);
                     BY_CAT.computeIfAbsent(e.category, k -> new ArrayList<>()).add(e);
                  }
               }
            }

            atlasW = cols * size;
            atlasH = (count + cols - 1) / cols * size;
         }
      } catch (Exception var8) {
         System.err.println("[phone] emoji list failed: " + var8);
      }
   }

   public record Entry(int codepoint, int index, String category, String name) {
      public String text() {
         return new String(Character.toChars(this.codepoint));
      }
   }
}
