package dev.phonemod.phone.media;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Shared limits for untrusted local and downloaded media. */
public final class MediaLimits {
   public static final int IMAGE_BYTES = 32 * 1024 * 1024;
   public static final int VOICE_BYTES = 45 * 16000;
   private static final int VIDEO_ENTRIES = 1300;
   private MediaLimits() {}

   public static byte[] read(InputStream in, int max) throws IOException {
      if (max < 0 || max == Integer.MAX_VALUE) throw new IOException("Invalid media limit");
      byte[] bytes = in.readNBytes(max + 1);
      if (bytes.length > max) throw new IOException("Media exceeds size limit");
      return bytes;
   }

   public static byte[] file(Path path, int max) throws IOException {
      if (Files.size(path) > max) throw new IOException("Media exceeds size limit");
      try (InputStream in = Files.newInputStream(path)) {
         return read(in, max);
      }
   }

   /** Access the central directory instead of inflating every preceding ZIP entry. */
   static byte[] videoEntry(Path path, boolean poster) throws IOException {
      if (Files.size(path) > 96L * 1024 * 1024) throw new IOException("Video too large");
      try (ZipFile zip = new ZipFile(path.toFile())) {
         if (zip.size() > VIDEO_ENTRIES) throw new IOException("Too many video entries");
         ZipEntry selected = null;
         if (poster) {
            var entries = zip.entries();
            while (entries.hasMoreElements()) {
               ZipEntry e = entries.nextElement();
               if (!e.isDirectory() && e.getName().matches("f[0-9]+\\.jpg")) {
                  selected = e;
                  break;
               }
            }
         } else selected = zip.getEntry("info.json");
         if (selected == null || selected.isDirectory()) throw new IOException("Missing video entry");
         int max = poster ? 4 * 1024 * 1024 : 65536;
         if (selected.getSize() > max) throw new IOException("Video entry too large");
         try (InputStream in = zip.getInputStream(selected)) { return read(in, max); }
      }
   }
}
