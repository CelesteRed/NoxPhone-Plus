package dev.phonemod.phone.media;
public final class VideoFramePlanChecks {
   public static void run() {
      assert !VideoFramePlan.promote(2, -1, 3);
      assert !VideoFramePlan.promote(2, 5, 3);
      assert VideoFramePlan.promote(2, 3, 3);
      assert VideoFramePlan.promote(2, 3, 9); // show most recent ready frame during decoder lag
      assert !VideoFramePlan.promote(9, 3, 2); // seek back: do not show wrong spare frame
      assert VideoFramePlan.promote(9, 3, 3);
      assert VideoFramePlan.next(3, 4, 3, 4) == -1;
      assert VideoFramePlan.next(3, 4, 8, 9) == 8;
      assert VideoFramePlan.next(3, 4, 3, 3) == -1;
      assert VideoFramePlan.next(3, 1, 3, 4) == 4;
      System.out.println("PASS video frame handoff, late-frame skipping, seeking and bounded prefetch");
   }
   public static void main(String[] args) { run(); }
}
