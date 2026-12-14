package dev.phonemod.phone.media;

import java.util.List;

public final class MusicChecks {
   private MusicChecks() {
   }

   public static void run() {
      MusicPlayer.Song a = MusicPlayer.song("cat");
      MusicPlayer.Song b = MusicPlayer.song("13");
      assert a != null && b != null;
      List<MusicPlayer.Song> list = List.of(a, b);
      assert MusicPlayer.moved(list, 0, 1).equals(List.of(b, a));
      assert MusicPlayer.moved(list, 1, 0).equals(List.of(b, a));
      assert MusicPlayer.moved(list, 0, 0) == list;
      assert MusicPlayer.moved(list, -1, 1) == list;
      assert MusicPlayer.moved(list, 0, 2) == list;
      assert MusicPlayer.moved(List.of(), 0, 1).isEmpty();
      assert MusicPlayer.matches(a, "");
      assert MusicPlayer.matches(a, " CAT ");
      assert MusicPlayer.matches(a, "c418");
      assert !MusicPlayer.matches(b, "cat");
      assert MusicPlayer.song("missing") == null;
   }
}
