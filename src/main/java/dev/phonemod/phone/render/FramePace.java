package dev.phonemod.phone.render;

final class FramePace {
   boolean slow;
   private long last, start;
   private int frames, streak;

   void sample(long now) {
      long gap = now - last;
      last = now;
      if (gap <= 0 || gap > 250_000_000L || start == 0) {
         start = now;
         frames = streak = 0;
         return;
      }
      frames++;
      if (now - start < 1_000_000_000L) return;
      long mean = (now - start) / frames;
      if (slow ? mean < 17_000_000L : mean > 25_000_000L) streak++;
      else streak = 0;
      if (streak >= (slow ? 5 : 3)) {
         slow = !slow;
         streak = 0;
      }
      start = now;
      frames = 0;
   }
}
