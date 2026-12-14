package dev.phonemod.phone.data;

import java.util.ArrayList;
import java.util.List;

public final class PhoneDataChecks {
   public static void run() {
      PhoneData.Thread draft = new PhoneData.Thread();
      draft.uuid = "draft-fixture";
      draft.draft = "unfinished message";
      PhoneData.Thread restored = Json.GSON.fromJson(Json.GSON.toJson(draft), PhoneData.Thread.class);
      assert restored.draft.equals(draft.draft);

      PhoneData.Thread legacy = Json.GSON.fromJson("{\"uuid\":\"legacy\"}", PhoneData.Thread.class);
      assert legacy.draft == null || legacy.draft.isEmpty();
      assert !legacy.pinned;

      PhoneData.Thread pinned = thread("pinned", 10L, true);
      PhoneData.Thread pinnedRecent = thread("pinned-recent", 30L, true);
      PhoneData.Thread recent = thread("recent", 100L, false);
      List<PhoneData.Thread> threads = new ArrayList<>(List.of(recent, pinned, pinnedRecent));
      PhoneData.sortThreads(threads);
      assert threads.equals(List.of(pinnedRecent, pinned, recent));

      PhoneData.Thread restoredPin = Json.GSON.fromJson(Json.GSON.toJson(pinned), PhoneData.Thread.class);
      assert restoredPin.pinned;
      System.out.println("PASS message drafts, pinned ordering and legacy account compatibility");
   }

   private static PhoneData.Thread thread(String id, long timestamp, boolean pinned) {
      PhoneData.Thread thread = new PhoneData.Thread();
      thread.uuid = id;
      thread.pinned = pinned;
      PhoneData.Message message = new PhoneData.Message();
      message.ts = timestamp;
      thread.messages.add(message);
      return thread;
   }
}
