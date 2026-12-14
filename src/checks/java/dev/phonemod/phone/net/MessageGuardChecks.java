package dev.phonemod.phone.net;

import java.util.Collections;
import java.util.List;

public final class MessageGuardChecks {
   public static void run() {
      String me = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa";
      String alice = "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb";
      String bob = "cccccccc-cccc-cccc-cccc-cccccccccccc";
      String extra = "dddddddd-dddd-dddd-dddd-dddddddddddd";
      var existing = List.of(alice, bob);
      if (!MessageGuard.uuid(alice) || MessageGuard.uuid("1-1-1-1-1") || MessageGuard.uuid(null)) throw new AssertionError("UUID validation");
      if (!MessageGuard.groupId("foo-123") || MessageGuard.groupId("../other")) throw new AssertionError("Group ID validation");
      if (MessageGuard.recipients(existing, List.of(me, alice, bob, extra), me, alice) != null) throw new AssertionError("Changed membership accepted");
      if (MessageGuard.recipients(existing, List.of(me, extra), me, extra) != null) throw new AssertionError("Unknown group sender");
      if (!existing.equals(MessageGuard.recipients(existing, List.of(bob, me, alice), me, alice))) throw new AssertionError("Valid reordered group");
      if (!existing.equals(MessageGuard.recipients(null, List.of(me, alice, bob, alice), me, alice))) throw new AssertionError("New group normalization");
      if (MessageGuard.recipients(null, Collections.nCopies(33, alice), me, alice) != null) throw new AssertionError("Oversized group");
      if (MessageGuard.recipients(null, List.of(me, "bad"), me, alice) != null) throw new AssertionError("Invalid member");
      if (MessageGuard.recipients(null, List.of(me), me, me) != null) throw new AssertionError("Self spoof");
      if (MessageGuard.recipients(null, List.of(alice, bob), me, alice) != null) throw new AssertionError("Recipient omitted");
      if (MessageGuard.recipients(null, List.of(me, bob), me, alice) != null) throw new AssertionError("Sender omitted");
      if (!existing.equals(MessageGuard.recipients(null, List.of(me.toUpperCase(), alice.toUpperCase(), bob), me, alice))) throw new AssertionError("Canonical UUIDs");
      System.out.println("PASS 12 message guard checks");
   }
   public static void main(String[] args) { run(); }
}
