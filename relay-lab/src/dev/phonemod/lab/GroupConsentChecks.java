package dev.phonemod.lab;

import java.util.Set;
import java.util.UUID;

public final class GroupConsentChecks {
   public static void main(String[] args) { run(); }
   public static void run() {
      UUID a = UUID.randomUUID(), b = UUID.randomUUID(), c = UUID.randomUUID(), stranger = UUID.randomUUID();
      GroupConsent call = new GroupConsent(a, b);
      long initial = call.revision();
      assert !call.canForward(a, b, initial);
      assert !call.accept(stranger, initial);
      assert call.accept(a, initial) && call.accept(b, initial);
      assert call.canForward(a, b, initial) && !call.canForward(a, stranger, initial);
      assert call.invite(a, c, initial);
      long expanded = call.revision();
      assert expanded != initial && !call.canForward(a, b, expanded) && !call.canForward(a, c, expanded);
      assert !call.accept(b, initial) && !call.invite(stranger, c, expanded);
      assert call.accept(a, expanded) && call.accept(b, expanded) && !call.canForward(a, b, expanded);
      assert call.accept(c, expanded) && call.canForward(b, c, expanded);
      assert !call.canShare(a, b, expanded, 0);
      long stream = call.offerScreen(a, expanded);
      assert stream > 0 && !call.canShare(a, b, expanded, stream);
      assert call.viewScreen(b, a, expanded, stream) && call.canShare(a, b, expanded, stream) && !call.canShare(a, c, expanded, stream);
      assert call.stopViewing(b, a, expanded, stream) && !call.canShare(a, b, expanded, stream);
      assert call.viewScreen(b, a, expanded, stream);
      assert call.stopScreen(a, expanded) && !call.canShare(a, b, expanded, stream);
      long newStream = call.offerScreen(a, expanded);
      assert newStream != stream && !call.viewScreen(b, a, expanded, stream);
      assert call.viewScreen(b, a, expanded, newStream) && !call.canShare(a, b, expanded, stream);
      assert call.disconnect(c);
      long reduced = call.revision();
      assert !call.canForward(a, b, reduced) && !call.accept(c, reduced);
      assert call.accept(a, reduced) && call.accept(b, reduced) && call.canForward(a, b, reduced);
      assert call.leave(b, reduced) && call.closed() && !call.canForward(a, b, call.revision());
      GroupConsent cap = new GroupConsent(a, b);
      assert cap.accept(a, cap.revision()) && cap.accept(b, cap.revision());
      Set<UUID> peers = new java.util.HashSet<>(Set.of(a, b));
      while (peers.size() < GroupConsent.MAX_PEERS) {
         UUID peer = UUID.randomUUID();
         assert cap.invite(a, peer, cap.revision());
         peers.add(peer);
         for (UUID member : peers) assert cap.accept(member, cap.revision());
      }
      assert !cap.invite(a, stranger, cap.revision());
      System.out.println("PASS group consent barrier, roster revisions, screen grants, revocation and participant limits");
   }
}
