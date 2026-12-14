package dev.phonemod.phone.media;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** The .pvid format already has an index (the ZIP central directory). Read frames on demand. */
final class VideoArchive implements AutoCloseable {
   private static final int MAX_FRAME = 4 * 1024 * 1024, MAX_INFO = 65536;
   private static final long MAX_ARCHIVE = 96L * 1024 * 1024;
   private final ZipFile zip;
   private final List<ZipEntry> frames = new ArrayList<>();
   private ZipEntry info, audio;

   private VideoArchive(ZipFile zip) throws IOException {
      this.zip = zip;
      if (zip.size() > 1300) throw new IOException("Too many video entries");
      var names = new HashSet<String>();
      long expanded = 0;
      var entries = zip.entries();
      while (entries.hasMoreElements()) {
         ZipEntry entry = entries.nextElement();
         String name = entry.getName();
         if (!names.add(name)) throw new IOException("Duplicate video entry");
         long size = entry.getSize();
         int limit = switch (name) {
            case "info.json" -> MAX_INFO;
            case "audio.ulaw" -> MediaLimits.VOICE_BYTES;
            default -> MAX_FRAME;
         };
         if (size < 0 || size > limit || (expanded += size) > MAX_ARCHIVE)
            throw new IOException("Video exceeds size limit");
         if (entry.isDirectory()) continue;
         if (name.equals("info.json")) info = entry;
         else if (name.equals("audio.ulaw")) audio = entry;
         else if (name.matches("f[0-9]+\\.jpg")) {
            if (size == 0) throw new IOException("Empty video frame");
            frames.add(entry);
         }
      }
      if (info == null || frames.isEmpty()) throw new IOException("Missing video metadata or frames");
   }
   static VideoArchive open(Path path) throws IOException {
      if (Files.size(path) > MAX_ARCHIVE) throw new IOException("Video too large");
      ZipFile zip = new ZipFile(path.toFile());
      try { return new VideoArchive(zip); }
      catch (IOException | RuntimeException failure) { zip.close(); throw failure; }
   }
   int frameCount() { return frames.size(); }
   byte[] info() throws IOException { return read(info, MAX_INFO); }
   byte[] audio() throws IOException { return audio == null ? null : read(audio, MediaLimits.VOICE_BYTES); }
   byte[] frame(int index) throws IOException { return read(frames.get(index), MAX_FRAME); }
   private byte[] read(ZipEntry entry, int limit) throws IOException {
      try (var in = zip.getInputStream(entry)) { return MediaLimits.read(in, limit); }
   }
   @Override public void close() throws IOException { zip.close(); }
}
