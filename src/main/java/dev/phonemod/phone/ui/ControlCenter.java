package dev.phonemod.phone.ui;

import dev.phonemod.phone.Ids;
import dev.phonemod.phone.Phone;
import dev.phonemod.phone.Sounds;
import dev.phonemod.phone.apps.MusicApp;
import dev.phonemod.phone.apps.SettingsApp;
import dev.phonemod.phone.data.Settings;
import dev.phonemod.phone.media.Playing;
import dev.phonemod.phone.net.RelayClient;
import dev.phonemod.phone.render.Flashlight;
import org.joml.Matrix3x2fStack;

public final class ControlCenter {
   private static boolean open;
   private static boolean pressed;
   private static boolean pulling;
   private static boolean sliding;
   private static float shown;
   private static float target;
   private static double pressX;
   private static double pressY;
   private static int slider = -1;
   private static long lastStep;
   private static final int TOP = 44;
   private static final int PAD = 14;
   private static final int GAP = 8;
   private static final int TILE = 32;
   private static final int SLIDER_H = 72;

   private ControlCenter() {
   }

   public static boolean active() {
      return open || shown > 0.01F || pulling;
   }

   public static void close() {
      open = false;
      target = 0.0F;
      pulling = false;
   }

   public static boolean mouseClicked(double x, double y) {
      if (!Phone.get().locked() || open || y < 20.0 && x > G.W * 0.55) {
         if (open) {
            pressed = true;
            pressX = x;
            pressY = y;
            sliding = false;
            slider = sliderAt(x, y);
            return true;
         } else if (y < 20.0 && x > G.W * 0.55) {
            pulling = true;
            pressed = true;
            pressX = x;
            pressY = y;
            target = 0.0F;
            return true;
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   public static boolean mouseDragged(double x, double y) {
      if (!pressed) {
         return false;
      } else if (pulling) {
         target = (float)Math.max(0.0, Math.min(1.08, (y - pressY) / 170.0));
         return true;
      } else if (slider >= 0) {
         sliding = true;
         float v = sliderValue(y);
         Settings s = Settings.get();
         if (slider == 0) {
            s.brightness = Math.max(0.15F, v);
         } else {
            s.volume = v;
         }

         return true;
      } else {
         if (y < pressY - 6.0) {
            target = (float)Math.max(0.0, 1.0 - (pressY - y) / 170.0);
         }

         return true;
      }
   }

   public static boolean mouseReleased(double x, double y) {
      if (!pressed) {
         return false;
      } else {
         pressed = false;
         if (pulling) {
            pulling = false;
            open = target > 0.3F;
            target = open ? 1.0F : 0.0F;
            if (open) {
               Sounds.play(Sounds.TAP, 1.2F, 0.35F);
            }

            return true;
         } else if (slider >= 0) {
            if (!sliding) {
               float v = sliderValue(y);
               Settings s = Settings.get();
               if (slider == 0) {
                  s.brightness = Math.max(0.15F, v);
               } else {
                  s.volume = v;
               }
            }

            if (slider == 1) {
               Sounds.play(Sounds.TAP, 1.0F, 0.6F);
            }

            Settings.get().save();
            slider = -1;
            return true;
         } else if (target < 0.7F) {
            close();
            return true;
         } else {
            target = 1.0F;
            if (Math.abs(x - pressX) + Math.abs(y - pressY) < 5.0) {
               tap(x, y);
            }

            return true;
         }
      }
   }

   private static int col(int c) {
      return (G.W - 152) / 2 + c * 40;
   }

   private static int row(int r) {
      return 44 + r * 40;
   }

   private static int sliderAt(double x, double y) {
      if (G.in(x, y, col(2), row(1), 32, 72)) {
         return 0;
      } else {
         return G.in(x, y, col(3), row(1), 32, 72) ? 1 : -1;
      }
   }

   private static float sliderValue(double y) {
      return (float)Math.max(0.0, Math.min(1.0, (row(1) + 72 - y) / 72.0));
   }

   private static void tap(double x, double y) {
      Settings s = Settings.get();
      Phone p = Phone.get();
      if (G.in(x, y, col(0), row(0), 32, 32)) {
         RelayClient.get().reconnect();
         click();
      } else if (G.in(x, y, col(1), row(0), 32, 32)) {
         s.sounds = !s.sounds;
         s.save();
         click();
      } else if (G.in(x, y, col(2), row(0), 72, 32)) {
         s.dnd = (s.dnd + 1) % 3;
         s.save();
         click();
      } else if (G.in(x, y, col(0), row(1), 32, 32)) {
         s.darkMode = !s.darkMode;
         s.save();
         click();
      } else if (G.in(x, y, col(1), row(1), 32, 32)) {
         close();
         p.unlock();
         p.open("settings");
         if (p.current() instanceof SettingsApp settings) settings.openPerformance();
      } else if (G.in(x, y, col(0), row(2), 32, 32)) {
         Flashlight.toggle();
         click();
      } else if (G.in(x, y, col(1), row(2), 32, 32)) {
         close();
         p.unlock();
         p.open("clock");
      } else if (G.in(x, y, col(0), row(3), 32, 32)) {
         close();
         p.unlock();
         p.open("camera");
      } else if (G.in(x, y, col(1), row(3), 32, 32)) {
         close();
         p.unlock();
         p.open("notes");
      } else {
         int mx0 = col(2);
         int my0 = row(3) + 4;
         int mw = 72;
         int mh = 40;
         if (G.in(x, y, mx0, my0, mw, mh)) {
            double rx = x - (mx0 + mw / 2.0);
            if (y > my0 + mh - 18) {
               if (rx < -11.0) {
                  Playing.previous();
               } else if (rx > 11.0) {
                  Playing.next();
               } else {
                  Playing.toggle();
               }
            } else {
               close();
               p.unlock();
               p.open("music");
            }
         } else {
            if (y > row(3) + 32 + 10 || y < 34.0) {
               close();
            }
         }
      }
   }

   private static void click() {
      Sounds.play(Sounds.TOGGLE);
   }

   public static void render(G g, float pt) {
      long now = System.nanoTime();
      float dt = lastStep == 0L ? 1.0F : Math.min(4.0F, (float)(now - lastStep) / 1.6666666E7F);
      lastStep = now;
      float goal = !pulling && !pressed ? (open ? 1 : 0) : target;
      shown = shown + (goal - shown) * (1.0F - (float)Math.pow(!pulling && !pressed ? 0.72 : 0.45, dt));
      if (Math.abs(goal - shown) < 0.003F) {
         shown = goal;
      }

      if (!(shown <= 0.003F)) {
         float e = Math.min(1.0F, shown);
         g.fill(0, 0, G.W, G.H, (int)(e * 215.0F) << 24 | 1052692);
         Matrix3x2fStack pose = g.g.pose();
         pose.pushMatrix();
         float sc = 0.86F + 0.14F * shown;
         pose.translate(G.W, 0.0F);
         pose.scale(sc, sc);
         pose.translate(-G.W, -(1.0F - e) * 40.0F);
         int a = (int)(Math.min(1.0F, e * 1.4F) * 255.0F);
         Settings s = Settings.get();
         boolean relay = RelayClient.get().connected();
         tile(g, col(0), row(0), 32, 32, relay, -13318311, "wifi", a);
         tile(g, col(1), row(0), 32, 32, s.sounds, -16087809, "sound", a);
         boolean dnd = s.dnd > 0;
         int x = col(2);
         int y = row(0);
         int w = 72;
         g.round(x, y, w, 32, 12, alpha(dnd ? -1 : -432786376, a));
         g.circle(x + 15, y + 16, 9, alpha(dnd ? -10593050 : 1728053247, a));
         g.image(Ids.of("textures/ui/moon.png"), x + 9, y + 16 - 6, 12.0F, 12.0F, 64, 64, alpha(-1, a));
         g.text("Focus", x + 28, y + 16 - 7, alpha(dnd ? -16777216 : -1, a), 0.6F);

         g.text(switch (s.dnd) {
            case 1 -> "Muffled";
            case 2 -> "Silent";
            default -> "Off";
         }, x + 28, y + 16 + 1, alpha(dnd ? -11184811 : -1426063361, a), 0.5F);
         tile(g, col(0), row(1), 32, 32, s.darkMode, -14935010, "moon", a);
         tile(g, col(1), row(1), 32, 32, false, 0, "size", a);
         slider(g, col(2), row(1), s.brightness, "sun", a);
         slider(g, col(3), row(1), s.volume, "speaker", a);
         tile(g, col(0), row(2), 32, 32, Flashlight.on(), -1, "flashlight", a);
         tile(g, col(1), row(2), 32, 32, false, 0, "clock", a);
         tile(g, col(0), row(3), 32, 32, false, 0, "camera", a);
         tile(g, col(1), row(3), 32, 32, false, 0, "notes", a);
         int mx0 = col(2);
         int my0 = row(3) + 4;
         int mw = 72;
         int mh = 40;
         g.round(mx0, my0, mw, mh, 12, alpha(-432786376, a));
         if (!Playing.active()) {
            g.text("Not Playing", mx0 + 8, my0 + 7, alpha(-1426063361, a), 0.5F);
         } else {
            int as = 16;
            Playing.art(g, mx0 + 6, my0 + 4, as);
            g.text(g.ellipsize(Playing.title(), mw - as - 16, 0.5F), mx0 + as + 10, my0 + 5, alpha(-1, a), 0.5F);
            g.text(g.ellipsize(Playing.artist(), mw - as - 16, 0.42F), mx0 + as + 10, my0 + 13, alpha(-1711276033, a), 0.42F);
         }

         int cy = my0 + mh - 9;
         MusicApp.prevIcon(g, mx0 + mw / 2 - 22, cy, 3, alpha(-1, a));
         MusicApp.playIcon(g, mx0 + mw / 2, cy, 4, alpha(-1, a), !Playing.playing());
         MusicApp.nextIcon(g, mx0 + mw / 2 + 22, cy, 3, alpha(-1, a));
         g.center("Brightness", col(2) + 16.0F, row(1) + 72 + 4, alpha(-1426063361, a), 0.42F);
         g.center("Volume", col(3) + 16.0F, row(1) + 72 + 4, alpha(-1426063361, a), 0.42F);
         pose.popMatrix();
         g.round(G.W / 2 - 16, Math.round(row(3) + 32 + 26 - (1.0F - e) * 40.0F), 32, 3, 2, alpha(-1996488705, a));
      }
   }

   private static void tile(G g, int x, int y, int w, int h, boolean on, int onColor, String icon, int a) {
      boolean lightTile = on && (onColor & 16777215) == 16777215;
      g.round(x, y, w, h, 12, alpha(on ? onColor : -432786376, a));
      int ic = lightTile ? -14935010 : -1;
      g.image(Ids.of("textures/ui/" + icon + ".png"), x + w / 2.0F - 7.0F, y + h / 2.0F - 7.0F, 14.0F, 14.0F, 64, 64, alpha(ic, a));
   }

   private static void slider(G g, int x, int y, float v, String icon, int a) {
      int h = 72;
      g.round(x, y, 32, h, 12, alpha(-432786376, a));
      int fh = Math.round(h * Math.max(0.0F, Math.min(1.0F, v)));
      if (fh > 0) {
         g.clip(x, y + h - fh, 32, fh);
         g.round(x, y, 32, h, 12, alpha(-1, a));
         g.unclip();
      }

      g.image(Ids.of("textures/ui/" + icon + ".png"), x + 16.0F - 6.0F, y + h - 18, 12.0F, 12.0F, 64, 64, alpha(v > 0.12F ? -7434605 : -1, a));
   }

   private static int alpha(int c, int a) {
      int ca = (c >>> 24) * a / 255;
      return ca << 24 | c & 16777215;
   }
}
