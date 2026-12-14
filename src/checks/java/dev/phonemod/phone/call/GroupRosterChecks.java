package dev.phonemod.phone.call;
import java.util.*;
public final class GroupRosterChecks {
   public static void main(String[] args) { run(); }
   public static void run() {
      String me=UUID.randomUUID().toString(), a=UUID.randomUUID().toString(), b=UUID.randomUUID().toString();
      Map<String,String> names=Map.of(me,"Local",a,"Alice",b,"Bob");
      var valid=new GroupCallRoster(names,me,me,Set.of(a,b),Set.of(a,b));
      assert valid.peers().equals(Set.of(a,b)) && valid.names().contains("Alice");
      assert GroupCallRoster.safeName("§kFake").equals("Player");
      try { new GroupCallRoster(names,me,me,Set.of(a),Set.of(a,b)); throw new AssertionError("Changed audience accepted"); } catch(IllegalArgumentException expected) {}
      try { new GroupCallRoster(names,me,a,null,Set.of(a)); throw new AssertionError("Unknown contact accepted"); } catch(IllegalArgumentException expected) {}
      try { new GroupCallRoster(names,me,"unknown",null,Set.of(a,b)); throw new AssertionError("Missing inviter accepted"); } catch(IllegalArgumentException expected) {}
      System.out.println("PASS exact group roster and contact validation, display name limits and rejected audience change");
   }
}
