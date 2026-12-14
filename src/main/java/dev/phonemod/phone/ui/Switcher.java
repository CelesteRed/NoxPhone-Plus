package dev.phonemod.phone.ui;

import dev.phonemod.phone.Phone;
import dev.phonemod.phone.Sounds;
import dev.phonemod.phone.api.App;
import dev.phonemod.phone.data.Settings;
import java.util.ArrayList;
import java.util.List;
import org.joml.Matrix3x2fStack;

public final class Switcher {
   private static final float SCALE = 0.6F;
   private static final float GAP = 10.0F;
   private static final float CW = 108.00001F;
   private static final float CH = 228.00002F;
   private static boolean open;
   private static long openedAt;
   private static long closingAt;
   private static App closingTo;
   private static float scroll;
   private static float scrollTarget;
   private static double pressX;
   private static double pressY;
   private static double lastX;
   private static boolean pressed;
   private static boolean horizontal;
   private static boolean vertical;
   private static int dragCard = -1;
   private static float dragY;
   private static App flying;
   private static float flyX;
   private static float flyY0;
   private static long flyAt;
   private static final float CY = 81.99999F;
   private static float velocity;
   private static float dragShown;
   private static long lastStep;
   private static long lastMove;
   private static int gapIndex = -1;
   private static long gapAt;
   private static int lastDragCard = -1;

   private Switcher() {
   }

   public static boolean isOpen() {
      return open;
   }

   public static void cancel() {
      open = false;
      closingAt = 0L;
   }

   public static boolean show() {
      if (!Phone.get().recents().isEmpty() && !Phone.get().locked()) {
         open = true;
         openedAt = System.currentTimeMillis();
         closingAt = 0L;
         scrollTarget = 0.0F;
         scroll = 0.0F;
         Sounds.play(Sounds.TAP, 0.8F, 0.3F);
         return true;
      } else {
         return false;
      }
   }

   public static void close(App to) {
      if (open && closingAt == 0L) {
         closingAt = System.currentTimeMillis();
         closingTo = to;
      }
   }

   private static float stride() {
      return 118.00001F;
   }

   private static float cardX(int i) {
      return G.W / 2.0F - 54.000004F + i * stride() - scroll;
   }

   private static float ease(float t) {
      return 1.0F - (float)Math.pow(1.0F - Math.min(1.0F, Math.max(0.0F, t)), 3.0);
   }

   private static float spring(float t) {
      t = Math.min(1.0F, Math.max(0.0F, t));
      float u = t - 1.0F;
      return 1.0F + 2.0F * u * u * u + 1.0F * u * u;
   }

   public static void render(G g, float pt) {
      Phone phone = Phone.get();
      List<App> recents = new ArrayList<>(phone.recents());
      long now = System.currentTimeMillis();
      float in = spring((float)(now - openedAt) / 420.0F);
      float out = closingAt == 0L ? 0.0F : ease((float)(now - closingAt) / 320.0F);
      if (closingAt != 0L && now - closingAt >= 320L) {
         open = false;
         App to = closingTo;
         closingAt = 0L;
         if (to != null) {
            phone.openDirect(to);
         } else {
            phone.goHomeDirect();
         }
      } else {
         long nn = System.nanoTime();
         float dt = lastStep == 0L ? 1.0F : Math.min(4.0F, (float)(nn - lastStep) / 1.6666666E7F);
         lastStep = nn;
         float maxScroll = Math.max(0.0F, (recents.size() - 1) * stride());
         if (!pressed) {
            if (Math.abs(velocity) > 0.3F) {
               scroll = scroll + velocity * dt;
               velocity = velocity * (float)Math.pow(0.9, dt);
               if (scroll < 0.0F || scroll > maxScroll) {
                  velocity = velocity * (float)Math.pow(0.5, dt);
               }

               int idx = Math.round(scroll / stride());
               scrollTarget = Math.max(0, Math.min(recents.size() - 1, idx)) * stride();
            } else {
               velocity = 0.0F;
               scroll = scroll + (scrollTarget - scroll) * (1.0F - (float)Math.pow(0.78, dt));
               if (Math.abs(scrollTarget - scroll) < 0.2F) {
                  scroll = scrollTarget;
               }
            }
         }

         float dragGoal = dragCard >= 0 && vertical ? Math.min(0.0F, dragY) : 0.0F;
         dragShown = dragShown + (dragGoal - dragShown) * (1.0F - (float)Math.pow(pressed ? 0.3 : 0.7, dt));
         if (Math.abs(dragGoal - dragShown) < 0.2F) {
            dragShown = dragGoal;
         }

         float gap = gapIndex < 0 ? 0.0F : 1.0F - ease((float)(now - gapAt) / 300.0F);
         if (gap <= 0.0F) {
            gapIndex = -1;
         }

         Wallpapers.draw(g, Settings.get().wallpaper, 0, 0, G.W, G.H);
         g.fill(0, 0, G.W, G.H, (int)(150.0F * in * (1.0F - out)) << 24);
         Matrix3x2fStack pose = g.g.pose();
         List<Integer> order = new ArrayList<>();

         for (int i = recents.size() - 1; i >= 0; i--) {
            order.add(i);
         }

         if (closingTo != null && closingAt != 0L) {
            int ci = recents.indexOf(closingTo);
            if (ci >= 0) {
               order.remove(Integer.valueOf(ci));
               order.add(ci);
            }
         }

         for (int i : order) {
            App app = recents.get(i);
            float x = cardX(i);
            float y = 81.99999F;
            float s = 0.6F;
            if (i == 0) {
               s = lerp(1.0F, 0.6F, in);
               x = lerp(0.0F, x, in);
               y = lerp(0.0F, y, in);
            } else {
               x += (1.0F - in) * G.W * 0.6F;
            }

            if (out > 0.0F) {
               if (app == closingTo) {
                  s = lerp(s, 1.0F, out);
                  x = lerp(x, 0.0F, out);
                  y = lerp(y, 0.0F, out);
               } else {
                  y += out * 30.0F;
               }
            }

            if (i == dragCard || dragCard < 0 && i == lastDragCard) {
               y += dragShown;
            }

            if (gapIndex >= 0 && i >= gapIndex) {
               x += gap * stride();
            }

            float off = Math.abs(x + w0() / 2.0F - G.W / 2.0F) / G.W;
            if (out == 0.0F) {
               float k = 1.0F - Math.min(0.06F, off * 0.08F);
               float cx0 = x + G.W * s / 2.0F;
               float cy0 = y + G.H * s / 2.0F;
               s *= k;
               x = cx0 - G.W * s / 2.0F;
               y = cy0 - G.H * s / 2.0F;
            }

            if (!(x > G.W + 4) && !(x + G.W * s < -4.0F)) {
               float w = G.W * s;
               float h = G.H * s;
               if (out == 0.0F && in > 0.6F) {
                  g.image(app.icon(), x + 2.0F, y - 13.0F, 10.0F, 10.0F, 128, 128);
                  g.text(app.name(), x + 15.0F, y - 11.0F, -1, 0.6F);
               }

               g.fill(Math.round(x) - 1, Math.round(y) - 1, Math.round(w) + 2, Math.round(h) + 2, 1140850688);
               g.clip(Math.round(x), Math.round(y), Math.max(1, Math.round(w)), Math.max(1, Math.round(h)));
               pose.pushMatrix();
               pose.translate(x, y);
               pose.scale(s, s);
               g.fill(0, 0, G.W, G.H, app.splashColor());

               try {
                  app.render(g, -1, -1, pt);
               } catch (Throwable var27) {
               }

               pose.popMatrix();
               g.unclip();
            }
         }

         if (flying != null) {
            float t = (float)(now - flyAt) / 280.0F;
            if (t >= 1.0F) {
               flying = null;
            } else {
               float yx = flyY0 - t * t * 308.0F - t * 40.0F;
               g.clip(Math.round(flyX), Math.round(yx), Math.round(108.00001F), Math.round(228.00002F));
               pose.pushMatrix();
               pose.translate(flyX, yx);
               pose.scale(0.6F, 0.6F);
               g.fill(0, 0, G.W, G.H, flying.splashColor());

               try {
                  flying.render(g, -1, -1, pt);
               } catch (Throwable var26) {
               }

               pose.popMatrix();
               g.unclip();
            }
         }

         if (recents.isEmpty() && flying == null && closingAt == 0L) {
            close(null);
         }
      }
   }

   private static float lerp(float a, float b, float t) {
      return a + (b - a) * t;
   }

   private static float w0() {
      return G.W * 0.6F;
   }

   public static void mouseClicked(double x, double y) {
      velocity = 0.0F;
      lastMove = 0L;
      lastX = x;
      pressX = x;
      pressY = y;
      pressed = true;
      vertical = false;
      horizontal = false;
      dragCard = cardAt(x, y);
      dragY = 0.0F;
   }

   public static void mouseDragged(double x, double y) {
      double tx = x - pressX;
      double ty = y - pressY;
      if (!horizontal && !vertical && Math.abs(tx) + Math.abs(ty) > 5.0) {
         if (Math.abs(ty) > Math.abs(tx) && dragCard >= 0 && ty < 0.0) {
            vertical = true;
         } else {
            horizontal = true;
         }
      }

      if (horizontal) {
         float d = (float)(x - lastX);
         float max = Math.max(0.0F, (Phone.get().recents().size() - 1) * stride());
         if (scroll < 0.0F || scroll > max) {
            d *= 0.4F;
         }

         scroll -= d;
         scrollTarget = scroll;
         long now = System.nanoTime();
         float frames = Math.max(1.0F, (float)(now - lastMove) / 1.6666666E7F);
         velocity = lastMove != 0L && !(frames > 6.0F) ? velocity * 0.4F - d / Math.min(frames, 3.0F) * 0.6F : -d;
         lastMove = now;
      } else if (vertical) {
         dragY = (float)ty;
      }

      lastX = x;
   }

   public static void mouseReleased(double x, double y) {
      pressed = false;
      if (!horizontal || System.nanoTime() - lastMove > 90000000L) {
         velocity = 0.0F;
      }

      velocity = Math.max(-40.0F, Math.min(40.0F, velocity));
      lastDragCard = dragCard;
      List<App> recents = Phone.get().recents();
      if (vertical && dragCard >= 0 && dragCard < recents.size()) {
         if (dragY < -45.0F) {
            flying = recents.get(dragCard);
            flyX = cardX(dragCard);
            flyY0 = 81.99999F + dragY;
            flyAt = System.currentTimeMillis();
            gapIndex = dragCard;
            gapAt = flyAt;
            dragShown = 0.0F;
            lastDragCard = -1;
            Phone.get().removeRecent(flying);
            Sounds.play(Sounds.CLOSE, 1.1F, 0.6F);
         }
      } else if (!horizontal) {
         int c = cardAt(x, y);
         if (c >= 0 && c < recents.size()) {
            close(recents.get(c));
         } else {
            close(null);
         }
      }

      int n = Math.max(1, Phone.get().recents().size());
      int idx = Math.round((scroll + velocity * 8.0F) / stride());
      scrollTarget = Math.max(0, Math.min(n - 1, idx)) * stride();
      if (velocity != 0.0F) {
         velocity = 0.0F;
      }

      dragCard = -1;
      dragY = 0.0F;
      horizontal = false;
      vertical = false;
   }

   private static int cardAt(double x, double y) {
      int n = Phone.get().recents().size();

      for (int i = 0; i < n; i++) {
         float cx = cardX(i);
         if (x >= cx && x < cx + 108.00001F && y >= 81.99999F && y < 310.0) {
            return i;
         }
      }

      return -1;
   }
}
