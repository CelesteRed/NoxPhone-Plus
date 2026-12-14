package dev.phonemod.phone.ui;

import dev.phonemod.phone.Ids;
import dev.phonemod.phone.apps.ClockApp;
import dev.phonemod.phone.apps.MusicApp;
import dev.phonemod.phone.apps.WeatherApp;
import dev.phonemod.phone.media.DynImage;
import dev.phonemod.phone.media.Images;
import dev.phonemod.phone.media.MusicPlayer;
import dev.phonemod.phone.media.Photos;
import dev.phonemod.phone.media.Playing;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.TextStyle;
import java.util.List;
import java.util.Locale;
import org.joml.Matrix3x2fStack;

public final class Widgets {
   public static final String[] HOME = new String[]{"clock", "weather", "music", "photos", "calendar"};
   public static final String[] HOME_NAMES = new String[]{"Clock", "Weather", "Music", "Photos", "Batteries", "Calendar"};
   public static final String[] LOCK = new String[]{"weather", "alarm", "date", "music"};
   public static final String[] LOCK_NAMES = new String[]{"Weather", "Next Alarm", "Date", "Now Playing"};
   private static final int R = 14;

   private Widgets() {
   }

   public static String name(String type) {
      for (int i = 0; i < HOME.length; i++) {
         if (HOME[i].equals(type)) {
            return HOME_NAMES[i];
         }
      }

      for (int ix = 0; ix < LOCK.length; ix++) {
         if (LOCK[ix].equals(type)) {
            return LOCK_NAMES[ix];
         }
      }

      return type;
   }

   public static String app(String type) {
      return switch (type) {
         case "clock", "alarm" -> "clock";
         case "weather" -> "weather";
         case "music" -> "music";
         case "photos" -> "photos";
         default -> "clock";
      };
   }

   public static void home(G g, String type, int x, int y, int w, int h, boolean medium) {
      switch (type) {
         case "clock":
            clock(g, x, y, w, h, medium);
            break;
         case "weather":
            weather(g, x, y, w, h, medium);
            break;
         case "music":
            music(g, x, y, w, h, medium);
            break;
         case "photos":
            photos(g, x, y, w, h, medium);
            break;
         default:
            calendar(g, x, y, w, h, medium);
      }
   }

   private static void clock(G g, int x, int y, int w, int h, boolean medium) {
      boolean dark = Theme.dark();
      g.round(x, y, w, h, 14, dark ? -14935010 : -1);
      LocalTime t = LocalTime.now();
      double sec = t.getSecond() + t.getNano() / 1.0E9;
      int size = Math.min(h, medium ? h : w) - 12;
      int cx = medium ? x + 6 + size / 2 : x + w / 2;
      int cy = y + h / 2;
      analog(g, cx, cy, size / 2, t.getHour(), t.getMinute(), sec, dark);
      if (medium) {
         int tx = x + size + 18;
         g.text(LocalDate.now().getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.getDefault()).toUpperCase(), tx, y + 12, -50384, 0.5F);
         g.text(PhoneRenderer.time(), tx, y + 20, dark ? -1 : -16777216, 1.6F);
         String al = ClockApp.nextAlarm();
         g.text(al == null ? "No alarms" : "Alarm " + al, tx, y + h - 18, Theme.sub(), 0.55F);
      }
   }

   public static void analog(G g, int cx, int cy, int r, int hour, int minute, double sec, boolean dark) {
      int fg = dark ? -1 : -16777216;

      for (int i = 0; i < 12; i++) {
         boolean major = i % 3 == 0;
         hand(g, cx, cy, i * 30, r - (major ? 5 : 4), r - 1, major ? 1.4F : 0.8F, fg & 16777215 | (major ? -16777216 : -1728053248));
      }

      if (r > 22) {
         for (int i = 1; i <= 12; i++) {
            double a = Math.toRadians(i * 30);
            g.center(String.valueOf(i), (float)(cx + Math.sin(a) * (r - 10)), (float)(cy - Math.cos(a) * (r - 10)) - 2.6F, fg, 0.45F);
         }
      }

      float mAng = (float)((minute + sec / 60.0) * 6.0);
      float hAng = (float)((hour % 12 + minute / 60.0) * 30.0);
      hand(g, cx, cy, hAng, -2.0F, r * 0.5F, 2.2F, fg);
      hand(g, cx, cy, mAng, -2.0F, r * 0.78F, 1.6F, fg);
      hand(g, cx, cy, (float)(sec * 6.0), -5.0F, r * 0.86F, 0.7F, -27392);
      g.circle(cx, cy, 2, -27392);
      g.circle(cx, cy, 1, dark ? -14935010 : -1);
   }

   private static void hand(G g, int cx, int cy, float deg, float r0, float r1, float width, int c) {
      Matrix3x2fStack pose = g.g.pose();
      pose.pushMatrix();
      pose.translate(cx, cy);
      pose.rotate((float)Math.toRadians(deg));
      pose.scale(width / 10.0F, 1.0F);
      g.fill(-5, Math.round(-r1), 10, Math.max(1, Math.round(r1 - r0)), c);
      pose.popMatrix();
   }

   private static void gradient(G g, int x, int y, int w, int h, int top, int bottom) {
      g.round(x, y, w, h, 14, bottom);
      int steps = 12;

      for (int i = 0; i < steps; i++) {
         float f = (float)i / steps;
         int c = mix(top, bottom, f);
         int yy = y + Math.round(h * 0.7F * f);
         int hh = Math.round(h * 0.7F / steps) + 1;
         if (i == 0) {
            g.round(x, yy, w, Math.max(hh, 28), 14, c);
         } else {
            g.fill(x, yy + 14, w, hh, c);
         }
      }

      g.fill(x, y + 14, w, Math.max(0, Math.round(h * 0.06F)), top);
   }

   static int mix(int a, int b, float t) {
      int ar = a >> 16 & 0xFF;
      int ag = a >> 8 & 0xFF;
      int ab = a & 0xFF;
      int br = b >> 16 & 0xFF;
      int bg = b >> 8 & 0xFF;
      int bb = b & 0xFF;
      return 0xFF000000 | Math.round(ar + (br - ar) * t) << 16 | Math.round(ag + (bg - ag) * t) << 8 | Math.round(ab + (bb - ab) * t);
   }

   private static void weather(G g, int x, int y, int w, int h, boolean medium) {
      WeatherApp.Now n = WeatherApp.now();
      boolean day = n.hour() >= 6.0 && n.hour() < 18.5;
      int top = !n.rain() && !n.snow() ? (day ? -13664019 : -15326914) : -11114630;
      int bot = !n.rain() && !n.snow() ? (day ? -9718793 : -13747610) : -8548960;
      gradient(g, x, y, w, h, top, bot);
      g.text(g.ellipsize(n.place(), (medium ? w / 2 : w) - 14, 0.6F), x + 9, y + 8, -1, 0.6F);
      g.text(n.temp() + "°F", x + 8, y + 16, -1, 2.2F);
      WeatherApp.weatherIcon(g, x + 14, y + h - 22, n, n.hour());
      g.text(n.cond(), x + 9, y + h - 15, -1, 0.5F);
      g.text("H:" + (n.temp() + 6) + "° L:" + (n.temp() - 9) + "°", x + 9, y + h - 9, -570425345, 0.48F);
      if (medium) {
         int cols = 5;
         int cw = (w / 2 - 6) / cols;

         for (int i = 0; i < cols; i++) {
            int cx = x + w / 2 + cw * i + cw / 2;
            double hr = (n.hour() + i + 1.0) % 24.0;
            int hh = (int)hr;
            String label = (hh % 12 == 0 ? 12 : hh % 12) + (hh < 12 ? "AM" : "PM");
            g.center(label, cx, y + 24, -570425345, 0.42F);
            WeatherApp.weatherIcon(g, cx, y + 38, n, hr);
            int temp = n.temp() + (int)Math.round(4.0 * Math.sin((hr - 9.0) / 24.0 * Math.PI * 2.0));
            g.center(temp + "°", cx, y + 48, -1, 0.5F);
         }
      }
   }

   private static void music(G g, int x, int y, int w, int h, boolean medium) {
      boolean live = Playing.active();
      MusicPlayer.Song s = MusicPlayer.current();
      if (!live && !MusicPlayer.owned().isEmpty()) {
         s = MusicPlayer.owned().get(0);
      }

      int bg = s != null ? mix(s.color() | 0xFF000000, -16777216, 0.45F) : (live ? -14800350 : -13882322);
      g.round(x, y, w, h, 14, bg);
      if (!live && s == null) {
         g.center("No music yet", x + w / 2.0F, y + h / 2.0F - 3.0F, -1426063361, 0.55F);
      } else {
         int art = medium ? h - 16 : Math.min(w, h) / 2;
         if (live) {
            Playing.art(g, x + 8, y + 8, art);
         } else {
            MusicApp.art(g, s, x + 8, y + 8, art);
         }

         String title = live ? Playing.title() : s.title();
         String artist = live ? Playing.artist() : s.artist();
         boolean playing = live && Playing.playing();
         int tx = medium ? x + art + 16 : x + 9;
         int ty = medium ? y + 10 : y + art + 13;
         int tw = medium ? w - art - 24 : w - 16;
         g.text(g.ellipsize(title, tw, 0.6F), tx, ty, -1, 0.6F);
         g.text(g.ellipsize(artist, tw, 0.5F), tx, ty + 9, -1426063361, 0.5F);
         if (!medium) {
            if (playing) {
               MusicApp.bars(g, x + w - 16, y + 12, -1);
            }
         } else {
            float f = live ? Playing.progress() : 0.0F;
            g.round(tx, y + h - 26, tw, 2, 1, 1157627903);
            g.round(tx, y + h - 26, Math.max(2, Math.round(tw * f)), 2, 1, -570425345);
            int cy = y + h - 13;
            MusicApp.prevIcon(g, tx + tw / 2 - 22, cy, 3, -1);
            MusicApp.playIcon(g, tx + tw / 2, cy, 4, -1, !playing);
            MusicApp.nextIcon(g, tx + tw / 2 + 22, cy, 3, -1);
         }
      }
   }

   public static Integer musicButton(int x, int y, int w, int h, double mx, double my) {
      int art = h - 16;
      int tx = x + art + 16;
      int tw = w - art - 24;
      int cy = y + h - 13;
      if (!(my < cy - 8) && !(my > cy + 8)) {
         if (Math.abs(mx - (tx + tw / 2 - 22)) < 9.0) {
            return -1;
         } else if (Math.abs(mx - (tx + tw / 2)) < 9.0) {
            return 0;
         } else {
            return Math.abs(mx - (tx + tw / 2 + 22)) < 9.0 ? 1 : null;
         }
      } else {
         return null;
      }
   }

   private static void photos(G g, int x, int y, int w, int h, boolean medium) {
      List<Path> ph = Photos.images();
      if (ph.isEmpty()) {
         gradient(g, x, y, w, h, -27392, -53931);
         g.center("No photos yet", x + w / 2.0F, y + h / 2.0F - 3.0F, -1, 0.55F);
      } else {
         long now = System.currentTimeMillis();
         int i = (int)(now / 8000L % ph.size());
         float fade = Math.min(1.0F, (float)(now % 8000L) / 700.0F);
         DynImage prev = Images.file(ph.get((i + ph.size() - 1) % ph.size()), 320);
         DynImage cur = Images.file(ph.get(i), 320);
         g.round(x, y, w, h, 14, -13882322);
         if (prev != null && fade < 1.0F) {
            g.roundCover(prev.id, x, y, w, h, prev.width(), prev.height(), 14, -1);
         }

         if (cur != null) {
            g.roundCover(cur.id, x, y, w, h, cur.width(), cur.height(), 14, (int)(fade * 255.0F) << 24 | 16777215);
         }

         for (int k = 0; k < 5; k++) {
            g.fill(x + 7, y + h - 24 + k * 4, w - 14, 4, k * 16 << 24);
         }

         String date = LocalDate.now().getMonth().getDisplayName(TextStyle.SHORT, Locale.getDefault()).toUpperCase() + " " + LocalDate.now().getDayOfMonth();
         g.text("FOR YOU", x + 8, y + h - 18, -570425345, 0.42F);
         g.text(date, x + 8, y + h - 12, -1, 0.6F);
      }
   }

   public static void ring(G g, int cx, int cy, int r, float f, int on, int off) {
      int n = Math.max(24, r * 3);

      for (int i = 0; i < n; i++) {
         float t = (float)i / n;
         double a = t * Math.PI * 2.0;
         int c = t < f ? on : off;
         hand(g, cx, cy, (float)Math.toDegrees(a), r - 2.4F, r, 2.2F, c);
      }
   }

   private static void calendar(G g, int x, int y, int w, int h, boolean medium) {
      boolean dark = Theme.dark();
      g.round(x, y, w, h, 14, dark ? -14935010 : -1);
      LocalDate d = LocalDate.now();
      int fg = dark ? -1 : -16777216;
      g.text(d.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.getDefault()).toUpperCase(), x + 9, y + 9, -50384, 0.5F);
      g.text(String.valueOf(d.getDayOfMonth()), x + 8, y + 16, fg, 2.6F);
      String al = ClockApp.nextAlarm();
      if (!medium) {
         g.text(al == null ? "No events today" : "Alarm " + al, x + 9, y + h - 14, Theme.sub(), 0.48F);
      } else {
         int gx = x + w / 2 - 4;
         int cw = (w / 2 - 4) / 7;
         String[] wd = new String[]{"M", "T", "W", "T", "F", "S", "S"};

         for (int i = 0; i < 7; i++) {
            g.center(wd[i], gx + cw * i + cw / 2.0F, y + 8, Theme.sub(), 0.4F);
         }

         LocalDate first = d.withDayOfMonth(1);
         int off = first.getDayOfWeek().getValue() - 1;

         for (int day = 1; day <= d.lengthOfMonth(); day++) {
            int idx = off + day - 1;
            int col = idx % 7;
            int row = idx / 7;
            float cx = gx + cw * col + cw / 2.0F;
            float cy = y + 17 + row * 7.5F;
            if (day == d.getDayOfMonth()) {
               g.circle(Math.round(cx), Math.round(cy + 2.0F), 4, -50384);
            }

            g.center(String.valueOf(day), cx, cy, day == d.getDayOfMonth() ? -1 : fg, 0.38F);
         }

         g.text(al == null ? "No events today" : "Alarm " + al, x + 9, y + h - 12, Theme.sub(), 0.48F);
      }
   }

   public static void lock(G g, String type, int cx, int cy, int r, int color) {
      int c = color | 0xFF000000;
      g.circle(cx, cy, r, 872415231);
      switch (type) {
         case "weather":
            WeatherApp.Now n = WeatherApp.now();
            g.center(n.temp() + "°F", cx + 1, cy - 1, c, 0.65F);
            g.center(shortCond(n), cx, cy - 10, c, 0.36F);
            break;
         case "alarm":
            String al = ClockApp.nextAlarm();
            g.image(Ids.of("textures/ui/bell.png"), cx - 4, cy - 11, 8.0F, 8.0F, 64, 64, c);
            g.center(al == null ? "Off" : al.replace(" AM", "").replace(" PM", ""), cx, cy - 1, c, 0.55F);
            if (al != null) {
               g.center(al.endsWith("AM") ? "AM" : (al.endsWith("PM") ? "PM" : ""), cx, cy + 6, c, 0.38F);
            }
            break;
         case "date":
            LocalDate d = LocalDate.now();
            g.center(d.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.getDefault()).toUpperCase(), cx, cy - 9, c, 0.42F);
            g.center(String.valueOf(d.getDayOfMonth()), cx, cy - 3, c, 1.0F);
            break;
         default:
            if (Playing.playing()) {
               long t = System.currentTimeMillis();

               for (int i = 0; i < 4; i++) {
                  int bh = 3 + (int)(5.0 * (0.5 + 0.5 * Math.sin(t / 140.0 + i * 1.7)));
                  g.round(cx - 7 + i * 4, cy + 4 - bh, 2, bh, 1, c);
               }
            } else {
               MusicApp.playIcon(g, cx + 1, cy, 5, c, true);
            }
      }
   }

   private static String shortCond(WeatherApp.Now n) {
      if (n.thunder()) {
         return "STORM";
      } else if (n.snow()) {
         return "SNOW";
      } else if (n.rain()) {
         return "RAIN";
      } else {
         boolean day = n.hour() >= 6.0 && n.hour() < 18.5;
         return day ? "SUNNY" : "CLEAR";
      }
   }
}
