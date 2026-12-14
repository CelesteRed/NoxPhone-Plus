package dev.phonemod.lab;

import java.util.UUID;

public final class GroupRouteChecks {
   public static void main(String[] args) { run(); }
   public static void run() {
      if (!GroupRouteChecks.class.desiredAssertionStatus()) throw new AssertionError("Assertions disabled");
      var a = new GroupRoute.Session(UUID.randomUUID(), 1, true);
      var b = new GroupRoute.Session(UUID.randomUUID(), 2, true);
      var c = new GroupRoute.Session(UUID.randomUUID(), 3, true);
      var legacy = new GroupRoute.Session(UUID.randomUUID(), 4, false);
      var replaced = new GroupRoute.Session(a.peer(), 5, true);
      var clock = new java.util.concurrent.atomic.AtomicLong(1000);
      var call = new GroupRoute(a, b, (from, to) -> !to.equals(legacy.peer()), clock::get);
      long r = call.revision();
      byte[] frame = {42};
      assert call.voice(a, r, 0, frame).isEmpty();
      assert !call.accept(replaced, r);
      assert call.accept(a, r) && call.accept(b, r);
      assert !call.invite(a, legacy, r);
      var first = call.voice(a, r, 2, frame);
      assert first.size() == 1 && first.getFirst().recipient().equals(b) && call.valid(first.getFirst());
      assert first.getFirst().sequence() == 2;
      clock.addAndGet(500_000_001L);
      assert !call.valid(first.getFirst());
      frame[0] = 0;
      assert first.getFirst().payload()[0] == 42;
      first.getFirst().payload()[0] = 7;
      assert first.getFirst().payload()[0] == 42;
      assert call.voice(replaced, r, 3, frame).isEmpty();
      assert call.voice(a, r, 2, frame).isEmpty();
      assert call.voice(a, r, 1, frame).size() == 1; // reordered, not replayed
      assert call.voice(a, r, 1, frame).isEmpty();
      assert call.voice(a, r, 65, frame).size() == 1;
      assert call.voice(a, r, 0, frame).isEmpty();
      assert call.voice(b, r, 1, frame).size() == 1; // independent sequence space
      assert call.invite(a, c, r);
      long expanded = call.revision();
      assert !call.valid(first.getFirst()) && call.voice(a, r, 66, frame).isEmpty();
      assert call.accept(a, expanded) && call.accept(b, expanded);
      assert call.voice(a, expanded, 66, frame).isEmpty();
      assert call.accept(c, expanded);
      assert call.voice(a, expanded, 0, frame).size() == 2;
      long stream = call.offerScreen(a, expanded);
      assert stream > 0 && call.screen(a, expanded, stream, 0, frame).isEmpty();
      assert call.viewScreen(b, a.peer(), expanded, stream);
      var screen = call.screen(a, expanded, stream, 0, frame);
      assert screen.size() == 1 && screen.getFirst().recipient().equals(b) && call.valid(screen.getFirst());
      clock.addAndGet(250_000_001L);
      assert !call.valid(screen.getFirst());
      screen = call.screen(a, expanded, stream, 1, frame);
      assert screen.size() == 1 && call.valid(screen.getFirst());
      assert call.screen(a, expanded, stream, 0, frame).isEmpty();
      assert call.stopViewing(b, a.peer(), expanded, stream) && !call.valid(screen.getFirst());
      assert call.viewScreen(b, a.peer(), expanded, stream) && !call.valid(screen.getFirst());
      assert call.stopScreen(a, expanded);
      assert call.offerScreen(a, expanded) != stream;
      assert call.disconnect(c);
      assert !call.valid(screen.getFirst());
      assert call.voice(a, expanded, 1, frame).isEmpty();
      assert call.voice(a, call.revision(), 1, new byte[1276]).isEmpty();
      assert !call.disconnect(replaced);
      assert call.disconnect(a);
      assert call.voice(b, call.revision(), 0, frame).isEmpty();
      // A mutable contact policy is checked both when routing and before dispatch.
      var allow = new java.util.concurrent.atomic.AtomicBoolean(true);
      var guarded = new GroupRoute(a, b, (from, to) -> allow.get());
      long g = guarded.revision();
      assert guarded.accept(a, g) && guarded.accept(b, g);
      var pending = guarded.voice(a, g, 0, frame).getFirst();
      allow.set(false);
      assert !guarded.valid(pending) && guarded.voice(a, g, 1, frame).isEmpty();
      System.out.println("PASS group route capability, session binding, independent replay windows, consented fan-out, screen revocation and queued-delivery checks");
   }
}
