package dev.phonemod.phone.apps;

import dev.phonemod.phone.Ids;
import dev.phonemod.phone.api.App;
import dev.phonemod.phone.ui.G;
import java.util.Arrays;
import java.util.List;
import net.minecraft.resources.Identifier;

public final class AppStoreChecks {
   private static final class Entry extends App {
      private final String id;
      private final String name;
      private final String developer;
      private final String description;
      private final String category;
      private final String version;
      private final List<String> permissions;

      Entry(String id, String name, String developer, String description, String category) {
         this(id, name, developer, description, category, "2.3",
            Arrays.asList("Camera", null, "", "Audio\ncapture", "safe\u202E label"));
      }

      Entry(String id, String name, String developer, String description, String category, String version, List<String> permissions) {
         this.id = id;
         this.name = name;
         this.developer = developer;
         this.description = description;
         this.category = category;
         this.version = version;
         this.permissions = permissions;
      }

      @Override public String id() { return this.id; }
      @Override public String name() { return this.name; }
      @Override public String developer() { return this.developer; }
      @Override public String description() { return this.description; }
      @Override public String category() { return this.category; }
      @Override public String version() { return this.version; }
      @Override public List<String> permissions() { return this.permissions; }
      @Override public Identifier icon() { return Ids.of("textures/app/other.png"); }
      @Override public void render(G g, int mx, int my, float pt) {}
   }

   public static void run() {
      App tasks = new TasksApp();
      App calculator = new CalculatorApp();
      App stats = new StatsApp();
      App extension = new Entry("weather_tools", "Cloud Watch", "North Studio", "Local weather widgets", "Lifestyle");
      App uncategorized = new Entry("other", "Other", null, null, null, null, null);

      assert AppStoreApp.matches(tasks, "CHECKLIST", "All");
      assert AppStoreApp.matches(tasks, "tasks", "productivity");
      assert !AppStoreApp.matches(tasks, "tasks", "Utilities");
      assert AppStoreApp.matches(calculator, "NoxPhone+", "Utilities");
      assert AppStoreApp.matches(stats, "minecraft", "Utilities");
      assert AppStoreApp.matches(new WaypointsApp(), "coordinates", "Utilities");
      assert AppStoreApp.matches(extension, "north studio", "All");
      assert AppStoreApp.matches(extension, "weather", "Lifestyle");
      assert AppStoreApp.matches(extension, "2.3", "All");
      assert AppStoreApp.matches(extension, "camera", "All");
      assert !AppStoreApp.matches(extension, "weather", "Productivity");
      assert !AppStoreApp.matches(extension, "missing", "All");
      assert AppStoreApp.matches(uncategorized, "other", null);
      assert AppStoreApp.declarations(extension).equals(List.of("Camera", "Audio capture", "safe label"));
      assert AppStoreApp.declarations(new WaypointsApp()).contains("Minecraft coordinates (explicit save)");
      assert AppStoreApp.declarations(calculator).isEmpty();
      assert AppStoreApp.categories(List.of(tasks, calculator, extension, uncategorized))
         .equals(List.of("All", "Lifestyle", "Other", "Productivity", "Utilities"));
      System.out.println("PASS App Store metadata search and categories");
   }
}
