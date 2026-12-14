package dev.phonemod.lab;

import java.util.List;
import java.util.UUID;

public final class FixedGroupChecks {
   public static void main(String[] args) { run(); }
   public static void run() {
      var a = new GroupRoute.Session(UUID.randomUUID(), 1, true);
      var b = new GroupRoute.Session(UUID.randomUUID(), 2, true);
      var c = new GroupRoute.Session(UUID.randomUUID(), 3, true);
      var route = new GroupRoute(List.of(a,b,c), (x,y) -> true);
      long rev = route.revision();
      assert !route.ready();
      assert route.accept(a, rev) && route.accept(b, rev);
      assert route.voice(a, rev, 0, new byte[]{1}).isEmpty();
      assert !route.accept(new GroupRoute.Session(c.peer(), 4, true), rev);
      assert route.accept(c, rev) && route.ready();
      var frames = route.voice(a, rev, 0, new byte[]{1});
      assert frames.size() == 2 && frames.stream().allMatch(route::valid);
      long screen = route.offerScreen(a, rev);
      assert screen > 0 && route.screen(a,rev,screen,0,new byte[]{2}).isEmpty();
      assert route.viewScreen(b,a.peer(),rev,screen);
      var picture = route.screen(a,rev,screen,0,new byte[]{2});
      assert picture.size() == 1 && picture.getFirst().recipient().equals(b);
      assert route.stopViewing(b,a.peer(),rev,screen) && !route.valid(picture.getFirst());
      assert route.disconnect(c) && !route.ready() && frames.stream().noneMatch(route::valid);
      try { new GroupRoute(List.of(a,b,c),(x,y)-> !x.equals(c.peer())); throw new AssertionError("non-contact accepted"); }
      catch (IllegalArgumentException expected) {}
      System.out.println("PASS fixed group roster, unanimous consent, session identity, screen grant, contact authorization and revocation");
   }
}
