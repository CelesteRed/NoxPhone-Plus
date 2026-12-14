package dev.phonemod.phone.apps;

import dev.phonemod.phone.net.GramClient;
import dev.phonemod.phone.data.Json;

public final class GramBookmarkChecks {
   public static void run() {
      GramClient.Post post = new GramClient.Post();
      post.id = "post-fixture";
      post.by = "fixture-author";
      post.name = "Fixture";
      post.cap = "Local bookmark";
      post.video = "video-fixture";
      post.ts = 1234L;
      post.vms = 5678L;
      post.likes = 9;
      post.comments = 3;
      post.liked = true;

      GramApp.Bookmark saved = new GramApp.Bookmark(post);
      GramApp.Bookmark restored = Json.GSON.fromJson(Json.GSON.toJson(saved), GramApp.Bookmark.class);
      GramClient.Post copy = restored.toPost();
      assert copy.id.equals(post.id);
      assert copy.by.equals(post.by) && copy.name.equals(post.name) && copy.cap.equals(post.cap);
      assert copy.video.equals(post.video) && copy.ts == post.ts && copy.vms == post.vms;
      assert copy.likes == post.likes && copy.comments == post.comments && copy.liked;

      post.cap = "x".repeat(600);
      assert new GramApp.Bookmark(post).cap.length() == 512;
      System.out.println("PASS Instacraft bookmark snapshot serialization and bounds");
   }
}
