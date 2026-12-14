package dev.phonemod.phone.media;

import dev.phonemod.phone.data.Settings;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;
import dev.phonemod.phone.call.CallManager;
import dev.phonemod.phone.voice.Microphone;
import dev.phonemod.phone.voice.VoiceBridge;

public final class VoiceNotes {
   public static final int RATE = 16000;
   public static final int MAX_MS = 45000;
   private static final AudioFormat HW = new AudioFormat(48000.0F, 16, 1, true, false);
   private static volatile boolean recording;
   private static volatile long recStart;
   private static ByteArrayOutputStream recBuf;
   public static final List<Float> LEVELS = Collections.synchronizedList(new ArrayList<>());
   private static volatile String error;
   private static Thread recThread;
   private static volatile Microphone recorder;
   private static volatile boolean video;
   private static volatile String playingId;
   private static volatile long playStart;
   private static volatile int playMs;
   private static volatile long playback;
   private static volatile boolean playbackPending;
   private static final Map<String, float[]> WAVES = new ConcurrentHashMap<>();

   private VoiceNotes() {
   }

   public static boolean recording() {
      return recording && !video;
   }

   public static boolean videoMic() {
      Microphone mic = recorder;
      return video && recording && mic != null && mic.capturing();
   }

   public static void fakeRecording(boolean on) {
      recording = on;
      recStart = System.currentTimeMillis() - 2300L;
   }

   public static long recordedMs() {
      return recording ? System.currentTimeMillis() - recStart : 0L;
   }

   public static String error() {
      return error;
   }

   public static void start() {
      start(false);
   }

   static synchronized void start(boolean forVideo) {
      if (recording) return;
      cancel();
      video = forVideo;
      if (CallManager.get().inCall() || VoiceBridge.blocked() || !Settings.get().allowMic) {
         error = !Settings.get().allowMic ? "Enable mic in Settings" : "Mic busy or muted";
         return;
      }
      error = null;
      LEVELS.clear();
      recBuf = new ByteArrayOutputStream();
      recStart = System.currentTimeMillis();
      recording = true;
      long until = System.nanoTime() + MAX_MS * 1_000_000L;
      Microphone mic = new Microphone(Settings.get(), false,
         () -> recording && !CallManager.get().inCall() && System.nanoTime() < until, VoiceNotes::append);
      recorder = mic;
      recThread = new Thread(() -> {
         mic.run();
         synchronized (VoiceNotes.class) {
            if (recorder == mic) {
               if (recBuf.size() == 0) error = "No mic audio";
               recording = false;
            }
         }
      }, "phone-voice-record");
      recThread.setDaemon(true);
      recThread.start();
   }

   private static synchronized void append(short[] frame) {
      if (!recording || Thread.currentThread() != recThread || recBuf == null) return;
      for (int i = 0; i < frame.length; i += 3) {
         recBuf.write(ulaw((frame[i] + frame[i + 1] + frame[i + 2]) / 3));
      }
      LEVELS.add(recorder.level());
   }

   public static byte[] stop() {
      return stop(false);
   }

   static synchronized byte[] stop(boolean forVideo) {
      if (forVideo != video) return null;
      byte[] out = recBuf == null ? null : recBuf.toByteArray();
      cancel();
      return out != null && out.length >= 4000 ? out : null;
   }

   public static synchronized void cancel() {
      recording = false;
      video = false;
      if (recorder != null) recorder.stop();
      if (recThread != null) recThread.interrupt();
      recThread = null;
      recorder = null;
      recBuf = null;
   }

   public static int durationMs(byte[] ulaw) {
      return (int)(ulaw.length * 1000L / 16000L);
   }

   public static boolean active() { return recording || playbackPending || playingId != null; }

   public static boolean playing(String id) {
      return id != null && id.equals(playingId);
   }

   public static float progress(String id) {
      return playing(id) && playMs > 0 ? Math.min(1.0F, (float)(System.currentTimeMillis() - playStart) / playMs) : 0.0F;
   }

   public static void toggle(String id, Path file) {
      if (playing(id)) {
         stopPlaying();
      } else {
         playFrom(id, file, 0L);
      }
   }

   public static void playFrom(String id, Path file, long fromMs) {
      startPlayback(id, file, null, fromMs);
   }

   static long playAudio(String id, byte[] audio, long fromMs) {
      return startPlayback(id, null, audio, fromMs);
   }

   private static synchronized long startPlayback(String id, Path file, byte[] audio, long fromMs) {
      long generation = ++playback;
      playbackPending = true;
      playingId = null;
      Thread thread = new Thread(() -> play(id, file, audio, fromMs, generation), "phone-voice-play");
      thread.setDaemon(true);
      thread.start();
      return generation;
   }

   static synchronized void stopPlaying(long generation) {
      if (generation != 0 && playback == generation) stopPlaying();
   }

   public static synchronized void stopPlaying() {
      playback++;
      playbackPending = false;
      playingId = null;
   }

   private static void play(String id, Path file, byte[] audio, long fromMs, long generation) {
      SourceDataLine line = null;
      try {
         if (generation != playback) return;
         byte[] data = audio != null ? audio : MediaLimits.file(file, MediaLimits.VOICE_BYTES);
         if (data.length > MediaLimits.VOICE_BYTES) return;
         int skip = (int)Math.min(data.length, Math.max(0L, fromMs) * 16L);
         if (generation != playback) return;
         String output = Settings.get().outputDevice;
         line = output.isEmpty() ? AudioSystem.getSourceDataLine(HW) : AudioSystem.getSourceDataLine(HW, Microphone.mixer(output));
         line.open(HW, 19200);
         synchronized (VoiceNotes.class) {
            if (generation != playback) return;
            playingId = id;
            playbackPending = false;
            playMs = (data.length - skip) / 16;
            playStart = System.currentTimeMillis();
         }
         line.start();
         float vol = Settings.get().callVolume;
         int prev = 0;
         byte[] out = new byte[5760];
         int o = 0;

         for (int i = skip; i < data.length; i++) {
            byte b = data[i];
            if (generation != playback) {
               break;
            }

            int s = Math.max(-32768, Math.min(32767, Math.round(unulaw(b) * vol)));

            for (int k = 1; k <= 3; k++) {
               int v = prev + (s - prev) * k / 3;
               out[o++] = (byte)v;
               out[o++] = (byte)(v >> 8);
            }

            prev = s;
            if (o == out.length) {
               line.write(out, 0, o);
               o = 0;
            }
         }

         if (o > 0 && generation == playback) {
            line.write(out, 0, o);
         }

         if (generation == playback) {
            line.drain();
         }
      } catch (Exception var21) {
         System.err.println("[phone] couldn't play voice message: " + var21);
      } finally {
         if (line != null) {
            line.stop();
            if (generation != playback) line.flush();
            line.close();
         }

         synchronized (VoiceNotes.class) {
            if (generation == playback) {
               playingId = null;
               playbackPending = false;
            }
         }
      }
   }

   public static float[] wave(String id, Path file, int n) {
      float[] w = WAVES.get(id);
      if (w != null) {
         return w;
      } else {
         float[] out = new float[n];
         WAVES.put(id, out);
         Images.WORKER.submit(() -> {
            try {
               byte[] data = MediaLimits.file(file, MediaLimits.VOICE_BYTES);
               int per = Math.max(1, data.length / n);
               float max = 1.0F;
               float[] tmp = new float[n];

               for (int i = 0; i < n; i++) {
                  double sum = 0.0;
                  int c = 0;

                  for (int j = i * per; j < Math.min(data.length, (i + 1) * per); j++) {
                     int v = unulaw(data[j]);
                     sum += (double)v * v;
                     c++;
                  }

                  tmp[i] = (float)Math.sqrt(sum / Math.max(1, c));
                  max = Math.max(max, tmp[i]);
               }

               for (int i = 0; i < n; i++) {
                  out[i] = Math.max(0.12F, tmp[i] / max);
               }
            } catch (Exception var13) {
            }
         });
         return out;
      }
   }

   private static byte ulaw(int pcm) {
      int sign = pcm >> 8 & 128;
      if (sign != 0) {
         pcm = -pcm;
      }

      if (pcm > 32635) {
         pcm = 32635;
      }

      pcm += 132;
      int exp = 7;

      for (int mask = 16384; (pcm & mask) == 0 && exp > 0; mask >>= 1) {
         exp--;
      }

      int mant = pcm >> exp + 3 & 15;
      return (byte)(~(sign | exp << 4 | mant));
   }

   private static int unulaw(byte b) {
      int u = ~b & 0xFF;
      int sign = u & 128;
      int exp = u >> 4 & 7;
      int mant = u & 15;
      int s = (mant << 3) + 132 << exp;
      s -= 132;
      return sign != 0 ? -s : s;
   }
}
