package dev.phonemod.phone.media;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public final class MediaLimitChecks {
   private static int passed;
   @FunctionalInterface interface Checked { void run() throws Exception; }

   private static void check(boolean ok) {
      if (!ok) throw new AssertionError("Media limit check failed");
      passed++;
   }

   private static void rejects(Checked test) throws Exception {
      try { test.run(); } catch (IOException expected) { passed++; return; }
      throw new AssertionError("Expected IOException");
   }

   private static void put(ZipOutputStream zip, String name, byte[] data) throws IOException {
      zip.putNextEntry(new ZipEntry(name));
      zip.write(data);
      zip.closeEntry();
   }

   public static void run() throws Exception {
      passed = 0;
      byte[] bytes = {1, 2, 3};
      check(Arrays.equals(bytes, MediaLimits.read(new ByteArrayInputStream(bytes), 3)));
      check(MediaLimits.read(new ByteArrayInputStream(new byte[0]), 0).length == 0);
      rejects(() -> MediaLimits.read(new ByteArrayInputStream(bytes), 2));
      rejects(() -> MediaLimits.read(new ByteArrayInputStream(bytes), -1));
      rejects(() -> MediaLimits.read(new ByteArrayInputStream(bytes), Integer.MAX_VALUE));
      Path file = Files.createTempFile("nox-media-check", ".bin");
      Path zipFile = Files.createTempFile("nox-media-check", ".pvid");
      try {
         Files.write(file, bytes);
         check(Arrays.equals(bytes, MediaLimits.file(file, 3)));
         rejects(() -> MediaLimits.file(file, 2));
         byte[] info = "{\"ms\":123}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
         try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(zipFile))) {
            put(zip, "foreign.bin", new byte[8 * 1024 * 1024]);
            put(zip, "info.json", info);
            put(zip, "f00000.jpg", bytes);
         }
         check(Arrays.equals(info, MediaLimits.videoEntry(zipFile, false)));
         check(Arrays.equals(bytes, MediaLimits.videoEntry(zipFile, true)));
         try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(zipFile))) {
            put(zip, "info.json", new byte[65537]);
            put(zip, "f00000.jpg", new byte[4 * 1024 * 1024 + 1]);
         }
         rejects(() -> MediaLimits.videoEntry(zipFile, false));
         rejects(() -> MediaLimits.videoEntry(zipFile, true));
         try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(zipFile))) {
            put(zip, "not-a-frame.jpg", bytes);
         }
         rejects(() -> MediaLimits.videoEntry(zipFile, true));
         rejects(() -> MediaLimits.videoEntry(zipFile, false));
         try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(zipFile))) {
            for (int i = 0; i < 1301; i++) put(zip, "item" + i, new byte[0]);
         }
         rejects(() -> MediaLimits.videoEntry(zipFile, false));
      } finally {
         Files.deleteIfExists(file);
         Files.deleteIfExists(zipFile);
      }
      System.out.println("PASS " + passed + " media safety checks");
   }

   public static void main(String[] args) throws Exception { run(); }
}
