package dev.phonemod.phone.media;

import dev.phonemod.phone.apps.MusicApp;
import dev.phonemod.phone.ui.G;
import dev.phonemod.phone.ui.Theme;

public final class Playing {
   private Playing() {
   }

   private static boolean disc() {
      return MusicPlayer.current() != null;
   }

   private static NowPlaying.Track pc() {
      NowPlaying.wake();
      return NowPlaying.track();
   }

   public static boolean active() {
      return disc() || pc() != null;
   }

   public static String title() {
      if (disc()) {
         return MusicPlayer.current().title();
      } else {
         NowPlaying.Track t = pc();
         return t == null ? "Not Playing" : t.title();
      }
   }

   public static String artist() {
      if (disc()) {
         return MusicPlayer.current().artist();
      } else {
         NowPlaying.Track t = pc();
         return t == null ? "" : t.artist();
      }
   }

   public static String source() {
      if (disc()) {
         return null;
      } else {
         NowPlaying.Track t = pc();
         return t == null ? null : t.appName();
      }
   }

   public static boolean playing() {
      if (disc()) {
         return MusicPlayer.playing();
      } else {
         NowPlaying.Track t = pc();
         return t != null && t.playing();
      }
   }

   public static float progress() {
      if (disc()) {
         MusicPlayer.Song s = MusicPlayer.current();
         return Math.min(1.0F, (float)MusicPlayer.elapsedMs() / (s.seconds() * 1000.0F));
      } else {
         NowPlaying.Track t = pc();
         return t != null && t.durMs() > 0L ? Math.min(1.0F, (float)t.position() / (float)t.durMs()) : 0.0F;
      }
   }

   public static void toggle() {
      if (disc()) {
         MusicPlayer.toggle();
      } else {
         NowPlaying.toggle();
      }
   }

   public static void next() {
      if (disc()) {
         MusicPlayer.next();
      } else {
         NowPlaying.next();
      }
   }

   public static void previous() {
      if (disc()) {
         MusicPlayer.previous();
      } else {
         NowPlaying.previous();
      }
   }

   public static void art(G g, int x, int y, int size) {
      if (disc()) {
         MusicApp.art(g, MusicPlayer.current(), x, y, size);
      } else {
         DynImage a = NowPlaying.art();
         int r = Math.max(2, size / 7);
         if (a != null) {
            g.roundCover(a.id, x, y, size, size, a.width(), a.height(), r, -1);
         } else {
            g.round(x, y, size, size, r, -12961220);
            g.center("♫", x + size / 2.0F, y + size / 2.0F - size * 0.12F, -7434605, Math.max(0.5F, size / 30.0F));
         }
      }
   }

   public static int sourceColor() {
      String s = source();
      return "Spotify".equals(s) ? -14829228 : Theme.sub();
   }
}
