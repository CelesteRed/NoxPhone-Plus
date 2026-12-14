package dev.phonemod.phone.media;

import dev.phonemod.phone.data.Json;
import dev.phonemod.phone.data.Settings;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Stream;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;
import javazoom.jl.decoder.Bitstream;
import javazoom.jl.decoder.Header;
import net.sourceforge.jaad.aac.Decoder;
import net.sourceforge.jaad.aac.SampleBuffer;
import org.lwjgl.stb.STBVorbis;
import org.lwjgl.stb.STBVorbisInfo;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

public final class CustomTones {
   public static final String PREFIX = "custom:";
   private static final String[] EXT = new String[]{".mp4", ".m4a", ".mp3", ".wav", ".ogg"};
   private static final int MAX_SECONDS = 40;
   private static final ExecutorService WORK = Executors.newSingleThreadExecutor(r -> {
      Thread t = new Thread(r, "phone-ringtone-decode");
      t.setDaemon(true);
      return t;
   });
   private static final Map<String, CustomTones.Pcm> CACHE = new ConcurrentHashMap<>();
   private static final Map<String, String> FAILED = new ConcurrentHashMap<>();
   private static volatile Thread player;
   private static volatile boolean stopFlag;

   private CustomTones() {
   }

   public static Path dir() {
      return Json.dir("ringtones");
   }

   public static boolean supported(Path p) {
      String n = p.getFileName().toString().toLowerCase(Locale.ROOT);

      for (String e : EXT) {
         if (n.endsWith(e)) {
            return true;
         }
      }

      return false;
   }

   public static List<Path> list() {
      List<Path> out = new ArrayList<>();

      try (Stream<Path> s = Files.list(dir())) {
         s.filter(p -> Files.isRegularFile(p) && supported(p)).sorted().forEach(out::add);
      } catch (Exception var6) {
      }

      return out;
   }

   public static String id(Path p) {
      return "custom:" + p.getFileName();
   }

   public static boolean isCustom(String id) {
      return id != null && id.startsWith("custom:");
   }

   public static Path file(String id) {
      return dir().resolve(id.substring("custom:".length()));
   }

   public static String name(String id) {
      String n = id.startsWith("custom:") ? id.substring("custom:".length()) : id;
      int dot = n.lastIndexOf(46);
      return dot > 0 ? n.substring(0, dot) : n;
   }

   public static String error(String id) {
      return FAILED.get(id);
   }

   public static void play(String id, float volume) {
      stop();
      Path f = file(id);
      if (!Files.exists(f)) {
         FAILED.put(id, "File not found");
      } else {
         stopFlag = false;
         Thread t = new Thread(() -> {
            try {
               CustomTones.Pcm pcm = CACHE.get(id);
               if (pcm == null) {
                  pcm = decode(f);
                  CACHE.put(id, pcm);
               }

               FAILED.remove(id);
               if (stopFlag) {
                  return;
               }

               out(pcm, volume);
            } catch (Throwable var4) {
               FAILED.put(id, "Can't play this file");
               System.err.println("[phone] ringtone " + f + ": " + var4);
            }
         }, "phone-ringtone");
         t.setDaemon(true);
         player = t;
         t.start();
      }
   }

   public static boolean playing() {
      Thread t = player;
      return t != null && t.isAlive();
   }

   public static void stop() {
      stopFlag = true;
      Thread t = player;
      player = null;
      if (t != null) {
         t.interrupt();
      }
   }

   public static void warm(String id) {
      if (isCustom(id) && !CACHE.containsKey(id)) {
         WORK.submit(() -> {
            try {
               CACHE.put(id, decode(file(id)));
            } catch (Throwable var2) {
               FAILED.put(id, "Can't play this file");
            }
         });
      }
   }

   private static void out(CustomTones.Pcm pcm, float volume) throws Exception {
      AudioFormat fmt = new AudioFormat(pcm.rate(), 16, pcm.channels(), true, false);
      SourceDataLine line = AudioSystem.getSourceDataLine(fmt);
      line.open(fmt, pcm.rate() * pcm.channels() / 5 * 2);
      line.start();

      try {
         float vol = Math.max(0.0F, Math.min(1.0F, volume * Settings.get().volume));
         short[] s = pcm.samples();
         int ch = pcm.channels();
         int fade = pcm.rate() / 10 * ch;
         byte[] buf = new byte[4096];
         int i = 0;

         while (i < s.length && !stopFlag) {
            int n = 0;

            while (n < buf.length && i < s.length) {
               float g = vol * Math.min(1.0F, (float)i / Math.max(1, fade));
               int v = Math.round(s[i++] * g);
               buf[n++] = (byte)v;
               buf[n++] = (byte)(v >> 8);
            }

            line.write(buf, 0, n);
         }

         if (!stopFlag) {
            line.drain();
         }
      } finally {
         line.stop();
         line.close();
      }
   }

   public static CustomTones.Pcm decode(Path f) throws Exception {
      String n = f.getFileName().toString().toLowerCase(Locale.ROOT);
      if (n.endsWith(".mp4") || n.endsWith(".m4a")) {
         return mp4(f);
      } else if (n.endsWith(".mp3")) {
         return mp3(f);
      } else {
         return n.endsWith(".ogg") ? ogg(f) : wav(f);
      }
   }

   private static CustomTones.Pcm mp4(Path f) throws Exception {
      Mp4Audio a = Mp4Audio.read(f);
      Decoder dec = new Decoder(a.config());
      SampleBuffer buf = new SampleBuffer();
      buf.setBigEndian(false);
      CustomTones.ShortCollector out = new CustomTones.ShortCollector();
      int rate = 0;
      int ch = 0;
      RandomAccessFile raf = new RandomAccessFile(f.toFile(), "r");

      try {
         for (int i = 0; i < a.offsets().length; i++) {
            byte[] frame = new byte[a.sizes()[i]];
            raf.seek(a.offsets()[i]);
            raf.readFully(frame);

            try {
               dec.decodeFrame(frame, buf);
            } catch (Exception var13) {
               continue;
            }

            rate = buf.getSampleRate();
            ch = buf.getChannels();
            byte[] b = buf.getData();

            for (int k = 0; k + 1 < b.length; k += 2) {
               out.add((short)(b[k] & 255 | b[k + 1] << 8));
            }

            if (rate > 0 && out.size() > 40 * rate * ch) {
               break;
            }
         }
      } catch (Throwable var14) {
         try {
            raf.close();
         } catch (Throwable var12) {
            var14.addSuppressed(var12);
         }

         throw var14;
      }

      raf.close();
      if (rate == 0) {
         throw new IllegalArgumentException("no sound decoded");
      } else {
         return new CustomTones.Pcm(out.toArray(), rate, ch);
      }
   }

   private static CustomTones.Pcm mp3(Path f) throws Exception {
      CustomTones.Pcm var13;
      try (InputStream in = new BufferedInputStream(Files.newInputStream(f))) {
         Bitstream bs = new Bitstream(in);
         javazoom.jl.decoder.Decoder dec = new javazoom.jl.decoder.Decoder();
         CustomTones.ShortCollector out = new CustomTones.ShortCollector();
         int rate = 0;
         int ch = 0;

         Header h;
         while ((h = bs.readFrame()) != null) {
            javazoom.jl.decoder.SampleBuffer sb = (javazoom.jl.decoder.SampleBuffer)dec.decodeFrame(h, bs);
            rate = sb.getSampleFrequency();
            ch = sb.getChannelCount();
            short[] s = sb.getBuffer();

            for (int i = 0; i < sb.getBufferLength(); i++) {
               out.add(s[i]);
            }

            bs.closeFrame();
            if (out.size() > 40 * rate * ch) {
               break;
            }
         }

         if (rate == 0) {
            throw new IllegalArgumentException("no sound decoded");
         }

         var13 = new CustomTones.Pcm(out.toArray(), rate, ch);
      }

      return var13;
   }

   private static CustomTones.Pcm ogg(Path f) throws Exception {
      byte[] bytes = Files.readAllBytes(f);
      ByteBuffer data = MemoryUtil.memAlloc(bytes.length);
      long handle = 0L;

      CustomTones.Pcm var28;
      try (MemoryStack stack = MemoryStack.stackPush()) {
         data.put(bytes).flip();
         IntBuffer err = stack.mallocInt(1);
         handle = STBVorbis.stb_vorbis_open_memory(data, err, null);
         if (handle == 0L) {
            throw new IllegalArgumentException("not an OGG Vorbis file (" + err.get(0) + ")");
         }

         STBVorbisInfo info = STBVorbisInfo.malloc(stack);
         STBVorbis.stb_vorbis_get_info(handle, info);
         int ch = info.channels();
         int rate = info.sample_rate();
         CustomTones.ShortCollector out = new CustomTones.ShortCollector();
         ShortBuffer chunk = MemoryUtil.memAllocShort(4096 * ch);

         try {
            while (out.size() < 40 * rate * ch) {
               chunk.clear();
               int frames = STBVorbis.stb_vorbis_get_samples_short_interleaved(handle, ch, chunk);
               if (frames <= 0) {
                  break;
               }

               for (int i = 0; i < frames * ch; i++) {
                  out.add(chunk.get(i));
               }
            }
         } finally {
            MemoryUtil.memFree(chunk);
         }

         var28 = new CustomTones.Pcm(out.toArray(), rate, ch);
      } finally {
         if (handle != 0L) {
            STBVorbis.stb_vorbis_close(handle);
         }

         MemoryUtil.memFree(data);
      }

      return var28;
   }

   private static CustomTones.Pcm wav(Path f) throws Exception {
      CustomTones.Pcm var17;
      try (AudioInputStream src = AudioSystem.getAudioInputStream(new BufferedInputStream(Files.newInputStream(f)))) {
         AudioFormat sf = src.getFormat();
         int ch = Math.max(1, sf.getChannels());
         AudioFormat target = new AudioFormat(sf.getSampleRate(), 16, ch, true, false);

         try (AudioInputStream in = AudioSystem.getAudioInputStream(target, src)) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            int limit = (int)(40.0F * sf.getSampleRate() * ch * 2.0F);

            int r;
            while ((r = in.read(b)) > 0 && bo.size() < limit) {
               bo.write(b, 0, r);
            }

            byte[] all = bo.toByteArray();
            short[] s = new short[all.length / 2];

            for (int i = 0; i < s.length; i++) {
               s[i] = (short)(all[2 * i] & 255 | all[2 * i + 1] << 8);
            }

            var17 = new CustomTones.Pcm(s, Math.round(sf.getSampleRate()), ch);
         }
      }

      return var17;
   }

   public record Pcm(short[] samples, int rate, int channels) {
      public long ms() {
         return this.samples.length * 1000L / Math.max(1, this.rate * this.channels);
      }
   }

   private static final class ShortCollector {
      private short[] a = new short[65536];
      private int n;

      void add(short v) {
         if (this.n == this.a.length) {
            this.a = Arrays.copyOf(this.a, this.a.length * 2);
         }

         this.a[this.n++] = v;
      }

      int size() {
         return this.n;
      }

      short[] toArray() {
         return Arrays.copyOf(this.a, this.n);
      }
   }
}
