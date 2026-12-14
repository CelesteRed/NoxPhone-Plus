package dev.phonemod.phone.apps;

import dev.phonemod.phone.net.GramClient;
import java.util.ArrayList;
import java.util.List;

public final class GramSearchChecks {
   public static void run() {
      GramClient.Post moon = new GramClient.Post();
      moon.id = "moon";
      moon.name = "Ada";
      moon.cap = "Moon base";
      GramClient.Post redstone = new GramClient.Post();
      redstone.id = "redstone";
      redstone.name = "Builder";
      redstone.cap = "Redstone door";

      assert GramApp.searchLoadedPosts(List.of(moon, redstone), "MOON").equals(List.of(moon));
      assert GramApp.searchLoadedPosts(List.of(moon, redstone), "ada").equals(List.of(moon));
      assert GramApp.searchLoadedPosts(List.of(moon, redstone), "unknown").isEmpty();
      assert GramApp.searchLoadedPosts(List.of(moon, redstone), " ").size() == 2;
      assert GramApp.searchLoadedPosts(null, "moon").isEmpty();

      List<GramClient.Post> many = new ArrayList<>();
      for (int i = 0; i < 205; i++) many.add(moon);
      assert GramApp.searchLoadedPosts(many, "").size() == 200;
      System.out.println("PASS local Instacraft post search, case folding and result bounds");
   }
}
