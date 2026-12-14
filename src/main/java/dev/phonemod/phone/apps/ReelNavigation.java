package dev.phonemod.phone.apps;

import java.util.List;
import java.util.function.Function;

/** Restore a reel by post ID when a refreshed feed inserts or removes entries. */
final class ReelNavigation {
   private ReelNavigation() {}

   static <T> int restore(List<T> items, Function<T, String> id, String anchor, int fallback) {
      if (anchor != null) {
         for (int i = 0; i < items.size(); i++) {
            if (anchor.equals(id.apply(items.get(i)))) return i;
         }
      }
      return Math.clamp(fallback, 0, Math.max(0, items.size() - 1));
   }
}
