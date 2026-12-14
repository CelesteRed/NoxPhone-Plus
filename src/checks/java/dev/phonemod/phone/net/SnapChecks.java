package dev.phonemod.phone.net;

import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class SnapChecks {
   public static void main(String[] args) { run(); }
   public static void run() {
      String me = UUID.randomUUID().toString(), other = UUID.randomUUID().toString(), stranger = UUID.randomUUID().toString();
      assert SnapRules.id("123-abc") && !SnapRules.id("../secret") && !SnapRules.id("x".repeat(129));
      assert SnapRules.caption("x".repeat(81)).length() == 80;
      assert SnapRules.caption("hello\nworld").equals("hello world");
      assert SnapRules.seconds(-1) == 1 && SnapRules.seconds(100) == 60;
      assert SnapRules.recipients(List.of(other, other, me, stranger), Set.of(other), me).equals(List.of(other));
      assert SnapRules.recipients(List.of(stranger), Set.of(other), me).isEmpty();
      assert SnapRules.storyActive(1000, 1000 + 86_399_000) && !SnapRules.storyActive(1000, 1000 + 86_400_000);
      assert !SnapRules.storyActive(Long.MAX_VALUE, 1000);
      assert SnapRules.ack("one", 8, "one", 8) && !SnapRules.ack("one", 8, "one", 9) && !SnapRules.ack("one", 8, "two", 8);
      System.out.println("PASS SnapCraft identifiers, captions, recipient authorization, expiry and session-bound acknowledgement");
   }
}
