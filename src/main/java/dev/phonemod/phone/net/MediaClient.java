package dev.phonemod.phone.net;

import com.google.gson.JsonObject;
import dev.phonemod.phone.media.Images;
import dev.phonemod.phone.media.Photos;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.minecraft.client.Minecraft;

public final class MediaClient {
   private static final int CHUNK = 32 * 1024;
   private static final java.util.regex.Pattern ID = java.util.regex.Pattern.compile("[a-zA-Z0-9_-]{1,128}");
   private static final int MAX_BYTES = 64 * 1024 * 1024;
   private static final Map<String, BiConsumer<String, String>> uploads = new HashMap<>();
   private static final Map<String, Download> downloads = new HashMap<>();
   private static final Map<String, Float> progress = new HashMap<>();
   private static final Map<String, String> failures = new LinkedHashMap<>();
   private static volatile String selected;
   private static String preload, refresh;
   static final long TIMEOUT = MediaDownloadBuffer.TIMEOUT;
   private static final long CACHE_BYTES = 192L * 1024 * 1024;
   private static final int CACHE_FILES = 12;
   private static final java.util.concurrent.ThreadPoolExecutor CACHE_WRITER = new java.util.concurrent.ThreadPoolExecutor(
      1, 1, 30L, java.util.concurrent.TimeUnit.SECONDS, new java.util.concurrent.ArrayBlockingQueue<>(8), r -> {
         Thread thread = new Thread(r, "phone-media-cache"); thread.setDaemon(true); return thread;
      });

   private MediaClient() {
   }

   public static Path cached(String id) {
      return Photos.mediaDir().resolve("media_" + id.replaceAll("[^0-9a-zA-Z-]", "") + ".pvid");
   }

   public static void upload(Path file, BiConsumer<String, String> done) {
      RelayClient relay = RelayClient.get();
      long session = relay.sessionId();
      if (!relay.activeSession(session)) { done.accept(null, "No connection"); return; }
      Images.WORKER.submit(() -> {
         byte[][] chunks;
         long uploadedSize;
         try (var input = new java.io.DataInputStream(Files.newInputStream(file))) {
            long size = Files.size(file);
            if (size > MAX_BYTES) {
               Minecraft.getInstance().execute(() -> done.accept(null, "Video exceeds 64 MiB"));
               return;
            }
            uploadedSize = size;
            chunks = new byte[Math.max(1, Math.ceilDiv((int)size, CHUNK))][];
            for (int i = 0; i < chunks.length; i++) {
               int length = Math.min(CHUNK, (int)size - i * CHUNK);
               chunks[i] = new byte[length];
               input.readFully(chunks[i]);
            }
            if (input.read() != -1) throw new java.io.IOException("Video changed");
         } catch (Exception var4) {
            Minecraft.getInstance().execute(() -> done.accept(null, "Couldn't read the video."));
            return;
         }

         Minecraft.getInstance().execute(() -> {
            if (!relay.activeSession(session)) { done.accept(null, "Connection changed"); return; }
            String uid = UUID.randomUUID().toString();
            uploads.put(uid, (id, err) -> {
               if (id != null) {
                  Path target = cached(id);
                  Images.WORKER.submit(() -> {
                     try {
                        Path tmp = Files.createTempFile(target.getParent(), "upload-", ".part");
                        try {
                           if (Files.size(file) != uploadedSize) return;
                           try (var in = java.nio.channels.FileChannel.open(file);
                                var out = java.nio.channels.FileChannel.open(tmp, java.nio.file.StandardOpenOption.WRITE)) {
                              if (in.transferTo(0, uploadedSize, out) != uploadedSize) return;
                           }
                           Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
                        } finally {
                           Files.deleteIfExists(tmp);
                        }
                     } catch (java.io.IOException ignored) {
                        // A cache miss can be fetched from the relay.
                     }
                  });
               }
               done.accept(id, err);
            });
            int total = chunks.length;

            for (int i = 0; i < total; i++) {
               JsonObject o = RelayClient.msg("up");
               o.addProperty("uid", uid);
               o.addProperty("idx", i);
               o.addProperty("total", total);
               if (!relay.send(o, chunks[i], () -> relay.activeSession(session))) {
                  uploads.remove(uid);
                  done.accept(null, "No connection");
                  return;
               }
            }
         });
      });
   }

   private static Path reelFile(String id) {
      return Photos.mediaDir().resolve("reels").resolve("media_" + id + ".pvid");
   }

   public static void select(String id) {
      if (java.util.Objects.equals(selected, id)) return;
      selected = id;
      clearTransientFailure(id);
      refresh = null;
      preload = null;
      downloads.entrySet().removeIf(entry -> {
         Download d = entry.getValue();
         if (!d.reel || d.complete() || entry.getKey().equals(id)) return false;
         d.cancelled = true;
         progress.remove(entry.getKey());
         return true;
      });
   }

   /** Returning to Reels must not restart a healthy transfer or clear a permanent failure. */
   public static void resumeReel(String id) {
      select(id);
      clearTransientFailure(id);
   }

   private static void clearTransientFailure(String id) {
      if (id == null) return;
      String reason = failures.get(id);
      if ("Offline".equals(reason) || "Timed out".equals(reason) || "Storage busy".equals(reason)) failures.remove(id);
   }

   public static void preload(String id) {
      if (preload != null || selected == null || selected.equals(id) || !downloads.isEmpty()
         || !RelayClient.get().connected()) return;
      preload = id;
      get(id);
   }

   public static Path get(String id) {
      if (id == null || downloads.containsKey(id) || failures.containsKey(id) || !ID.matcher(id).matches()) return null;
      boolean reel = id.equals(selected) || id.equals(preload);
      Path p = reelFile(id);
      if (!id.equals(refresh) && Files.isRegularFile(p, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
         if (id.equals(selected)) Images.WORKER.submit(() -> {
            try {
               Files.setLastModifiedTime(p, java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis()));
            } catch (java.io.IOException ignored) {
            }
         });
         return p;
      }
      Path existing = cached(id);
      if (!id.equals(refresh) && Files.isRegularFile(existing, java.nio.file.LinkOption.NOFOLLOW_LINKS)) return existing;
      if (downloads.size() < 3) {
         Download d = begin(id, reel);
         JsonObject o = RelayClient.msg("media_get");
         o.addProperty("id", id);
         RelayClient relay = RelayClient.get();
         long session = relay.sessionId();
         if (!relay.send(o, null, () -> !d.cancelled && relay.activeSession(session))) {
            downloads.remove(id);
            if (reel) fail(id, "Offline");
         }
      }
      return null;
   }

   static Download begin(String id, boolean reel) {
      Download d = new Download();
      d.reel = reel;
      downloads.put(id, d);
      return d;
   }

   private static void fail(String id, String reason) {
      failures.put(id, reason);
      if (failures.size() > 64) failures.remove(failures.keySet().iterator().next());
   }

   public static String problem(String id) {
      return id == null || !ID.matcher(id).matches() ? "Invalid reel" : failures.get(id);
   }

   public static void retry(String id, boolean corrupt) {
      if (corrupt) refresh = id;
      failures.remove(id);
   }

   public static void tick() {
      if (downloads.isEmpty()) return;
      long now = System.nanoTime();
      downloads.entrySet().removeIf(entry -> {
         Download d = entry.getValue();
         if (!d.expired(now)) return false;
         d.cancelled = true;
         progress.remove(entry.getKey());
         fail(entry.getKey(), "Timed out");
         System.err.println("[phone] Media download timed out: received=" + d.next + "/" + d.count + ", bytes=" + d.size());
         return true;
      });
   }

   public static void disconnect() {
      downloads.values().forEach(d -> d.cancelled = true);
      downloads.clear();
      progress.clear();
      failures.clear();
      selected = preload = refresh = null;
      var pending = new java.util.ArrayList<>(uploads.values());
      uploads.clear();
      for (var done : pending) done.accept(null, "Connection lost");
   }

   static final class Download extends MediaDownloadBuffer {
      private boolean reel;
      volatile boolean cancelled;
   }

   private static void store(String id, Download buf) {
      Path target = buf.reel ? reelFile(id) : cached(id);
      try { CACHE_WRITER.execute(() -> {
         boolean saved = false;
         try {
            if (buf.reel) Files.createDirectories(target.getParent());
            writeCache(target, buf);
            saved = true;
            if (buf.reel) trim(target.getParent(), selected);
         } catch (java.io.IOException failed) {
            // Leave any previous complete cache file intact.
         } finally {
            boolean ok = saved;
            Minecraft.getInstance().execute(() -> {
               if (downloads.remove(id, buf)) {
                  progress.remove(id);
                  if (!ok) fail(id, "Storage error");
                  else if (id.equals(refresh)) refresh = null;
               }
            });
         }
      }); } catch (java.util.concurrent.RejectedExecutionException busy) {
         if (downloads.remove(id, buf)) {
            progress.remove(id);
            fail(id, "Storage busy");
         }
      }
   }

   static synchronized void trim(Path dir, String keep) throws java.io.IOException {
      java.io.File[] files = dir.toFile().listFiles((folder, name) -> name.startsWith("media_") && name.endsWith(".pvid"));
      if (files == null) return;
      String current = "media_" + keep + ".pvid";
      Arrays.sort(files, java.util.Comparator.comparingLong((java.io.File f) ->
         f.getName().equals(current) ? Long.MAX_VALUE : f.lastModified()).reversed());
      long used = 0;
      int count = 0;
      for (java.io.File file : files) {
         if (!Files.isRegularFile(file.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)) continue;
         long size = file.length();
         if (count >= CACHE_FILES || used + size > CACHE_BYTES) Files.deleteIfExists(file.toPath());
         else {
            used += size;
            count++;
         }
      }
   }

   static void writeCache(Path target, Download buf) throws java.io.IOException {
      if (!buf.complete()) throw new java.io.IOException("Incomplete video");
      Path tmp = Files.createTempFile(target.getParent(), "video-", ".part");
      try {
         try (var out = Files.newOutputStream(tmp)) {
            buf.writeTo(out);
         }
         Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
      } finally {
         Files.deleteIfExists(tmp);
      }
   }

   public static float progress(String id) {
      return progress.getOrDefault(id, 0.0F);
   }

   public static boolean gone(String id) {
      return failures.containsKey(id);
   }

   public static void handle(JsonObject j, byte[] data, String type) {
      if (type.equals("up_ok")) {
         BiConsumer<String, String> cb = uploads.remove(j.get("uid").getAsString());
         if (cb != null) {
            String id = j.has("media") ? j.get("media").getAsString() : null;
            if (id != null && !ID.matcher(id).matches()) cb.accept(null, "Invalid media ID");
            else cb.accept(id, j.has("error") ? j.get("error").getAsString() : null);
         }
      } else {
         String id = j.get("id").getAsString();
         Download buf = downloads.get(id);
         if (buf == null || buf.complete()) return;
         int idx = -1, total = -1;
         boolean missing = j.has("missing") && j.get("missing").isJsonPrimitive() && j.get("missing").getAsBoolean();
         MediaDownloadBuffer.Result result = MediaDownloadBuffer.Result.REJECT;
         if (!missing) {
            try {
               idx = Integer.parseInt(j.get("idx").getAsString());
               total = Integer.parseInt(j.get("total").getAsString());
               result = buf.receive(idx, total, data);
            } catch (RuntimeException malformed) {
               // A malformed media header should not disconnect unrelated phone features.
            }
         }
         if (result == MediaDownloadBuffer.Result.IGNORE) return;
         if (missing || result == MediaDownloadBuffer.Result.REJECT) {
            downloads.remove(id);
            progress.remove(id);
            if (!missing) System.err.println("[phone] Invalid media transfer: index=" + idx + ", total=" + total
               + ", bytes=" + (data == null ? -1 : data.length) + ", expected=" + buf.next);
            fail(id, missing ? "Unavailable" : "Invalid video");
            return;
         }
         progress.put(id, (float)buf.next / buf.count);
         if (buf.complete()) store(id, buf);
      }
   }
}
