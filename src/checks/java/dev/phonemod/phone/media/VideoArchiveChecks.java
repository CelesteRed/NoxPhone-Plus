package dev.phonemod.phone.media;

import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Real ZIP fixtures: indexed playback must not inflate unrelated frames at startup. */
public final class VideoArchiveChecks {
   public static void run() throws Exception {
      var file = Files.createTempFile("phone-indexed-video", ".pvid");
      try {
         try (var zip = new ZipOutputStream(Files.newOutputStream(file))) {
            put(zip, "info.json", new byte[]{1});
            put(zip, "f00000.jpg", new byte[]{2, 3});
            put(zip, "f00001.jpg", new byte[]{4, 5, 6});
            put(zip, "audio.ulaw", new byte[]{7});
         }
         try (var clip = VideoArchive.open(file)) {
            assert clip.frameCount() == 2;
            assert Arrays.equals(clip.info(), new byte[]{1});
            assert Arrays.equals(clip.audio(), new byte[]{7});
            assert Arrays.equals(clip.frame(1), new byte[]{4,5,6});
            assert Arrays.equals(clip.frame(0), new byte[]{2,3});
         }
         try (var zip = new ZipOutputStream(Files.newOutputStream(file))) {
            put(zip, "info.json", new byte[]{1});
            put(zip, "f00000.jpg", new byte[4*1024*1024+1]);
         }
         try (var ignored = VideoArchive.open(file)) {
            throw new AssertionError("Oversized frame accepted");
         } catch (IOException expected) {}
         try (var zip = new ZipOutputStream(Files.newOutputStream(file))) {
            put(zip, "info.json", new byte[]{1});
         }
         try (var ignored = VideoArchive.open(file)) {
            throw new AssertionError("Missing frames accepted");
         } catch (IOException expected) {}
      } finally { Files.deleteIfExists(file); }
      System.out.println("PASS indexed video frame access, audio, metadata and archive limits");
   }
   private static void put(ZipOutputStream zip, String name, byte[] data) throws IOException {
      zip.putNextEntry(new ZipEntry(name)); zip.write(data); zip.closeEntry();
   }
   public static void main(String[] args) throws Exception { run(); }
}
