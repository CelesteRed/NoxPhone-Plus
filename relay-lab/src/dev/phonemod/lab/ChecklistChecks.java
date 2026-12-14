package dev.phonemod.lab;

import java.time.*;
import java.util.UUID;
import dev.phonemod.lab.SharedChecklist.Peer;

public class ChecklistChecks {
   private static void reject(Class<? extends RuntimeException> expected, Runnable action) {
      try {
         action.run();
         throw new AssertionError("Accepted invalid operation");
      } catch (RuntimeException actual) {
         if (!expected.isInstance(actual)) throw actual;
      }
   }

   public static void run() {
      Peer a = new Peer(UUID.randomUUID(), 1);
      Peer b = new Peer(UUID.randomUUID(), 1);
      Peer other = new Peer(UUID.randomUUID(), 1);
      Clock clock = Clock.systemUTC();
      reject(IllegalArgumentException.class, () -> new SharedChecklist(a, new Peer(b.id(), 0), clock));
      SharedChecklist list = new SharedChecklist(a, b, clock);
      reject(SecurityException.class, () -> list.read(b));
      reject(SecurityException.class, () -> list.accept(a));
      list.accept(b);
      reject(SecurityException.class, () -> list.accept(b));
      reject(SecurityException.class, () -> list.add(other, 0, "stone"));
      reject(IllegalArgumentException.class, () -> list.add(a, 0, "x".repeat(121)));
      list.add(a, 0, "stone");
      var first = list.read(b);
      list.mark(b, first.revision(), 0, true);
      assert list.read(a).items().getFirst().done() && !first.items().getFirst().done();
      reject(IllegalStateException.class, () -> list.mark(a, first.revision(), 0, false));
      reject(SecurityException.class, () -> list.close(other));
      list.close(b);
      reject(IllegalStateException.class, () -> list.read(a));
      System.out.println("PASS isolated checklist capability, consent, edits, stale revisions and revocation");
   }
}
