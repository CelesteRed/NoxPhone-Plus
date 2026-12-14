package dev.phonemod.phone.apps;

import dev.phonemod.phone.Ids;
import dev.phonemod.phone.Phone;
import dev.phonemod.phone.Sounds;
import dev.phonemod.phone.api.App;
import dev.phonemod.phone.data.PhoneData;
import dev.phonemod.phone.data.Settings;
import dev.phonemod.phone.media.Playing;
import dev.phonemod.phone.ui.G;
import dev.phonemod.phone.ui.PhoneScreen;
import dev.phonemod.phone.ui.Theme;
import dev.phonemod.phone.ui.Wallpapers;
import dev.phonemod.phone.ui.Widgets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import org.joml.Matrix3x2fStack;

public final class HomeApp extends BaseApp {
   public static final List<String> DOCK = List.of("phone", "messages", "camera", "settings");
   private static final int COLS = 4;
   private static final int ICON = 38;
   private static final int ROW_H = 62;
   private static final int ROWS = 4;
   private final Map<String, float[]> rects = new HashMap<>();
   private float offX;
   private float pull;
   private float panel;
   private float pageShown;
   private int page;
   private int pageCount = 1;
   private boolean panelOpen;
   private boolean dragging;
   private boolean fromTop;
   private boolean swipingPages;
   private double startX;
   private double startY;
   private boolean editing;
   private float editT;
   private long editAt;
   private boolean gallery;
   private float galleryT;
   private float galleryScroll;
   private float galleryScrollTarget;
   private int dragWidget = -1;
   private double dragX;
   private double dragY;
   private double grabDX;
   private double grabDY;
   private final Map<String, float[]> shown = new HashMap<>();
   private final Map<String, Long> appearAt = new HashMap<>();
   private List<HomeApp.Item> items = new ArrayList<>();
   private double lastX;
   private double lastY;
   private final Map<String, Float> pressAnim = new HashMap<>();

   @Override
   public boolean supportsTablet() {
      return true;
   }

   public HomeApp() {
      super("home", "Home");
   }

   public float[] iconRect(String id) {
      float[] r = this.rects.get(id);
      return r != null ? r : new float[]{G.W / 2.0F - 19.0F, G.H / 2.0F - 19.0F, 38.0F, 38.0F};
   }

   @Override
   public boolean lightStatusBar() {
      return true;
   }

   private int cellW() {
      return (G.W - 12) / 4;
   }

   private int top() {
      return 32;
   }

   private List<HomeApp.Item> layout() {
      List<HomeApp.Item> out = new ArrayList<>();
      List<boolean[][]> pages = new ArrayList<>();
      List<String> ws = Settings.get().homeWidgets;
      Map<String, Integer> seen = new HashMap<>();

      label85:
      for (int i = 0; i < ws.size(); i++) {
         int nth = seen.merge(ws.get(i), 1, Integer::sum) - 1;
         String[] p = ws.get(i).split(":");
         boolean m = p.length > 1 && p[1].equals("m");
         int span = m ? 4 : 2;
         int pg = 0;

         while (true) {
            if (pg >= pages.size()) {
               pages.add(new boolean[4][4]);
            }

            boolean[][] occ = pages.get(pg);

            for (int r = 0; r + 2 <= 4; r++) {
               for (int c = 0; c + span <= 4; c += 2) {
                  if (free(occ, r, c, span, 2)) {
                     mark(occ, r, c, span, 2);
                     out.add(new HomeApp.Item("w:" + ws.get(i) + "#" + nth, null, p[0], m, i, pg, c, r));
                     continue label85;
                  }
               }
            }

            pg++;
         }
      }

      int pg = 0;
      int r = 0;
      int cx = 0;

      for (App a : Phone.get().homeApps()) {
         if (!DOCK.contains(a.id())) {
            while (true) {
               if (pg >= pages.size()) {
                  pages.add(new boolean[4][4]);
               }

               if (!pages.get(pg)[r][cx]) {
                  pages.get(pg)[r][cx] = true;
                  out.add(new HomeApp.Item(a.id(), a, null, false, -1, pg, cx, r));
                  break;
               }

               if (++cx >= 4) {
                  cx = 0;
                  if (++r >= 4) {
                     r = 0;
                     pg++;
                  }
               }
            }
         }
      }

      this.pageCount = Math.max(1, pages.size());
      return out;
   }

   private static boolean free(boolean[][] occ, int r, int c, int w, int h) {
      for (int i = r; i < r + h; i++) {
         for (int j = c; j < c + w; j++) {
            if (occ[i][j]) {
               return false;
            }
         }
      }

      return true;
   }

   private static void mark(boolean[][] occ, int r, int c, int w, int h) {
      for (int i = r; i < r + h; i++) {
         for (int j = c; j < c + w; j++) {
            occ[i][j] = true;
         }
      }
   }

   private float[] rect(HomeApp.Item it) {
      int cw = this.cellW();
      if (it.widget == null) {
         int cx = 6 + it.col * cw + cw / 2;
         return new float[]{cx - 19.0F, this.top() + it.row * 62, 38.0F, 38.0F};
      } else {
         return new float[]{6 + it.col * cw + 4, this.top() + it.row * 62, it.span() * cw - 8, 106.0F};
      }
   }

   @Override
   public boolean mouseClicked(double x, double y, int button) {
      this.startX = x;
      this.startY = y;
      if (this.gallery) {
         return super.mouseClicked(x, y, button);
      } else {
         this.fromTop = y < 46.0 && !this.editing;
         this.dragging = true;
         this.swipingPages = false;
         if (this.editing) {
            for (HomeApp.Item it : this.items) {
               if (it.widget != null && it.page == this.page) {
                  float[] r = this.rect(it);
                  if (G.in(x, y, Math.round(r[0]), Math.round(r[1]), Math.round(r[2]), Math.round(r[3])) && (!(x < r[0] + 12.0F) || !(y < r[1] + 12.0F))) {
                     this.dragWidget = it.widgetIndex;
                     this.dragX = x;
                     this.dragY = y;
                     this.grabDX = x - r[0];
                     this.grabDY = y - r[1];
                     this.cancelPress();
                     Sounds.play(Sounds.TAP, 1.3F, 0.25F);
                     return true;
                  }
               }
            }
         }

         return super.mouseClicked(x, y, button);
      }
   }

   @Override
   public boolean mouseDragged(double x, double y, double dx, double dy) {
      if (this.gallery) {
         this.galleryScrollTarget -= (float)dy;
         this.galleryScroll = this.galleryScrollTarget;
         return super.mouseDragged(x, y, 0.0, 0.0);
      } else if (this.dragWidget >= 0) {
         this.dragX = x;
         this.dragY = y;
         return true;
      } else {
         super.mouseDragged(x, y, 0.0, 0.0);
         double tx = x - this.startX;
         double ty = y - this.startY;
         if (this.panelOpen) {
            this.pull = (float)Math.max(0.0, Math.min(1.0, 1.0 + ty / 140.0));
            return true;
         } else {
            if (this.fromTop && ty > 0.0 && Math.abs(ty) > Math.abs(tx) && !this.swipingPages) {
               this.pull = (float)Math.min(1.0, ty / 140.0);
               this.offX = 0.0F;
            } else if (this.startY < G.H - 66 && (Math.abs(tx) > 6.0 || this.swipingPages)) {
               this.swipingPages = true;
               boolean edge = tx > 0.0 && this.page == 0 || tx < 0.0 && this.page >= this.pageCount - 1;
               this.offX = edge ? (float)(Math.signum(tx) * Math.sqrt(Math.abs(tx)) * 4.2) : (float)tx;
               this.pull = 0.0F;
            }

            return true;
         }
      }
   }

   @Override
   public boolean mouseReleased(double x, double y, int button) {
      this.dragging = false;
      if (this.gallery) {
         return super.mouseReleased(x, y, button);
      } else if (this.dragWidget >= 0) {
         this.dropWidget(x, y);
         this.dragWidget = -1;
         return true;
      } else {
         if (this.panelOpen) {
            if (this.pull < 0.6F) {
               this.panelOpen = false;
               Sounds.play(Sounds.TAP, 0.9F, 0.4F);
            }
         } else if (this.pull > 0.4F) {
            this.panelOpen = true;
            Sounds.play(Sounds.TAP, 1.1F, 0.4F);
         }

         this.pull = this.panelOpen ? 1.0F : 0.0F;
         if (this.swipingPages) {
            double tx = x - this.startX;
            int to = this.page;
            if (tx < -40.0 && this.page < this.pageCount - 1) {
               to++;
            }

            if (tx > 40.0 && this.page > 0) {
               to--;
            }

            this.pageShown = this.page - this.offX / G.W;
            this.page = to;
            this.offX = 0.0F;
            this.swipingPages = false;
            return super.mouseReleased(x, y, button);
         } else {
            return super.mouseReleased(x, y, button);
         }
      }
   }

   @Override
   public boolean mouseScrolled(double x, double y, double amount) {
      if (this.gallery) {
         this.galleryScrollTarget -= (float)amount * 24.0F;
         return true;
      } else {
         if (amount < 0.0 && this.page < this.pageCount - 1) {
            this.page++;
         } else if (amount > 0.0 && this.page > 0) {
            this.page--;
         }

         return true;
      }
   }

   @Override
   public boolean back() {
      if (this.gallery) {
         this.gallery = false;
         return true;
      } else if (this.editing) {
         this.editing = false;
         return true;
      } else if (this.panelOpen) {
         this.panelOpen = false;
         this.pull = 0.0F;
         return true;
      } else if (this.page != 0) {
         this.page = 0;
         return true;
      } else {
         return false;
      }
   }

   @Override
   public void onClose() {
      this.editing = false;
      this.gallery = false;
      this.dragWidget = -1;
   }

   @Override
   protected void draw(G g, int mx, int my, float pt) {
      Wallpapers.draw(g, Settings.get().wallpaper, 0, 0, G.W, G.H);
      this.items = this.layout();
      this.page = Math.max(0, Math.min(this.pageCount - 1, this.page));
      if (!this.editing && !this.gallery && !this.panelOpen && this.holding(480L)) {
         this.editing = true;
         this.editAt = System.currentTimeMillis();
         this.cancelPress();
         Sounds.play(Sounds.TAP, 1.5F, 0.35F);
      }

      if (!this.dragging) {
         this.offX *= 0.7F;
         if (Math.abs(this.offX) < 0.05F) {
            this.offX = 0.0F;
         }
      }

      this.pageShown = this.pageShown + (this.page - this.pageShown) * 0.22F;
      if (Math.abs(this.page - this.pageShown) < 0.001F) {
         this.pageShown = this.page;
      }

      this.editT = this.editT + ((this.editing ? 1.0F : 0.0F) - this.editT) * 0.25F;
      this.galleryT = this.galleryT + ((this.gallery ? 1.0F : 0.0F) - this.galleryT) * (this.gallery ? 0.28F : 0.35F);
      if (this.galleryT < 0.002F && !this.gallery) {
         this.galleryT = 0.0F;
      }

      float target = this.dragging ? this.pull : (this.panelOpen ? 1.0F : 0.0F);
      this.panel = this.panel + (target - this.panel) * (this.dragging ? 0.6F : 0.3F);
      if (Math.abs(target - this.panel) < 0.003F) {
         this.panel = target;
      }

      Matrix3x2fStack pose = g.g.pose();
      pose.pushMatrix();
      float zoom = 1.0F - 0.04F * this.panel - 0.06F * this.galleryT;
      pose.translate(G.W / 2.0F, G.H / 2.0F);
      pose.scale(zoom, zoom);
      pose.translate(-G.W / 2.0F, -G.H / 2.0F);
      this.drawPages(g, mx, my);
      this.drawDock(g, mx, my);
      if (this.editT > 0.01F) {
         this.editBar(g);
      }

      pose.popMatrix();
      if (this.panel > 0.001F) {
         this.focusPanel(g);
      }

      if (this.galleryT > 0.001F) {
         this.gallery(g);
      }
   }

   private void drawPages(G g, int mx, int my) {
      int cw = this.cellW();
      long now = System.currentTimeMillis();
      HomeApp.Item dragged = null;

      for (HomeApp.Item it : this.items) {
         float[] r = this.rect(it);
         float px = (it.page - this.pageShown) * G.W + this.offX;
         float[] s = this.shown.get(it.key());
         if (s == null || Math.abs(s[2] - it.page) > 0.01F) {
            s = new float[]{r[0], r[1], it.page};
            this.shown.put(it.key(), s);
         }

         s[0] += (r[0] - s[0]) * 0.3F;
         s[1] += (r[1] - s[1]) * 0.3F;
         if (!(s[0] + px + r[2] < -10.0F) && !(s[0] + px > G.W + 10)) {
            if (it.widget != null && it.widgetIndex == this.dragWidget) {
               dragged = it;
            } else if (it.widget == null) {
               this.drawIcon(g, it, Math.round(s[0] + px), Math.round(s[1]), mx, my, px);
            } else {
               this.drawWidget(g, it, s[0] + px, s[1], r[2], r[3], now);
            }
         }
      }

      if (dragged != null) {
         float[] rx = this.rect(dragged);
         float x = (float)(this.dragX - this.grabDX);
         float y = (float)(this.dragY - this.grabDY);
         Matrix3x2fStack pose = g.g.pose();
         pose.pushMatrix();
         pose.translate(x + rx[2] / 2.0F, y + rx[3] / 2.0F);
         pose.scale(1.06F, 1.06F);
         pose.translate(-(x + rx[2] / 2.0F), -(y + rx[3] / 2.0F));
         g.round(Math.round(x) + 2, Math.round(y) + 4, Math.round(rx[2]), Math.round(rx[3]), 14, 855638016);
         Widgets.home(g, dragged.widget, Math.round(x), Math.round(y), Math.round(rx[2]), Math.round(rx[3]), dragged.medium);
         pose.popMatrix();
      }

      if (this.pageCount > 1) {
         int dy = G.H - 75;
         int total = this.pageCount * 7;
         g.round(G.W / 2 - total / 2 - 5, dy - 4, total + 10, 9, 4, 570425344);

         for (int i = 0; i < this.pageCount; i++) {
            float on = Math.max(0.0F, 1.0F - Math.abs(i - this.pageShown));
            int a = 102 + Math.round(153.0F * on);
            g.circle(G.W / 2 - total / 2 + i * 7 + 3, dy, 2, a << 24 | 16777215);
         }
      }
   }

   private void wiggle(G g, String key, float cx, float cy, float amount) {
      if (!(this.editT < 0.01F)) {
         double t = System.currentTimeMillis() / 1000.0;
         float ph = (key.hashCode() & 1023) / 100.0F;
         float deg = (float)Math.sin(t * 15.0 + ph) * 2.2F * amount * this.editT;
         Matrix3x2fStack pose = g.g.pose();
         pose.translate(cx, cy);
         pose.rotate((float)Math.toRadians(deg));
         pose.translate(-cx, -cy);
      }
   }

   private void drawWidget(G g, HomeApp.Item it, float x, float y, float w, float h, long now) {
      Matrix3x2fStack pose = g.g.pose();
      pose.pushMatrix();
      this.wiggle(g, it.key(), x + w / 2.0F, y + h / 2.0F, 0.5F);
      Long at = this.appearAt.get(it.key());
      if (at != null && at > 0L) {
         float t = Math.min(1.0F, (float)(now - at) / 380.0F);
         float sc = t >= 1.0F ? 1.0F : backOut(t);
         pose.translate(x + w / 2.0F, y + h / 2.0F);
         pose.scale(sc, sc);
         pose.translate(-(x + w / 2.0F), -(y + h / 2.0F));
      }

      int ix = Math.round(x);
      int iy = Math.round(y);
      int iw = Math.round(w);
      int ih = Math.round(h);
      Widgets.home(g, it.widget, ix, iy, iw, ih, it.medium);
      g.center(Widgets.name(it.widget), x + w / 2.0F + 0.5F, y + h + 3.5F, -2013265920, 0.55F);
      g.center(Widgets.name(it.widget), x + w / 2.0F, y + h + 3.0F, -1, 0.55F);
      if (this.editT > 0.02F) {
         int a = Math.round(this.editT * 255.0F);
         g.circle(ix + 2, iy + 2, 7, a << 24 | 9342611);
         g.fill(ix - 2, iy + 2, 9, 1, a << 24 | 16777215);
         int wi = it.widgetIndex;
         if (this.editing) {
            this.hit(ix - 6, iy - 6, 16, 16, () -> {
               Settings.get().homeWidgets.remove(wi);
               Settings.get().save();
               Sounds.play(Sounds.TAP, 0.9F, 0.4F);
            });
         }
      } else if (it.page == this.page && !this.swipingPages) {
         String type = it.widget;
         if (type.equals("music") && it.medium) {
            this.hit(ix, iy, iw, ih, () -> {});
         }

         this.hit(ix, iy, iw, ih, () -> {
            if (type.equals("music") && it.medium) {
               Integer b = Widgets.musicButton(ix, iy, iw, ih, this.lastX, this.lastY);
               if (b != null && Playing.active()) {
                  if (b < 0) {
                     Playing.previous();
                  } else if (b > 0) {
                     Playing.next();
                  } else {
                     Playing.toggle();
                  }

                  return;
               }
            }

            Phone.get().open(Widgets.app(type));
         });
      }

      pose.popMatrix();
   }

   @Override
   protected boolean tap(double x, double y) {
      this.lastX = x;
      this.lastY = y;
      if (super.tap(x, y)) {
         return true;
      } else if (this.editing && !this.gallery) {
         this.editing = false;
         return true;
      } else {
         return false;
      }
   }

   private static float backOut(float t) {
      float c = 1.7F;
      float u = t - 1.0F;
      return 1.0F + (c + 1.0F) * u * u * u + c * u * u;
   }

   private void drawIcon(G g, HomeApp.Item it, int x, int y, int mx, int my, float pageX) {
      Matrix3x2fStack pose = g.g.pose();
      pose.pushMatrix();
      this.wiggle(g, it.key(), x + 19.0F, y + 19.0F, 1.0F);
      this.icon(g, it.app, x, y, mx, my, it.page == this.page && !this.swipingPages);
      String label = g.ellipsize(it.app.name(), this.cellW() - 2, 0.6F);
      g.center(label, x + 19.0F + 0.5F, y + 38 + 4.5F, -2013265920, 0.6F);
      g.center(label, x + 19.0F, y + 38 + 4, -1, 0.6F);
      pose.popMatrix();
   }

   private void drawDock(G g, int mx, int my) {
      List<App> dock = new ArrayList<>();

      for (App a : Phone.get().homeApps()) {
         if (DOCK.contains(a.id())) {
            dock.add(a);
         }
      }

      dock.sort((ax, b) -> DOCK.indexOf(ax.id()) - DOCK.indexOf(b.id()));
      g.round(7, G.H - 64, G.W - 14, 54, 18, 1442840575);
      int dw = (G.W - 16) / Math.max(4, dock.size());

      for (int i = 0; i < dock.size(); i++) {
         int cx = 8 + i * dw + dw / 2;
         Matrix3x2fStack pose = g.g.pose();
         pose.pushMatrix();
         this.wiggle(g, dock.get(i).id(), cx, G.H - 57 + 19.0F, 1.0F);
         this.icon(g, dock.get(i), cx - 19, G.H - 57, mx, my, true);
         pose.popMatrix();
      }
   }

   private void editBar(G g) {
      int a = Math.round(this.editT * 255.0F);
      int y = 16 - Math.round((1.0F - this.editT) * 10.0F);
      g.round(8, y, 20, 14, 7, Math.round(this.editT * 221.0F) << 24 | 15921911);
      g.center("+", 18.0F, y + 2, a << 24, 0.9F);
      g.round(G.W - 40, y, 32, 14, 7, Math.round(this.editT * 221.0F) << 24 | 15921911);
      g.center("Done", G.W - 24, y + 3.5F, a << 24, 0.6F);
      if (this.editing) {
         this.hit(4, y - 4, 28, 22, () -> {
            this.gallery = true;
            this.galleryScroll = this.galleryScrollTarget = 0.0F;
            Sounds.play(Sounds.TAP, 1.2F, 0.35F);
         });
         this.hit(G.W - 44, y - 4, 40, 22, () -> {
            this.editing = false;
            Sounds.play(Sounds.TAP, 1.0F, 0.35F);
         });
      }
   }

   private void dropWidget(double x, double y) {
      List<String> ws = Settings.get().homeWidgets;
      if (this.dragWidget >= 0 && this.dragWidget < ws.size()) {
         HomeApp.Item self = null;

         for (HomeApp.Item it : this.items) {
            if (it.widget != null && it.widgetIndex == this.dragWidget) {
               self = it;
            }
         }

         if (self != null) {
            float[] r = this.rect(self);
            double cx = x - this.grabDX + r[2] / 2.0F;
            double cy = y - this.grabDY + r[3] / 2.0F;
            int to = 0;

            for (HomeApp.Item itx : this.items) {
               if (itx.widget != null && itx.widgetIndex != this.dragWidget && itx.page == this.page) {
                  float[] o = this.rect(itx);
                  double ocx = o[0] + o[2] / 2.0F;
                  double ocy = o[1] + o[3] / 2.0F;
                  boolean before = ocy + o[3] / 2.0F < cy || Math.abs(ocy - cy) < o[3] / 2.0F && ocx < cx;
                  if (before) {
                     to = Math.max(to, itx.widgetIndex < this.dragWidget ? itx.widgetIndex + 1 : itx.widgetIndex);
                  }
               }
            }

            String w = ws.remove(this.dragWidget);
            to = Math.max(0, Math.min(ws.size(), to));
            ws.add(to, w);
            int nth = 0;

            for (int i = 0; i < to; i++) {
               if (ws.get(i).equals(w)) {
                  nth++;
               }
            }

            this.shown.put("w:" + w + "#" + nth, new float[]{(float)(x - this.grabDX), (float)(y - this.grabDY), this.page});
            Settings.get().save();
            Sounds.play(Sounds.TAP, 1.1F, 0.3F);
         }
      }
   }

   private void gallery(G g) {
      g.fill(0, 0, G.W, G.H, (int)(this.galleryT * 120.0F) << 24);
      if (this.gallery) {
         this.hit(0, 0, G.W, 38, () -> this.gallery = false);
      }

      int top = 42;
      int y0 = Math.round(top + (G.H - top) * (1.0F - this.galleryT));
      boolean dark = Theme.dark();
      int bg = dark ? -14935010 : -855305;
      int fg = dark ? -1 : -16777216;
      g.round(0, y0, G.W, G.H - top + 20, 16, bg);
      g.round(G.W / 2 - 14, y0 + 4, 28, 3, 2, 1435011208);
      g.center("Add a Widget", G.W / 2.0F, y0 + 12, fg, 0.85F);
      g.text("×", G.W - 16, y0 + 9, Theme.sub(), 1.1F);
      if (this.gallery) {
         this.hit(G.W - 24, y0 + 4, 24, 20, () -> this.gallery = false);
      }

      int listTop = y0 + 28;
      int rowH = 82;
      int maxScroll = Math.max(0, Widgets.HOME.length * rowH - (G.H - listTop) + 8);
      this.galleryScrollTarget = Math.max(0.0F, Math.min((float)maxScroll, this.galleryScrollTarget));
      this.galleryScroll = this.galleryScroll + (this.galleryScrollTarget - this.galleryScroll) * 0.35F;
      g.clip(0, listTop, G.W, G.H - listTop);
      int y = listTop - Math.round(this.galleryScroll);

      for (int i = 0; i < Widgets.HOME.length; i++) {
         String type = Widgets.HOME[i];
         if (y + rowH > listTop && y < G.H) {
            g.text(Widgets.HOME_NAMES[i], 12.0F, y + 2, fg, 0.7F);
            this.preview(g, type, false, 12, y + 12, 0.55F);
            this.preview(g, type, true, 70, y + 12, 0.55F);
            g.center("Small", 33.45F, y + 72, Theme.sub(), 0.45F);
            g.center("Wide", 116.2F, y + 72, Theme.sub(), 0.45F);
            if (this.gallery) {
               this.hit(10, Math.max(y + 10, listTop), 46, 62, () -> this.addWidget(type, false));
               this.hit(68, Math.max(y + 10, listTop), 96, 62, () -> this.addWidget(type, true));
            }
         }

         y += rowH;
      }

      g.unclip();
   }

   private void preview(G g, String type, boolean medium, int x, int y, float sc) {
      int w = medium ? this.cellW() * 4 - 8 : this.cellW() * 2 - 8;
      int h = 106;
      Matrix3x2fStack pose = g.g.pose();
      pose.pushMatrix();
      pose.translate(x, y);
      pose.scale(sc, sc);
      g.round(1, 3, w, h, 14, 570425344);
      Widgets.home(g, type, 0, 0, w, h, medium);
      pose.popMatrix();
   }

   private void addWidget(String type, boolean medium) {
      Settings.get().homeWidgets.add(0, type + (medium ? ":m" : ":s"));
      Settings.get().save();
      String spec = type + (medium ? ":m" : ":s");
      Map<String, float[]> moved = new HashMap<>();

      for (Entry<String, float[]> e : this.shown.entrySet()) {
         String k = e.getKey();
         if (k.startsWith("w:" + spec + "#")) {
            moved.put("w:" + spec + "#" + (Integer.parseInt(k.substring(k.indexOf(35) + 1)) + 1), e.getValue());
         } else {
            moved.put(k, e.getValue());
         }
      }

      this.shown.clear();
      this.shown.putAll(moved);
      this.appearAt.put("w:" + spec + "#0", System.currentTimeMillis());
      this.gallery = false;
      this.page = 0;
      Sounds.play(Sounds.SEND);
   }

   private void focusPanel(G g) {
      int dim = (int)(this.panel * 150.0F);
      g.fill(0, 0, G.W, G.H, dim << 24);
      if (this.panelOpen) {
         this.hit(0, 0, G.W, G.H, () -> {
            this.panelOpen = false;
            this.pull = 0.0F;
         });
      }

      int h = 128;
      int y = Math.round(-h + (h + 26) * this.panel);
      int x = 10;
      int w = G.W - 20;
      g.round(x, y, w, h, 16, Theme.dark() ? -265672146 : -218959113);
      int tc = Theme.dark() ? -1 : -16777216;
      g.image(Ids.of("textures/ui/moon.png"), x + 10, y + 9, 12.0F, 12.0F, 64, 64, -10593050);
      g.text("Do Not Disturb", x + 27, y + 11, tc, 0.8F);
      String[] names = new String[]{"Off", "Muffled", "Silent"};
      String[] desc = new String[]{"Calls and texts as normal", "Quieter rings and texts", "No sounds or pop-ups"};
      int cur = Settings.get().dnd;

      for (int i = 0; i < 3; i++) {
         int ry = y + 28 + i * 31;
         boolean on = i == cur;
         g.round(x + 8, ry, w - 16, 27, 9, on ? -10593050 : (Theme.dark() ? -12961220 : -1));
         int fc = on ? -1 : tc;
         g.text(names[i], x + 16, ry + 5, fc, 0.72F);
         g.text(desc[i], x + 16, ry + 15, on ? -570425345 : -7434605, 0.5F);
         if (on) {
            g.right("✓", x + w - 16, ry + 8, -1, 0.8F);
         }

         int idx = i;
         if (this.panelOpen) {
            this.hit(x + 8, ry, w - 16, 27, () -> {
               Settings.get().dnd = idx;
               Settings.get().save();
               Sounds.play(Sounds.TOGGLE);
            });
         }
      }

      g.round(G.W / 2 - 14, y + h - 7, 28, 3, 2, 1435011208);
   }

   private void icon(G g, App app, int x, int y, int mx, int my, boolean tappable) {
      this.rects.put(app.id(), new float[]{x, y, 38.0F, 38.0F});
      boolean hover = mx >= x && my >= y && mx < x + 38 && my < y + 38;
      boolean down = hover && PhoneScreen.mouseDown && Math.abs(this.offX) < 2.0F && this.pull < 0.05F && !this.editing;
      float p = this.pressAnim.getOrDefault(app.id(), 0.0F);
      p += ((down ? 1.0F : 0.0F) - p) * (down ? 0.35F : 0.22F);
      if (p < 0.005F) {
         p = 0.0F;
      }

      this.pressAnim.put(app.id(), p);
      Matrix3x2fStack ip = g.g.pose();
      ip.pushMatrix();
      if (p > 0.0F) {
         float sc = 1.0F - 0.1F * p;
         ip.translate(x + 19.0F, y + 19.0F);
         ip.scale(sc, sc);
         ip.translate(-(x + 19.0F), -(y + 19.0F));
      }

      g.image(app.icon(), x, y, 38.0F, 38.0F, 128, 128);
      if (p > 0.0F) {
         g.round(x, y, 38, 38, 9, (int)(p * 70.0F) << 24);
      }

      ip.popMatrix();
      int badge = this.badge(app);
      if (badge > 0) {
         String n = badge > 99 ? "99+" : String.valueOf(badge);
         int w = Math.max(12, (int)(g.textWidth(n) * 0.6F) + 6);
         g.round(x + 38 - w + 4, y - 4, w, 12, 6, -50384);
         g.center(n, x + 38 - w / 2.0F + 4.0F, y - 0.5F, -1, 0.6F);
      }

      if (tappable && !this.editing) {
         this.hit(x, y, 38, 38, () -> Phone.get().open(app));
      }
   }

   private int badge(App app) {
      String var2 = app.id();

      return switch (var2) {
         case "messages" -> PhoneData.get().totalUnread();
         case "contacts" -> PhoneData.get().requests.size();
         case "phone" -> (int)PhoneData.get().calls.stream().filter(c -> c.missed && c.ts > PhoneApp.lastSeenCalls).count();
         default -> 0;
      };
   }

   public void testEdit() {
      this.editing = true;
      this.editT = 1.0F;
   }

   public void testGallery() {
      this.editing = true;
      this.editT = 1.0F;
      this.gallery = true;
      this.galleryT = 1.0F;
   }

   public void testDone() {
      this.editing = false;
      this.gallery = false;
      this.galleryT = 0.0F;
      this.editT = 0.0F;
      this.page = 0;
      this.pageShown = 0.0F;
   }

   public void testPage(int p) {
      this.page = p;
      this.pageShown = p;
   }

   private record Item(String key, App app, String widget, boolean medium, int widgetIndex, int page, int col, int row) {
      int span() {
         return this.widget == null ? 1 : (this.medium ? 4 : 2);
      }

      int rows() {
         return this.widget == null ? 1 : 2;
      }
   }
}
