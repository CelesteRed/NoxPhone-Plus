package dev.phonemod.phone.apps;

import dev.phonemod.phone.Ids;
import dev.phonemod.phone.Phone;
import dev.phonemod.phone.Sounds;
import dev.phonemod.phone.data.Settings;
import dev.phonemod.phone.media.Playing;
import dev.phonemod.phone.render.Flashlight;
import dev.phonemod.phone.ui.G;
import dev.phonemod.phone.ui.PhoneRenderer;
import dev.phonemod.phone.ui.Wallpapers;
import dev.phonemod.phone.ui.Widgets;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.joml.Matrix3x2fStack;

public final class LockApp extends BaseApp {
   private final List<Phone.Banner> notes = new ArrayList<>();
   public static float drag;
   private static float dragShown;
   private double startY;
   private boolean swiping;
   private boolean customizing;
   private float custT;
   private float sheetT;
   private int sheet;
   private int sheetShown;
   public static final int[] COLORS = new int[]{-1, -11812, -38037, -19641, -6547, -8588644, -9517313, -5005825};

   public LockApp() {
      super("lock", "Lock Screen");
   }

   public void addNotification(Phone.Banner b) {
      this.notes.add(0, b);

      while (this.notes.size() > 6) {
         this.notes.remove(this.notes.size() - 1);
      }
   }

   @Override
   public boolean lightStatusBar() {
      return true;
   }

   @Override
   public boolean mouseClicked(double x, double y, int button) {
      this.startY = y;
      this.swiping = !this.customizing;
      return super.mouseClicked(x, y, button);
   }

   @Override
   public boolean mouseDragged(double x, double y, double dx, double dy) {
      if (!this.swiping) {
         return false;
      } else {
         super.mouseDragged(x, y, 0.0, 0.0);
         double d = this.startY - y;
         drag = (float)(d > 0.0 ? d : -Math.sqrt(-d) * 2.0);
         return true;
      }
   }

   @Override
   public boolean mouseReleased(double x, double y, int button) {
      boolean was = this.swiping;
      this.swiping = false;
      if (was && drag > 60.0F) {
         float from = Math.min(0.9F, dragShown / G.H);
         drag = 0.0F;
         dragShown = 0.0F;
         this.notes.clear();
         Phone.get().unlock(from);
         return true;
      } else {
         boolean moved = Math.abs(drag) > 4.0F;
         drag = 0.0F;
         return moved ? true : super.mouseReleased(x, y, button);
      }
   }

   public static float shown() {
      return dragShown;
   }

   @Override
   protected void draw(G g, int mx, int my, float pt) {
      dragShown = dragShown + (drag - dragShown) * (this.swiping ? 0.6F : 0.3F);
      if (Math.abs(drag - dragShown) < 0.2F) {
         dragShown = drag;
      }

      Matrix3x2fStack pose = g.g.pose();
      pose.pushMatrix();
      pose.translate(0.0F, -Math.max(dragShown, -30.0F));
      this.drawLock(g, mx, my, pt);
      pose.popMatrix();
   }

   private void drawLock(G g, int mx, int my, float pt) {
      Settings s = Settings.get();
      if (!this.customizing && this.holding(520L) && Math.abs(drag) < 4.0F) {
         this.customizing = true;
         this.swiping = false;
         drag = 0.0F;
         this.cancelPress();
         Sounds.play(Sounds.TAP, 1.5F, 0.35F);
      }

      this.custT = this.custT + ((this.customizing ? 1.0F : 0.0F) - this.custT) * 0.25F;
      this.sheetT = this.sheetT + ((this.sheet != 0 ? 1.0F : 0.0F) - this.sheetT) * (this.sheet != 0 ? 0.28F : 0.35F);
      if (this.sheet != 0) {
         this.sheetShown = this.sheet;
      }

      String wp = "same".equals(s.lockWallpaper) ? s.wallpaper : s.lockWallpaper;
      Wallpapers.draw(g, wp, 0, 0, G.W, G.H);
      g.fill(0, 0, G.W, G.H, 570425344);
      float open = Math.max(0.0F, Math.min(1.0F, dragShown / 60.0F));
      int lift = Math.round(open * 3.0F);
      g.fill(G.W / 2 - 3, 21 - lift, 1, 4 + lift, -1);
      g.fill(G.W / 2 + 2, 21 - lift + (open > 0.5F ? 2 : 0), 1, 4 + lift - (open > 0.5F ? 2 : 0), -1);
      g.fill(G.W / 2 - 2, 20 - lift, 4, 1, -1);
      g.round(G.W / 2 - 4, 24, 8, 7, 2, -1);
      LocalDate d = LocalDate.now();
      String date = d.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.getDefault())
         + ", "
         + d.getMonth().getDisplayName(TextStyle.FULL, Locale.getDefault())
         + " "
         + d.getDayOfMonth();
      int col = s.lockColor | 0xFF000000;
      g.center(date, G.W / 2.0F, 40.0F, col & 16777215 | -301989888, 0.8F);
      g.clockText(PhoneRenderer.time(), G.W / 2.0F, 50.0F, col, 4.2F, s.lockFont);
      int y = 100;
      List<String> lw = s.lockWidgets;
      if (!lw.isEmpty() || this.custT > 0.01F) {
         int n = lw.size();
         int gap = 38;
         int x0 = G.W / 2 - (n - 1) * gap / 2;

         for (int i = 0; i < n; i++) {
            int cx = x0 + i * gap;
            Widgets.lock(g, lw.get(i), cx, y + 16, 15, col);
            if (this.custT > 0.02F) {
               int a = Math.round(this.custT * 255.0F);
               g.circle(cx - 12, y + 4, 5, a << 24 | 9342611);
               g.fill(cx - 15, y + 4, 7, 1, a << 24 | 16777215);
               int idx = i;
               if (this.customizing && this.sheet == 0) {
                  this.hit(cx - 19, y - 3, 14, 14, () -> {
                     s.lockWidgets.remove(idx);
                     s.save();
                  });
               }
            }

            if (!this.customizing) {
               String t = lw.get(i);
               this.hit(cx - 16, y, 32, 32, () -> {
                  Phone.get().unlock();
                  Phone.get().open(Widgets.app(t));
               });
            }
         }

         y += 40;
      }

      if (this.custT > 0.01F) {
         int a = Math.round(this.custT * 170.0F);
         outline(g, 14, 46, G.W - 28, 50, a << 24 | 16777215);
         outline(g, 14, 98, G.W - 28, 36, a << 24 | 16777215);
         if (lw.isEmpty()) {
            g.center("+ Add Widgets", G.W / 2.0F, 112.0F, a << 24 | 16777215, 0.6F);
         }

         if (this.customizing && this.sheet == 0) {
            this.hit(14, 46, G.W - 28, 50, () -> {
               this.sheet = 1;
               Sounds.play(Sounds.TAP, 1.2F, 0.3F);
            });
            this.hit(14, 98, G.W - 28, 36, () -> {
               this.sheet = 2;
               Sounds.play(Sounds.TAP, 1.2F, 0.3F);
            });

            for (int i = 0; i < lw.size(); i++) {
               int cxx = G.W / 2 - (lw.size() - 1) * 38 / 2 + i * 38;
               int idx = i;
               this.hit(cxx - 19, 97, 14, 14, () -> {
                  s.lockWidgets.remove(idx);
                  s.save();
               });
            }
         }

         int ty = 14 - Math.round((1.0F - this.custT) * 10.0F);
         g.round(G.W - 42, ty, 34, 14, 7, Math.round(this.custT * 221.0F) << 24 | 15921911);
         g.center("Done", G.W - 25, ty + 3.5F, Math.round(this.custT * 255.0F) << 24, 0.6F);
         if (this.customizing && this.sheet == 0) {
            this.hit(G.W - 46, ty - 4, 42, 22, () -> {
               this.customizing = false;
               s.save();
            });
         }
      }

      if (this.customizing) {
         y = Math.max(y, 140);
      }

      if (Playing.active()) {
         g.round(8, y, G.W - 16, 52, 14, -1725947868);
         Playing.art(g, 16, y + 8, 22);
         g.text(g.ellipsize(Playing.title(), G.W - 70, 0.7F), 44.0F, y + 10, -1, 0.7F);
         g.text(g.ellipsize(Playing.artist(), G.W - 70, 0.5F), 44.0F, y + 20, -1426063361, 0.5F);
         String src = Playing.source();
         if (src != null) {
            g.right(src, G.W - 18, y + 10, Playing.sourceColor(), 0.45F);
         }

         float f = Playing.progress();
         g.round(16, y + 34, G.W - 32, 2, 1, 1157627903);
         g.round(16, y + 34, Math.max(2, Math.round((G.W - 32) * f)), 2, 1, -570425345);
         int cy = y + 44;
         MusicApp.prevIcon(g, G.W / 2 - 30, cy, 4, -1);
         this.hit(G.W / 2 - 42, cy - 8, 24, 16, Playing::previous);
         MusicApp.playIcon(g, G.W / 2, cy, 5, -1, !Playing.playing());
         this.hit(G.W / 2 - 10, cy - 8, 20, 16, Playing::toggle);
         MusicApp.nextIcon(g, G.W / 2 + 30, cy, 4, -1);
         this.hit(G.W / 2 + 18, cy - 8, 24, 16, Playing::next);
         y += 58;
      }

      for (Phone.Banner b : this.notes) {
         PhoneRenderer.drawBanner(g, b, 8, y, G.W - 16);
         this.hit(8, y, G.W - 16, 36, () -> {
            this.notes.remove(b);
            Phone.get().unlock();
            if (b.onClick != null) {
               b.onClick.run();
            }
         });
         y += 40;
         if (y > G.H - 90) {
            break;
         }
      }

      boolean fl = Flashlight.on();
      g.circle(30, G.H - 40, 14, fl ? -1 : 1711276032);
      g.image(Ids.of("textures/ui/flashlight.png"), 23.0F, G.H - 47, 14.0F, 14.0F, 64, 64, fl ? -14935010 : -1);
      this.hit(16, G.H - 54, 28, 28, Flashlight::toggle);
      g.circle(G.W - 30, G.H - 40, 14, 1711276032);
      g.round(G.W - 37, G.H - 44, 14, 9, 2, -1);
      g.circle(G.W - 30, G.H - 40, 2, -13421773);
      this.hit(G.W - 44, G.H - 54, 28, 28, () -> {
         Phone.get().unlock();
         Phone.get().open("camera");
      });
      double t = System.currentTimeMillis() / 1000.0;
      float pulse = 0.55F + 0.45F * (float)(0.5 + 0.5 * Math.sin(t * 2.6));
      int ax = Math.round(pulse * 210.0F * (1.0F - open) * (1.0F - this.custT));
      if (ax > 4) {
         g.center("Swipe up to open", G.W / 2.0F, G.H - 22 - (float)Math.abs(Math.sin(t * 1.3)) * 2.0F, ax << 24 | 16777215, 0.6F);
      }

      if (this.sheetT > 0.002F) {
         this.drawSheet(g, s);
      }
   }

   private static void outline(G g, int x, int y, int w, int h, int c) {
      g.fill(x + 6, y, w - 12, 1, c);
      g.fill(x + 6, y + h - 1, w - 12, 1, c);
      g.fill(x, y + 6, 1, h - 12, c);
      g.fill(x + w - 1, y + 6, 1, h - 12, c);
      int[][] cs = new int[][]{{x + 1, y + 3}, {x + 2, y + 2}, {x + 3, y + 1}, {x + 4, y + 1}, {x + 5, y}};

      for (int[] p : cs) {
         int dx = p[0] - x;
         int dy = p[1] - y;
         g.fill(x + dx, y + dy, 1, 1, c);
         g.fill(x + w - 1 - dx, y + dy, 1, 1, c);
         g.fill(x + dx, y + h - 1 - dy, 1, 1, c);
         g.fill(x + w - 1 - dx, y + h - 1 - dy, 1, 1, c);
      }

      g.fill(x, y + 4, 1, 2, c);
      g.fill(x + w - 1, y + 4, 1, 2, c);
      g.fill(x, y + h - 6, 1, 2, c);
      g.fill(x + w - 1, y + h - 6, 1, 2, c);
   }

   private void drawSheet(G g, Settings s) {
      this.hits.removeIf(hx -> true);
      g.fill(0, 0, G.W, G.H, (int)(this.sheetT * 70.0F) << 24);
      int h = this.sheetShown == 1 ? 150 : 140;
      int y0 = Math.round(G.H - h * this.sheetT);
      boolean dark = true;
      g.round(0, y0, G.W, h + 20, 16, dark ? -233038818 : -218959113);
      g.round(G.W / 2 - 14, y0 + 4, 28, 3, 2, 1720223880);
      int fg = -1;
      if (this.sheet != 0) {
         this.hit(0, 0, G.W, y0, () -> this.sheet = 0);
      }

      g.text("×", G.W - 16, y0 + 9, -7434605, 1.1F);
      if (this.sheet != 0) {
         this.hit(G.W - 24, y0 + 4, 24, 20, () -> this.sheet = 0);
      }

      if (this.sheetShown == 1) {
         g.center("Font & Color", G.W / 2.0F, y0 + 12, fg, 0.85F);
         int n = G.CLOCK_FONTS.length;
         int cols = 4;
         int tw = (G.W - 24 - 18) / cols;
         int th = 30;

         for (int i = 0; i < n; i++) {
            int x = 12 + i % cols * (tw + 6);
            int y = y0 + 28 + i / cols * (th + 6);
            boolean on = s.lockFont == i;
            g.round(x, y, tw, th, 8, on ? -12961220 : -13882322);
            if (on) {
               outline(g, x, y, tw, th, -1);
            }

            g.clockText("12", x + tw / 2.0F, y + 4, s.lockColor | 0xFF000000, 1.7F, i);
            g.center(G.CLOCK_FONT_NAMES[i], x + tw / 2.0F, y + th - 8, -1426063361, 0.4F);
            if (this.sheet != 0) {
               int font = i;
               this.hit(x, y, tw, th, () -> {
                  s.lockFont = font;
                  s.save();
                  Sounds.play(Sounds.TAP, 1.3F, 0.25F);
               });
            }
         }

         int cy = y0 + 28 + 2 * (th + 6) + 12;
         int gap = (G.W - 24) / COLORS.length;

         for (int i = 0; i < COLORS.length; i++) {
            int cx = 12 + gap * i + gap / 2;
            boolean onx = (s.lockColor | 0xFF000000) == COLORS[i];
            if (onx) {
               g.circle(cx, cy, 9, -1);
               g.circle(cx, cy, 8, -14935010);
            }

            g.circle(cx, cy, onx ? 6 : 7, COLORS[i]);
            int c = COLORS[i];
            if (this.sheet != 0) {
               this.hit(cx - 9, cy - 9, 18, 18, () -> {
                  s.lockColor = c;
                  s.save();
                  Sounds.play(Sounds.TAP, 1.3F, 0.25F);
               });
            }
         }
      } else {
         g.center("Add Widgets", G.W / 2.0F, y0 + 12, fg, 0.85F);
         g.center(s.lockWidgets.size() >= 4 ? "Remove one to add another (up to 4)" : "Tap to add under the clock", G.W / 2.0F, y0 + 22, -7434605, 0.45F);
         String[] types = Widgets.LOCK;
         int cols = G.W >= 260 ? 4 : 3;
         int tw = (G.W - 24 - 6 * (cols - 1)) / cols;
         int th = 46;

         for (int i = 0; i < types.length; i++) {
            int xx = 12 + i % cols * (tw + 6);
            int yx = y0 + 32 + i / cols * (th + 6);
            boolean added = s.lockWidgets.contains(types[i]);
            g.round(xx, yx, tw, th, 10, -13882322);
            Widgets.lock(g, types[i], xx + tw / 2, yx + 18, 13, s.lockColor | 0xFF000000);
            g.center(Widgets.LOCK_NAMES[i], xx + tw / 2.0F, yx + th - 9, added ? -7434605 : -1, 0.42F);
            if (added) {
               g.right("✓", xx + tw - 5, yx + 4, -13318311, 0.6F);
            }

            String t = types[i];
            if (this.sheet != 0) {
               this.hit(xx, yx, tw, th, () -> {
                  if (s.lockWidgets.contains(t)) {
                     s.lockWidgets.remove(t);
                  } else if (s.lockWidgets.size() < 4) {
                     s.lockWidgets.add(t);
                  }

                  s.save();
                  Sounds.play(Sounds.TAP, 1.3F, 0.25F);
               });
            }
         }
      }
   }

   public void testCustomize(int sheet) {
      this.customizing = true;
      this.custT = 1.0F;
      this.sheet = sheet;
      this.sheetT = sheet != 0 ? 1.0F : 0.0F;
      if (sheet != 0) {
         this.sheetShown = sheet;
      }
   }

   public void testDone() {
      this.customizing = false;
      this.custT = 0.0F;
      this.sheet = 0;
      this.sheetT = 0.0F;
   }

   @Override
   protected boolean tap(double x, double y) {
      if (super.tap(x, y)) {
         return true;
      } else if (this.customizing) {
         if (this.sheet != 0) {
            this.sheet = 0;
         }

         return true;
      } else {
         Phone.get().unlock();
         this.notes.clear();
         return true;
      }
   }

   @Override
   public void onClose() {
      this.customizing = false;
      this.sheet = 0;
   }
}
