package dev.phonemod.phone.apps;

import java.util.List;
import java.util.function.Function;

/** Keep the current reel across refreshes and navigation rather than jumping to index zero. */
public final class ReelNavigationChecks {
   public static void run() {
      var ids = List.of("first", "second", "third");
      assert ReelNavigation.restore(ids, Function.identity(), "second", 1) == 1;
      assert ReelNavigation.restore(List.of("new", "first", "second", "third"), Function.identity(), "second", 1) == 2;
      assert ReelNavigation.restore(List.of("third", "second"), Function.identity(), "second", 2) == 1;
      assert ReelNavigation.restore(List.of("first"), Function.identity(), "second", 5) == 0;
      assert ReelNavigation.restore(List.<String>of(), Function.identity(), "second", 5) == 0;
      assert ReelNavigation.restore(ids, Function.identity(), null, 2) == 2;
      System.out.println("PASS reel selection retention, refreshed feed ordering and removed reel fallback");
   }
   public static void main(String[] args) { run(); }
}
