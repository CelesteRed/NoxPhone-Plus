package dev.phonemod.phone.apps;

import dev.phonemod.phone.Ids;
import dev.phonemod.phone.Phone;
import dev.phonemod.phone.api.App;
import dev.phonemod.phone.data.Settings;
import dev.phonemod.phone.ui.G;
import dev.phonemod.phone.ui.Theme;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2fStack;

public abstract class BaseApp extends App {
   protected float scroll;
   protected float scrollTarget;
   protected int contentHeight;
   protected int viewTop = 44;
   protected int viewBottom = G.H - 10;
   private double pressX;
   private double pressY;
   private boolean pressed;
   private boolean moved;
   protected final List<BaseApp.Hit> hits = new ArrayList<>();
   private final String id;
   private final String name;
   private Object lastPage;
   private int lastDepth;
   private long navStart;
   private int navDir;
   private static final float NAV_MS = 300.0F;
   private long pressAt;
   private float velocity;
   private long lastDrag;
   private long lastStep;
   private boolean dragging;

   protected BaseApp(String id, String name) {
      this.id = id;
      this.name = name;
   }

   @Override
   public String id() {
      return this.id;
   }

   @Override
   public String name() {
      return this.name;
   }

   @Override
   public Identifier icon() {
      return Ids.of("textures/app/" + this.id + ".png");
   }

   @Override
   public boolean supportsTablet() { return true; }

   protected void hit(int x, int y, int w, int h, Runnable r) {
      this.hits.add(new BaseApp.Hit(x, y, w, h, r));
   }

   protected void listHit(int x, int y, int w, int h, Runnable action) {
      int top = Math.max(y, viewTop);
      int bottom = Math.min(y + h, viewBottom);
      if (bottom > top) hit(x, top, w, bottom - top, action);
   }

   protected int pageDepth() {
      return 0;
   }

   protected Object pageKey() {
      return this.pageDepth();
   }

   @Override
   public final void render(G g, int mx, int my, float pt) {
      this.hits.clear();
      this.stepScroll();
      Object key = this.pageKey();
      int depth = this.pageDepth();
      if (this.lastPage != null && !Objects.equals(key, this.lastPage)) {
         this.navStart = System.nanoTime();
         this.navDir = depth >= this.lastDepth ? 1 : -1;
      }

      this.lastPage = key;
      this.lastDepth = depth;
      float t = Math.min(1.0F, (float)(System.nanoTime() - this.navStart) / 1000000.0F / 300.0F);
      if (t < 1.0F) {
         float e = 1.0F - (float)Math.pow(1.0F - t, 3.0);
         g.fill(0, 0, G.W, G.H, -16777216);
         Matrix3x2fStack pose = g.g.pose();
         pose.pushMatrix();
         pose.translate(this.navDir > 0 ? (1.0F - e) * G.W : -(1.0F - e) * G.W * 0.35F, 0.0F);
         this.draw(g, mx, my, pt);
         pose.popMatrix();
         if (this.navDir > 0) {
            float x = (1.0F - e) * G.W;

            for (int i = 0; i < 6; i++) {
               g.fill(Math.round(x) - 6 + i, 0, 1, G.H, (int)(6.0F + i * 5 * (1.0F - e)) << 24);
            }
         } else {
            g.fill(0, 0, G.W, G.H, (int)(90.0F * (1.0F - e)) << 24);
         }

         this.hits.clear();
      } else {
         this.draw(g, mx, my, pt);
         this.pressHighlight(g);
      }
   }

   private void pressHighlight(G g) {
      if (this.pressed && !this.moved && System.currentTimeMillis() - this.pressAt <= 1500L) {
         for (int i = this.hits.size() - 1; i >= 0; i--) {
            BaseApp.Hit h = this.hits.get(i);
            if (G.in(this.pressX, this.pressY, h.x, h.y, h.w, h.h)) {
               if (h.w < G.W - 4 || h.h < 60) {
                  g.round(h.x, h.y, h.w, h.h, Math.min(8, Math.min(h.w, h.h) / 2), Theme.dark() ? 587202559 : 436207616);
               }

               return;
            }
         }
      }
   }

   protected boolean holding(long ms) {
      return this.pressed && !this.moved && System.currentTimeMillis() - this.pressAt >= ms;
   }

   protected double pressX() {
      return this.pressX;
   }

   protected double pressY() {
      return this.pressY;
   }

   protected void cancelPress() {
      this.pressed = false;
   }

   protected abstract void draw(G var1, int var2, int var3, float var4);

   protected boolean tap(double x, double y) {
      for (int i = this.hits.size() - 1; i >= 0; i--) {
         BaseApp.Hit h = this.hits.get(i);
         if (G.in(x, y, h.x, h.y, h.w, h.h)) {
            h.action.run();
            return true;
         }
      }

      return false;
   }

   protected void press(double x, double y) {
   }

   @Override
   public boolean mouseClicked(double x, double y, int button) {
      if (button != 0) {
         return false;
      } else {
         this.pressX = x;
         this.pressY = y;
         this.pressed = true;
         this.moved = false;
         this.pressAt = System.currentTimeMillis();
         this.press(x, y);
         return true;
      }
   }

   @Override
   public boolean mouseDragged(double x, double y, double dx, double dy) {
      if (!this.pressed) {
         return false;
      } else {
         if (Math.abs(x - this.pressX) + Math.abs(y - this.pressY) > 4.0) {
            this.moved = true;
         }

         if (this.moved) {
            this.dragScroll(-dy);
         }

         return true;
      }
   }

   @Override
   public boolean mouseReleased(double x, double y, int button) {
      if (!this.pressed) {
         return false;
      } else {
         this.pressed = false;
         if (!this.moved) {
            return this.tap(x, y);
         } else {
            if (System.nanoTime() - this.lastDrag > 90000000L) {
               this.velocity = 0.0F;
            }

            this.velocity = Math.max(-60.0F, Math.min(60.0F, this.velocity));
            return true;
         }
      }
   }

   private float maxScroll() {
      return Math.max(0, this.contentHeight - (this.viewBottom - this.viewTop));
   }

   private void dragScroll(double d) {
      float max = this.maxScroll();
      if (this.scrollTarget < 0.0F || this.scrollTarget > max) {
         d *= 0.35;
      }

      this.scrollTarget += (float)d;
      this.scroll = this.scrollTarget;
      long now = System.nanoTime();
      float frames = Math.max(1.0F, (float)(now - this.lastDrag) / 1.6666666E7F);
      this.velocity = this.lastDrag != 0L && !(frames > 6.0F) ? this.velocity * 0.4F + (float)d / Math.min(frames, 3.0F) * 0.6F : (float)d;
      this.lastDrag = now;
      this.dragging = true;
   }

   protected boolean moving(long now) {
      return pressed || Math.abs(velocity) > 0.05F || scroll != scrollTarget
         || scrollTarget < 0 || scrollTarget > maxScroll() || now - navStart < 300_000_000L;
   }

   private void stepScroll() {
      long now = System.nanoTime();
      float dt = this.lastStep == 0L ? 1.0F : Math.min(4.0F, (float)(now - this.lastStep) / 1.6666666E7F);
      this.lastStep = now;
      boolean held = this.pressed && this.moved;
      if (!held) {
         this.dragging = false;
      }

      float max = this.maxScroll();
      if (!held) {
         if (Math.abs(this.velocity) > 0.05F) {
            float decay = (float)Math.pow(0.95, dt);
            this.scrollTarget += this.velocity * (1.0F - decay) / 0.05F;
            this.velocity *= decay;
            if (this.scrollTarget < 0.0F || this.scrollTarget > max) {
               this.velocity = this.velocity * (float)Math.pow(0.6, dt);
            }
         } else {
            this.velocity = 0.0F;
         }

         if (this.scrollTarget < 0.0F) {
            this.scrollTarget = this.scrollTarget + (0.0F - this.scrollTarget) * (1.0F - (float)Math.pow(0.78, dt));
         }

         if (this.scrollTarget > max) {
            this.scrollTarget = this.scrollTarget + (max - this.scrollTarget) * (1.0F - (float)Math.pow(0.78, dt));
         }

         if (Math.abs(this.scrollTarget) < 0.2F && this.scrollTarget < 0.0F) {
            this.scrollTarget = 0.0F;
         }

         if (this.scrollTarget > max && this.scrollTarget - max < 0.2F) {
            this.scrollTarget = max;
         }
      }

      this.scroll = this.scroll + (this.scrollTarget - this.scroll) * (1.0F - (float)Math.pow(0.5, dt));
      if (Math.abs(this.scrollTarget - this.scroll) < 0.2F) {
         this.scroll = this.scrollTarget;
      }
   }

   @Override
   public boolean mouseScrolled(double x, double y, double amount) {
      this.scrollBy(-amount * 24.0);
      return true;
   }

   protected void scrollBy(double d) {
      float max = this.maxScroll();
      this.velocity = 0.0F;
      this.scrollTarget = (float)Math.max(0.0, Math.min((double)max, this.scrollTarget + d));
   }

   protected void scrollToEnd() {
      this.velocity = 0.0F;
      this.scrollTarget = Math.max(0, this.contentHeight - (this.viewBottom - this.viewTop));
   }

   protected boolean visible(int y, int h) {
      return y + h > this.viewTop && y < this.viewBottom;
   }

   protected void background(G g) {
      g.fill(0, 0, G.W, G.H, Theme.bg());
   }

   protected void largeTitle(G g, String title, String back, Runnable onBack) {
      int y = 20;
      if (back != null) {
         this.backButton(g, back, y, onBack);
      }

      g.text(title, 12.0F, y + 14, Theme.text(), 1.6F);
   }

   protected void backButton(G g, String label, int y, Runnable onBack) {
      g.text("<", 8.0F, y + 2, -16087809, 1.1F);
      if (label != null && !label.isEmpty()) {
         g.text(label, 17.0F, y + 3, -16087809, 0.8F);
      }

      this.hit(0, y - 2, 70, 16, onBack == null ? () -> Phone.get().back() : onBack);
   }

   protected void bar(G g, String title, String back, Runnable onBack) {
      int y = 20;
      g.fill(0, 0, G.W, 40, Theme.dark() ? -267382768 : -168232712);
      g.hline(0, 40, G.W, Theme.line());
      if (back != null) {
         this.backButton(g, back, y + 2, onBack);
      }

      g.center(g.ellipsize(title, 100, 0.85F), G.W / 2.0F, y + 5, Theme.text(), 0.85F);
   }

   protected void button(G g, String label, int x, int y, int w, int h, int bg, int fg, Runnable r) {
      g.round(x, y, w, h, Math.min(h / 2, 8), bg);
      g.center(label, x + w / 2.0F, y + (h - 7) / 2.0F, fg, 0.8F);
      this.hit(x, y, w, h, r);
   }

   protected void dot(G g, int x, int y, boolean online) {
      g.circle(x, y, 3, online ? -13577896 : -6645094);
   }

   protected static String ago(long ts) {
      long s = (System.currentTimeMillis() - ts) / 1000L;
      if (s < 60L) {
         return "now";
      } else if (s < 3600L) {
         return s / 60L + "m";
      } else if (s < 86400L) {
         return s / 3600L + "h";
      } else {
         LocalDate d = Instant.ofEpochMilli(ts).atZone(ZoneId.systemDefault()).toLocalDate();
         long days = ChronoUnit.DAYS.between(d, LocalDate.now());
         if (days == 1L) {
            return "Yesterday";
         } else {
            return days < 7L ? d.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.getDefault()) : d.getMonthValue() + "/" + d.getDayOfMonth();
         }
      }
   }

   protected static String clock(long ts) {
      LocalTime t = Instant.ofEpochMilli(ts).atZone(ZoneId.systemDefault()).toLocalTime();
      return Settings.get().use24h ? t.format(DateTimeFormatter.ofPattern("H:mm")) : t.format(DateTimeFormatter.ofPattern("h:mm a"));
   }

   protected record Hit(int x, int y, int w, int h, Runnable action) {
   }
}
