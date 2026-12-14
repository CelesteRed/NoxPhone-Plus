package dev.phonemod.phone.media;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.phonemod.phone.ui.G;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import net.minecraft.client.Minecraft;

public final class Video {
   public static final int FPS = 24;
   public static final int MAX_MS = 45000;
   public static final int SIZE = 960;
   private static final Gson GSON = new Gson();
   private static final ExecutorService ENCODER = Executors.newSingleThreadExecutor(r -> {
      Thread t = new Thread(r, "phone-video");
      t.setDaemon(true);
      return t;
   });
   // Playback must not wait behind thumbnail decoding, uploads or recording.
   private static final java.util.concurrent.ThreadPoolExecutor PLAYBACK_OPEN = playbackWorker("phone-video-open");
   private static final java.util.concurrent.ThreadPoolExecutor PLAYBACK_FRAME = playbackWorker("phone-video-frame");
   private static java.util.concurrent.ThreadPoolExecutor playbackWorker(String name) {
      return new java.util.concurrent.ThreadPoolExecutor(1, 1, 30L, java.util.concurrent.TimeUnit.SECONDS,
         new java.util.concurrent.ArrayBlockingQueue<>(8), r -> {
            Thread thread = new Thread(r, name); thread.setDaemon(true); return thread;
         });
   }
   private static void cancel(java.util.concurrent.Future<?> task, java.util.concurrent.ThreadPoolExecutor worker) {
      if (task != null) {
         task.cancel(true);
         if (task instanceof Runnable queued) worker.remove(queued);
      }
   }
   private static final java.util.concurrent.Semaphore encoding = new java.util.concurrent.Semaphore(2);
   private static volatile Clip recording;

   private static final class Clip {
      final long startedAt = System.nanoTime();
      final List<byte[]> frames = new ArrayList<>();
      final List<Long> times = new ArrayList<>();
      final int preset = Math.clamp(dev.phonemod.phone.data.Settings.get().videoPreset, 0, 2);
      final boolean audio = dev.phonemod.phone.data.Settings.get().videoAudio;
      long lastFrame = -100;
      int width, height;
   }

   private static final Map<String, Long> DURATIONS = new ConcurrentHashMap<>();

   private Video() {
   }

   public static boolean isVideo(Path p) {
      return p.getFileName().toString().toLowerCase().endsWith(".pvid");
   }

   public static boolean recording() {
      return recording != null;
   }

   public static long recordedMs() {
      Clip clip = recording;
      return clip == null ? 0 : (System.nanoTime() - clip.startedAt) / 1_000_000L;
   }

   public static synchronized void start() {
      if (recording != null) return;
      recording = new Clip();
      if (recording.audio) VoiceNotes.start(true);
   }

   public static synchronized void frame(java.util.function.Supplier<Images.Pixels> source) {
      Clip clip = recording;
      if (clip == null) return;
      long t = recordedMs();
      if (t > MAX_MS || t - clip.lastFrame < (clip.preset == 0 ? 66 : clip.preset == 1 ? 50 : 37) || !encoding.tryAcquire()) return;
      clip.lastFrame = t;
      ENCODER.execute(() -> {
         try {
            Images.Pixels px = source.get();
            BufferedImage img = Images.fit(Images.fromPixels(px.argb(), px.w(), px.h()), clip.preset == 0 ? 540 : clip.preset == 1 ? 720 : SIZE);
            clip.frames.add(Images.jpeg(img, 0.75F + clip.preset * 0.05F));
            clip.times.add(t);
            clip.width = img.getWidth();
            clip.height = img.getHeight();
         } catch (Exception ignored) {
            // Skip a bad frame without losing the clip.
         } finally {
            encoding.release();
         }
      });
   }

   public static synchronized void stop(Consumer<Path> done) {
      Clip clip = recording;
      if (clip != null) {
         long dur = Math.clamp(recordedMs(), 1L, (long)MAX_MS);
         recording = null;
         byte[] audio = clip.audio ? VoiceNotes.stop(true) : null;
         ENCODER.submit(() -> {
            Path out = null;

            try {
               List<byte[]> fs = clip.frames;
               List<Long> ts = clip.times;
               if (fs.isEmpty()) {
                  throw new IllegalStateException("no frames");
               }

               String base = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss"));
               out = Photos.dir().resolve(base + ".pvid");
               for (int suffix = 2; Files.exists(out); suffix++) out = Photos.dir().resolve(base + "-" + suffix + ".pvid");
               JsonObject info = new JsonObject();
               info.addProperty("w", clip.width);
               info.addProperty("h", clip.height);
               info.addProperty("ms", dur);
               info.addProperty("audio", audio != null);
               info.add("t", GSON.toJsonTree(ts));

               try (ZipOutputStream z = new ZipOutputStream(Files.newOutputStream(out, java.nio.file.StandardOpenOption.CREATE_NEW))) {
                  z.setLevel(0);
                  put(z, "info.json", GSON.toJson((JsonElement)info).getBytes());

                  for (int i = 0; i < fs.size(); i++) {
                     put(z, String.format("f%05d.jpg", i), fs.get(i));
                  }

                  if (audio != null) {
                     put(z, "audio.ulaw", audio);
                  }
               }

               Photos.refresh();
            } catch (Exception var15) {
               System.err.println("[phone] video not saved: " + var15);
               out = null;
            }

            Path res = out;
            Minecraft.getInstance().execute(() -> done.accept(res));
         });
      }
   }

   private static void put(ZipOutputStream z, String name, byte[] b) throws IOException {
      z.putNextEntry(new ZipEntry(name));
      z.write(b);
      z.closeEntry();
   }

   public static byte[] poster(Path p) throws IOException {
      return MediaLimits.videoEntry(p, true);
   }

   public static long readDuration(Path p) {
      try {
         long ms = GSON.fromJson(new String(MediaLimits.videoEntry(p, false), java.nio.charset.StandardCharsets.UTF_8), JsonObject.class).get("ms").getAsLong();
         return ms > 0 && ms <= MAX_MS + 5000L ? ms : 0L;
      } catch (Exception failed) {
         return 0L;
      }
   }

   public static long durationMs(Path p) {
      Long c = DURATIONS.get(p.toString());
      if (c != null) {
         return c;
      } else {
         DURATIONS.put(p.toString(), 0L);
         Images.WORKER.submit(() -> DURATIONS.put(p.toString(), readDuration(p)));
         return 0L;
      }
   }

   private static byte[] entry(InputStream in, int max) throws IOException {
      return MediaLimits.read(in, max);
   }

   private static void copy(InputStream in, OutputStream out) throws IOException {
      in.transferTo(out);
   }

   private static byte[] read(InputStream in) throws IOException {
      ByteArrayOutputStream b = new ByteArrayOutputStream();
      in.transferTo(b);
      return b.toByteArray();
   }

   public static final class Player {
      public final Path path;
      private final String id;
      private final boolean sound;
      private final boolean autoplay;
      private VideoArchive archive;
      private java.util.concurrent.Future<?> opening, decoding;
      private volatile long[] ts;
      private volatile long ms;
      private byte[] soundData;
      private long audioGeneration;
      private volatile boolean closed;
      private boolean hasAudio;
      private boolean muted;
      private boolean playing;
      private long playStart;
      private long pos;
      public volatile boolean ready;
      public volatile boolean failed;
      private final DynImage a;
      private final DynImage b;
      private int aIdx = -1;
      private int bIdx = -1;
      private volatile boolean decB;
      private float blend;
      public boolean loop;
      private boolean swapped;

      public Player(Path path) {
         this(path, true);
      }

      public Player(Path path, boolean sound) {
         this(path, sound, true);
      }

      public Player(Path path, boolean sound, boolean autoplay) {
         this.autoplay = autoplay;
         this.path = path;
         this.sound = sound;
         this.muted = !sound;
         this.id = "vid:" + path.getFileName();
         String h = Integer.toHexString(System.identityHashCode(this));
         this.a = new DynImage("video_a_" + h, true);
         this.b = new DynImage("video_b_" + h, true);
         try { opening = PLAYBACK_OPEN.submit(this::load); }
         catch (java.util.concurrent.RejectedExecutionException busy) { failed = true; }
      }

      static ZipInputStream stream(InputStream input) {
         return new ZipInputStream(new java.io.BufferedInputStream(input, 65536));
      }

      private void load() {
         if (closed) return;
         VideoArchive opened = null;
         try {
            opened = VideoArchive.open(this.path);
            JsonObject info = GSON.fromJson(new String(opened.info(), java.nio.charset.StandardCharsets.UTF_8), JsonObject.class);
            long[] t = new long[opened.frameCount()];
            JsonArray arr = info.getAsJsonArray("t");
            for (int i = 0; i < t.length; i++) {
               t[i] = arr != null && i < arr.size() ? arr.get(i).getAsLong() : i * 1000L / 15L;
            }
            long duration = info.get("ms").getAsLong();
            if (duration <= 0 || duration > MAX_MS + 5000) throw new IOException("Bad duration");
            for (int i = 0; i < t.length; i++) {
               if (t[i] < 0 || t[i] > duration + 1000 || i > 0 && t[i] < t[i - 1]) throw new IOException("Bad frame time");
            }
            if (closed) return;
            int first = frameAt(t, 0);
            Images.Pixels preview = Images.pixels(Images.fit(Images.decode(opened.frame(first), SIZE), SIZE));
            byte[] track = opened.audio();
            VideoArchive clip = opened;
            Minecraft.getInstance().execute(() -> {
               if (closed) { closeArchive(clip); return; }
               try {
                  this.a.set(preview.argb(), preview.w(), preview.h());
                  this.aIdx = first;
                  this.soundData = track;
                  this.hasAudio = track != null;
                  this.ms = duration;
                  this.ts = t;
                  this.archive = clip;
                  this.ready = true;
                  this.update();
                  if (autoplay) this.play();
                  dev.phonemod.phone.Phone.get().dirty();
               } catch (RuntimeException | LinkageError failure) {
                  closeArchive(clip);
                  this.archive = null;
                  this.failed = true;
               }
            });
            opened = null; // Ownership transferred to the client-thread callback.
         } catch (Exception failure) {
            if (!closed) {
               this.failed = true;
               System.err.println("[phone] Cannot open video: " + failure.getClass().getSimpleName());
            }
         } finally { closeArchive(opened); }
      }

      private static void closeArchive(VideoArchive archive) {
         if (archive != null) try { archive.close(); } catch (IOException ignored) {}
      }

      public long durationMs() {
         return this.ms;
      }

      public boolean playing() {
         return this.playing;
      }

      public boolean muted() {
         return this.muted;
      }

      public boolean hasSound() {
         return this.hasAudio;
      }

      public void setMuted(boolean m) {
         if (this.muted != m) {
            this.muted = m;
            if (this.hasAudio && this.playing) {
               if (m) {
                  VoiceNotes.stopPlaying(audioGeneration);
               } else {
                  audioGeneration = VoiceNotes.playAudio(this.id, this.soundData, this.position());
               }
            }
         }
      }

      public long position() {
         long p = this.playing ? System.nanoTime() / 1_000_000L - this.playStart : this.pos;
         return Math.max(0L, Math.min(this.ms, p));
      }

      public void play() {
         if (!closed && !failed && this.ready && !this.playing) {
            if (this.pos >= this.ms - 50L) {
               this.pos = 0L;
            }

            this.playing = true;
            this.playStart = System.nanoTime() / 1_000_000L - this.pos;
            if (this.hasAudio && !this.muted) {
               audioGeneration = VoiceNotes.playAudio(this.id, this.soundData, this.pos);
            }
         }
      }

      public void pause() {
         if (this.playing) {
            this.pos = this.position();
            this.playing = false;
            if (this.hasAudio && !this.muted) {
               VoiceNotes.stopPlaying(audioGeneration);
            }
         }
      }

      public void toggle() {
         if (this.playing) {
            this.pause();
         } else {
            this.play();
         }
      }

      public void seek(float f) {
         boolean was = this.playing;
         this.pause();
         this.pos = (long)(Math.max(0.0F, Math.min(1.0F, f)) * (float)this.ms);
         this.update();
         if (was) {
            this.play();
         }
      }

      public void close() {
         closed = true;
         this.pause();
         ready = false;
         cancel(opening, PLAYBACK_OPEN);
         cancel(decoding, PLAYBACK_FRAME);
         closeArchive(archive);
         archive = null;
         ts = null;
         soundData = null;
         this.a.release();
         this.b.release();
      }

      public void update() {
         if (failed) {
            this.pause();
            return;
         }
         if (this.ready) {
            long p = this.position();
            if (this.playing && p >= this.ms) {
               if (this.loop) {
                  this.pause();
                  this.pos = 0L;
                  this.play();
                  p = 0L;
               } else {
                  this.pause();
                  this.pos = this.ms;
                  p = this.ms;
               }
            }

            long[] t = this.ts;
            int i = frameAt(t, p);
            int j = Math.min(t.length - 1, i + 1);
            // aIdx/bIdx describe uploaded frames, not jobs still in flight. Hold the last
            // complete frame and skip obsolete frames rather than queueing a catch-up burst.
            if (!this.decB && VideoFramePlan.promote(this.aIdx, this.bIdx, i)) this.swap();
            if (!this.decB) {
               int next = VideoFramePlan.next(this.aIdx, this.bIdx, i, j);
               if (next >= 0) this.decode(next);
            }
            this.blend = this.aIdx == i && this.bIdx == j && j != i && !this.decB
               ? Math.clamp((float)(p - t[i]) / Math.max(1L, t[j] - t[i]), 0.0F, 1.0F) : 0.0F;
         }
      }

      static int frameAt(long[] times, long position) {
         int lo = 0, hi = times.length;
         while (lo + 1 < hi) {
            int mid = (lo + hi) >>> 1;
            if (times[mid] <= position) lo = mid;
            else hi = mid;
         }
         return lo;
      }

      private void swap() {
         int ti = this.aIdx;
         this.aIdx = this.bIdx;
         this.bIdx = ti;
         this.swapped = !this.swapped;
      }

      private DynImage slotA() {
         return this.swapped ? this.b : this.a;
      }

      private DynImage slotB() {
         return this.swapped ? this.a : this.b;
      }

      private void decode(int idx) {
         this.decB = true;
         DynImage target = this.slotB();
         VideoArchive clip = this.archive;
         try {
            this.decoding = PLAYBACK_FRAME.submit(() -> {
               try {
                  if (closed) return;
                  Images.Pixels px = Images.pixels(Images.fit(Images.decode(clip.frame(idx), SIZE), SIZE));
                  Minecraft.getInstance().execute(() -> {
                     if (closed) return;
                     try {
                        target.set(px.argb(), px.w(), px.h());
                        this.bIdx = idx;
                        dev.phonemod.phone.Phone.get().dirty();
                     } catch (RuntimeException | LinkageError failure) {
                        this.failed = true;
                     } finally { this.decB = false; }
                  });
               } catch (Exception failure) {
                  if (!closed) Minecraft.getInstance().execute(() -> {
                     if (!closed) this.failed = true;
                     this.decB = false;
                  });
               }
            });
         } catch (java.util.concurrent.RejectedExecutionException busy) {
            this.decB = false; // Retry the current frame on the next update.
         }
      }

      public DynImage image() {
         DynImage d = this.slotA();
         return d.ready() ? d : null;
      }

      public void draw(G g, float x, float y, float w, float h, boolean cover) {
         DynImage cur = this.slotA();
         DynImage nxt = this.slotB();
         if (cur.ready()) {
            float[] r = box(cur, x, y, w, h, cover);
            if (cover) {
               g.clip(Math.round(x), Math.round(y), Math.round(w), Math.round(h));
            }

            g.image(cur.id, r[0], r[1], r[2], r[3], cur.width(), cur.height());
            if (this.blend > 0.02F && nxt.ready() && !this.decB && this.bIdx != this.aIdx) {
               int al = Math.round(this.blend * 255.0F);
               g.image(nxt.id, r[0], r[1], r[2], r[3], nxt.width(), nxt.height(), al << 24 | 16777215);
            }

            if (cover) {
               g.unclip();
            }
         }
      }

      private static float[] box(DynImage img, float x, float y, float w, float h, boolean cover) {
         float s = cover ? Math.max(w / img.width(), h / img.height()) : Math.min(w / img.width(), h / img.height());
         float iw = img.width() * s;
         float ih = img.height() * s;
         return new float[]{x + (w - iw) / 2.0F, y + (h - ih) / 2.0F, iw, ih};
      }
   }
}
