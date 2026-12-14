package dev.phonemod.phone.voice;

import dev.phonemod.phone.data.Settings;
import java.util.Arrays;
import java.util.function.BooleanSupplier;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;

public final class MicTest implements AutoCloseable {
   public enum Mode { METER, MONITOR, RECORD, PLAY, ORIGINAL }
   private final Settings settings;
   private final BooleanSupplier available;
   private final Microphone.Input input;
   private final Output output;
   private volatile Mode mode;
   private volatile Microphone mic;
   private volatile String message;
   private volatile Thread worker;
   private volatile int length;
   private volatile float inputLevel;
   private volatile boolean filtered, unfiltered;
   private volatile String clipEngine;
   private volatile boolean cancelled;
   private volatile boolean closed;
   private byte[] clip, original;
   private long deadline;
   private long revision;
   private Settings.MicSource source;

   interface Output {
      SourceDataLine open(String name) throws LineUnavailableException;
   }

   public MicTest(Settings settings, BooleanSupplier available) {
      this(settings, available, Microphone::open, name -> name.isEmpty()
         ? AudioSystem.getSourceDataLine(Microphone.FORMAT)
         : AudioSystem.getSourceDataLine(Microphone.FORMAT, Microphone.mixer(name)));
   }

   MicTest(Settings settings, BooleanSupplier available, Microphone.Input input, Output output) {
      this.settings = settings;
      this.available = available;
      this.input = input;
      this.output = output;
   }

   public Mode mode() {
      return mode;
   }

   public int recordedMs() {
      return length / 96;
   }

   public String playbackLabel() {
      if (filtered && unfiltered) return "Phone Audio (Mixed)";
      if (filtered || !unfiltered && settings.noiseSuppression && settings.micSource != Settings.MicSource.SIMPLE_VC)
         return "Noise-Suppressed Audio";
      return "Phone Audio (Filter Off)";
   }

   public float inputLevel() {
      Microphone m = mic;
      return m != null && m.capturing() ? inputLevel : 0;
   }

   public float level() {
      Microphone m = mic;
      return m == null ? 0 : m.level();
   }

   private boolean blocked() {
      return settings.micSource != Settings.MicSource.INDEPENDENT && VoiceBridge.blocked();
   }

   public boolean canStart() {
      return !closed && worker == null && settings.allowMic && !blocked() && available.getAsBoolean();
   }

   public String status() {
      if (!settings.allowMic) return "Enable microphone access first";
      if (blocked()) return "Simple VC muted";
      if (!available.getAsBoolean()) return "Microphone in use";
      if (message != null) return message;
      if (mode == Mode.PLAY) return "Playing " + playbackLabel();
      if (mode == Mode.ORIGINAL) return "Playing Original Audio";
      Microphone m = mic;
      if (m == null) return clipEngine == null ? "Ready" : "Clip · " + clipEngine;
      String status = m.status();
      if ("Independent".equals(status)) return status + " · " + m.suppressionEngine();
      if ("Simple VC".equals(status)) return "Simple VC · Phone filter off";
      return status == null ? "Starting…" : status;
   }

   public synchronized void start(Mode action) {
      if (!canStart()) return;
      if ((action == Mode.PLAY || action == Mode.ORIGINAL) && length == 0) return;
      if (action == Mode.RECORD) {
         clear();
         clip = new byte[48000 * 2 * 5];
         original = new byte[clip.length];
      }
      cancelled = false;
      message = null;
      mode = action;
      source = settings.micSource;
      revision = VoiceBridge.revision();
      deadline = System.nanoTime() + (action == Mode.RECORD ? 5L : 60L) * 1_000_000_000L;
      worker = new Thread(() -> run(action), "phone-mic-test");
      worker.setDaemon(true);
      worker.start();
   }

   private boolean active() {
      return !closed && !cancelled && settings.allowMic && available.getAsBoolean()
         && settings.micSource == source && (source == Settings.MicSource.INDEPENDENT
            || !VoiceBridge.blocked() && revision == VoiceBridge.revision()) && System.nanoTime() < deadline;
   }

   private void run(Mode action) {
      boolean playback = action == Mode.PLAY || action == Mode.ORIGINAL;
      boolean listen = action == Mode.MONITOR || playback;
      try (SourceDataLine line = listen && active() ? output.open(settings.outputDevice) : null) {
         if (!active()) return;
         if (line != null) {
            line.open(Microphone.FORMAT, 5760);
            line.start();
         }
         if (playback) {
            play(line, action == Mode.ORIGINAL ? original : clip);
         } else {
            byte[] raw = new byte[1920];
            mic = new Microphone(settings, false, this::active, pcm -> {
               if (!active() || action == Mode.METER) return;
               for (int i = 0; i < pcm.length; i++) {
                  int sample = listen ? pcm[i] / 4 : pcm[i];
                  raw[2 * i] = (byte)sample;
                  raw[2 * i + 1] = (byte)(sample >> 8);
               }
               if (action == Mode.RECORD) {
                  synchronized (this) {
                     if (!active() || clip == null) return;
                     String engine = mic.suppressionEngine();
                     if (clipEngine == null) clipEngine = engine;
                     else if (!clipEngine.equals(engine)) clipEngine = "Mixed";
                     if (mic.suppressionApplied()) filtered = true;
                     else unfiltered = true;
                     System.arraycopy(raw, 0, clip, length, raw.length);
                     length += raw.length;
                     if (length == clip.length) cancelled = true;
                  }
               } else {
                  try {
                     if (line.isOpen() && line.available() >= raw.length && active()) line.write(raw, 0, raw.length);
                     else if (!line.isOpen()) throw new IllegalStateException();
                  } catch (RuntimeException failed) {
                     message = "Check output device";
                     cancelled = true;
                  }
               }
            }, input, source == Settings.MicSource.INDEPENDENT);
            inputLevel = 0;
            mic.beforeFilter = pcm -> {
               double energy = 0;
               for (short x : pcm) energy += x * x;
               inputLevel = Math.min(1F, (float)Math.sqrt(energy / pcm.length) / 6000F);
               if (action == Mode.RECORD) captureInput(pcm);
            };
            mic.run();
            Arrays.fill(raw, (byte)0);
            if (action == Mode.RECORD && length == 0) message = "No audio recorded";
         }
         if (line != null) line.flush();
      } catch (InterruptedException stopped) {
         Thread.currentThread().interrupt();
      } catch (LineUnavailableException | RuntimeException unavailable) {
         message = "Check output device";
      } finally {
         synchronized (this) {
            if (!settings.allowMic || closed) clear();
            mic = null;
            worker = null;
            mode = null;
         }
      }
   }

   private synchronized void captureInput(short[] pcm) {
      if (!active() || original == null) return;
      for (int i = 0; i < pcm.length; i++) {
         original[length + 2 * i] = (byte)pcm[i];
         original[length + 2 * i + 1] = (byte)(pcm[i] >> 8);
      }
   }

   private void play(SourceDataLine line, byte[] audio) throws InterruptedException {
      int offset = 0;
      long last = System.nanoTime();
      while (active()) {
         if (!line.isOpen() || System.nanoTime() - last > 1_000_000_000L) throw new IllegalStateException();
         if (offset == length && line.available() >= line.getBufferSize()) return;
         if (offset < length && line.available() >= 1920) {
            if (audio == null || !active()) return;
            int n = line.write(audio, offset, 1920);
            if (n <= 0) throw new IllegalStateException();
            offset += n;
            last = System.nanoTime();
         } else {
            Thread.sleep(5);
         }
      }
   }

   public synchronized void stop() {
      cancelled = true;
      if (mic != null) mic.stop();
      if (worker != null) worker.interrupt();
   }

   private void clear() {
      if (clip != null) Arrays.fill(clip, (byte)0);
      if (original != null) Arrays.fill(original, (byte)0);
      original = clip = null;
      filtered = unfiltered = false;
      clipEngine = null;
      length = 0;
   }

   @Override
   public synchronized void close() {
      closed = true;
      stop();
      clear();
   }
}
