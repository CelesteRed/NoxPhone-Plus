package dev.phonemod.phone.apps;

import dev.phonemod.phone.Phone;
import dev.phonemod.phone.api.App;
import dev.phonemod.phone.data.Settings;
import dev.phonemod.phone.ui.G;
import dev.phonemod.phone.ui.TextField;
import dev.phonemod.phone.ui.Theme;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;

public final class AppStoreApp extends BaseApp {
   private static final String ALL = "All";
   private final TextField search = new TextField("Search apps");
   private String installing;
   private String category = ALL;
   private long installStart;
   private App selected;

   public AppStoreApp() {
      super("appstore", "App Store");
   }

   @Override
   protected void draw(G g, int mx, int my, float pt) {
      this.background(g);
      if (this.selected != null) {
         this.drawDetails(g, this.selected);
         return;
      }

      List<App> store = new ArrayList<>();

      for (App a : Phone.get().allApps()) {
         if (Phone.get().isStoreApp(a.id())) {
            store.add(a);
         }
      }

      store.sort(Comparator.comparing(App::name, String.CASE_INSENSITIVE_ORDER).thenComparing(App::id));
      List<String> categories = categories(store);
      if (!categories.contains(this.category)) this.category = ALL;
      List<App> filtered = store.stream().filter(a -> matches(a, this.search.text, this.category)).toList();

      this.viewTop = 82;
      int y = this.viewTop + 4 - (int)this.scroll;
      g.clip(0, this.viewTop, G.W, G.H - 6 - this.viewTop);
      if (store.isEmpty()) {
         g.center("No apps available", G.W / 2.0F, y + 40, Theme.sub(), 0.8F);
         int ty = y + 58;

         for (String l : g.wrap("Apps come from other mods. Install the Rail Runners mod to get Rail Runners here.", G.W - 30, 0.55F)) {
            g.center(l, G.W / 2.0F, ty, Theme.sub(), 0.55F);
            ty += 8;
         }
      } else if (filtered.isEmpty()) {
         g.center("No matching apps", G.W / 2.0F, y + 40, Theme.sub(), 0.8F);
      }

      for (App ax : filtered) {
         g.round(10, y, G.W - 20, 74, 10, Theme.bg2());
         this.hit(10, y, G.W - 62, 74, () -> this.showDetails(ax));
         g.image(ax.icon(), 18.0F, y + 8, 36.0F, 36.0F, 128, 128);
         g.text(g.ellipsize(ax.name(), 80, 0.85F), 60.0F, y + 10, Theme.text(), 0.85F);
         g.text(g.ellipsize(ax.developer(), 80, 0.55F), 60.0F, y + 22, Theme.sub(), 0.55F);
         int ty = y + 50;

         for (String l : g.wrap(ax.description(), G.W - 76, 0.55F)) {
            if (ty > y + 66) {
               break;
            }

            g.text(l, 18.0F, ty, Theme.sub(), 0.55F);
            ty += 8;
         }
         g.right("INFO", G.W - 16, y + 60, -16087809, 0.45F);
         this.hit(G.W - 48, y + 50, 38, 20, () -> this.showDetails(ax));

         boolean inst = Settings.get().installed.contains(ax.id());
         boolean busy = ax.id().equals(this.installing);
         if (busy) {
            float p = Math.min(1.0F, (float)(System.currentTimeMillis() - this.installStart) / 1500.0F);
            g.circle(G.W - 32, y + 22, 8, Theme.line());
            g.round(G.W - 40, y + 21, (int)(16.0F * p), 2, 1, -16087809);
            if (p >= 1.0F) {
               Settings.get().installed.add(ax.id());
               Settings.get().save();
               this.installing = null;
               Phone.get().notify("App Store", ax.name() + " is on your Home Screen", null, ax.id(), () -> Phone.get().open(ax));
            }
         } else if (inst) {
            this.button(g, "OPEN", G.W - 52, y + 15, 36, 14, -16087809, -1, () -> Phone.get().open(ax));
            g.text("Remove", G.W - 50, y + 33, -50384, 0.5F);
            this.hit(G.W - 54, y + 31, 40, 10, () -> {
               Settings.get().installed.remove(ax.id());
               Settings.get().save();
            });
         } else {
            this.button(g, "GET", G.W - 52, y + 15, 36, 14, Theme.field(), -16087809, () -> {
               this.installing = ax.id();
               this.installStart = System.currentTimeMillis();
            });
         }

         y += 82;
      }

      this.contentHeight = filtered.size() * 82 + 10;
      g.unclip();
      g.fill(0, 0, G.W, this.viewTop, Theme.bg());
      g.text("Apps", 12.0F, 24.0F, Theme.text(), 1.6F);
      this.search.render(g, 10, 40, G.W - 20, 16, 0.68F);
      g.round(10, 60, G.W - 20, 16, 8, Theme.field());
      g.text("<", 16.0F, 64.0F, Theme.sub(), 0.7F);
      g.center(g.ellipsize("Category: " + this.category, G.W - 54, 0.6F), G.W / 2.0F, 64.0F, Theme.text(), 0.6F);
      g.text(">", G.W - 20.0F, 64.0F, Theme.sub(), 0.7F);
      this.hit(10, 60, 24, 16, () -> this.cycleCategory(categories, -1));
      this.hit(G.W - 34, 60, 24, 16, () -> this.cycleCategory(categories, 1));
   }

   private void drawDetails(G g, App app) {
      g.text("< Apps", 12.0F, 24.0F, -16087809, 0.75F);
      this.hit(8, 10, 52, 24, this::closeDetails);
      g.image(app.icon(), 16.0F, 42.0F, 36.0F, 36.0F, 128, 128);
      g.text(g.ellipsize(app.name(), G.W - 74, 0.9F), 60.0F, 49.0F, Theme.text(), 0.9F);
      g.text(g.ellipsize(app.developer(), G.W - 74, 0.55F), 60.0F, 64.0F, Theme.sub(), 0.55F);
      g.text(g.ellipsize(categoryOf(app) + " · " + safe(app.version(), 40), G.W - 74, 0.5F),
         60.0F, 76.0F, Theme.sub(), 0.5F);

      this.viewTop = 96;
      this.viewBottom = G.H - 32;
      int y = this.viewTop - (int)this.scroll;
      g.clip(0, this.viewTop, G.W, this.viewBottom - this.viewTop);
      g.text("ABOUT", 12.0F, y, Theme.sub(), 0.55F);
      y += 11;
      List<String> description = g.wrap(safe(app.description(), 400), G.W - 24, 0.58F);
      for (String line : description) {
         g.text(line, 12.0F, y, Theme.text(), 0.58F);
         y += 10;
      }

      y += 8;
      g.text("DECLARED PERMISSIONS", 12.0F, y, Theme.sub(), 0.55F);
      y += 11;
      List<String> permissions = declarations(app);
      if (permissions.isEmpty()) {
         g.text("None declared", 12.0F, y, Theme.text(), 0.58F);
         y += 10;
      } else {
         for (String permission : permissions) {
            for (String line : g.wrap("· " + permission, G.W - 24, 0.58F)) {
               g.text(line, 12.0F, y, Theme.text(), 0.58F);
               y += 10;
            }
         }
      }

      y += 8;
      for (String line : g.wrap("Disclosure only; apps are not sandboxed by the App Store.", G.W - 24, 0.52F)) {
         g.text(line, 12.0F, y, Theme.sub(), 0.52F);
         y += 9;
      }
      this.contentHeight = y - this.viewTop + (int)this.scroll;
      g.unclip();
   }

   private void showDetails(App app) {
      this.selected = app;
      this.scroll = this.scrollTarget = 0.0F;
      this.search.focused = false;
   }

   private void closeDetails() {
      this.selected = null;
      this.scroll = this.scrollTarget = 0.0F;
   }

   @Override
   protected int pageDepth() {
      return this.selected == null ? 0 : 1;
   }

   @Override
   protected Object pageKey() {
      return this.selected == null ? "store" : "app:" + this.selected.id();
   }

   @Override
   public boolean back() {
      if (this.selected == null) return false;
      this.closeDetails();
      return true;
   }

   @Override
   public boolean typing() {
      return this.search.focused;
   }

   @Override
   protected void press(double x, double y) {
      this.search.click(x, y);
   }

   @Override
   public boolean keyPressed(int key, int mods) {
      return this.search.key(key, mods);
   }

   @Override
   public boolean charTyped(char c) {
      return this.search.chr(c);
   }

   private void cycleCategory(List<String> categories, int direction) {
      int current = categories.indexOf(this.category);
      int next = (current + direction + categories.size()) % categories.size();
      this.category = categories.get(next);
      this.scroll = this.scrollTarget = 0.0F;
   }

   static List<String> categories(List<App> apps) {
      TreeSet<String> values = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
      for (App app : apps) {
         String value = categoryOf(app);
         if (!value.equalsIgnoreCase(ALL)) values.add(value);
      }

      List<String> result = new ArrayList<>();
      result.add(ALL);
      result.addAll(values);
      return result;
   }

   static boolean matches(App app, String query, String category) {
      String appCategory = categoryOf(app);
      if (category != null && !category.equalsIgnoreCase(ALL) && !appCategory.equalsIgnoreCase(category)) return false;
      if (query == null || query.isBlank()) return true;
      String needle = query.trim().toLowerCase(Locale.ROOT);
      return searchable(app.id(), needle) || searchable(app.name(), needle) || searchable(app.developer(), needle)
         || searchable(app.description(), needle) || searchable(app.version(), needle) || searchable(appCategory, needle)
         || declarations(app).stream().anyMatch(value -> searchable(value, needle));
   }

   static List<String> declarations(App app) {
      List<String> values = app.permissions();
      if (values == null) return List.of();
      return values.stream()
         .filter(value -> value != null && !value.isBlank())
         .limit(8)
         .map(value -> safe(value, 80))
         .filter(value -> !value.isBlank())
         .toList();
   }

   private static String safe(String value, int limit) {
      if (value == null) return "";
      StringBuilder clean = new StringBuilder(Math.min(value.length(), limit));
      for (int i = 0, count = 0; i < value.length() && count < limit;) {
         int codePoint = value.codePointAt(i);
         i += Character.charCount(codePoint);
         if (Character.isISOControl(codePoint) || Character.isWhitespace(codePoint)
            || Character.getType(codePoint) == Character.FORMAT) {
            if (clean.length() > 0 && clean.charAt(clean.length() - 1) != ' ') clean.append(' ');
            count++;
         } else {
            clean.appendCodePoint(codePoint);
            count++;
         }
      }
      return clean.toString().strip();
   }

   private static boolean searchable(String value, String needle) {
      return value != null && value.toLowerCase(Locale.ROOT).contains(needle);
   }

   private static String categoryOf(App app) {
      String value = app.category();
      return value == null || value.isBlank() ? "Other" : value.trim();
   }
}
