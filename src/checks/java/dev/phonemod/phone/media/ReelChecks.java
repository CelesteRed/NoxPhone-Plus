package dev.phonemod.phone.media;

import dev.phonemod.phone.apps.GramApp;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.util.Random;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

public final class ReelChecks {
   private static final class Source extends ByteArrayInputStream {
      int reads;
      Source(byte[] fixture) { super(fixture); }

      @Override
      public int read(byte[] b, int off, int len) {
         reads++;
         return super.read(b, off, len);
      }
   }

   public static void run() throws Exception {
      long[] times = new long[1200];
      for (int i = 0; i < times.length; i++) times[i] = i / 2 * 40L;
      int previous = 0;
      for (int p = 0; p <= 24000; p += 5) {
         while (previous + 1 < times.length && times[previous + 1] <= p) previous++;
         assert Video.Player.frameAt(times, p) == previous;
      }
      System.out.println("PASS 4801 frame selections including equal timestamps");
      assert MusicPlayer.fmt(-1).equals("0:00");
      assert MusicPlayer.fmt(69999).equals("1:09");
      assert MusicPlayer.fmt(119000).equals("1:59");
      assert GramApp.reelIndex(0, 0, 1) == 0;
      assert GramApp.reelIndex(4, 0, -1) == 0;
      assert GramApp.reelIndex(4, 3, 1) == 3;
      assert GramApp.reelIndex(4, 1, 1) == 2;
      ByteArrayOutputStream bytes = new ByteArrayOutputStream();
      try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
         zip.setLevel(0);
         byte[] frame = new byte[32768];
         new Random(6).nextBytes(frame);
         for (int i = 0; i < 128; i++) {
            zip.putNextEntry(new ZipEntry("f" + i + ".jpg"));
            zip.write(frame);
         }
      }
      byte[] fixture = bytes.toByteArray();
      Source old = new Source(fixture);
      Source buffered = new Source(fixture);
      for (Source source : new Source[]{old, buffered}) {
         try (var zip = source == old ? new ZipInputStream(source) : Video.Player.stream(source)) {
            long size = 0;
            while (zip.getNextEntry() != null) size += zip.transferTo(OutputStream.nullOutputStream());
            assert size == 4194304;
         }
      }
      assert buffered.reads < old.reads / 10;
      System.out.println("PASS reel bounds and synthetic 4 MiB archive, source reads " + old.reads + " -> " + buffered.reads);
   }
}
