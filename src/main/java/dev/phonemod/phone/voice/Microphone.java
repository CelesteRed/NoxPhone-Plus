package dev.phonemod.phone.voice;

import dev.phonemod.phone.data.Settings;
import dev.phonemod.phone.data.Settings.MicSource;
import dev.phonemod.phone.data.Settings.TalkMode;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.BooleanControl;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.Mixer;
import javax.sound.sampled.SourceDataLine;
import javax.sound.sampled.TargetDataLine;

public final class Microphone {
   public static final AudioFormat FORMAT = new AudioFormat(48000, 16, 1, true, false);
   private static final ReentrantLock OWNER = new ReentrantLock();
   private final Settings settings;
   private final BooleanSupplier authorized;
   private final Consumer<short[]> sink;
   private final Input input;
   private final boolean independentTest;
   private final boolean call;
   private final short[] pending = new short[960];
   private final short[] frame = new short[960];
   private final byte[] raw = new byte[1920];
   private volatile boolean stopped;
   private volatile boolean muted;
   private volatile boolean pressed;
   private volatile long lastPress;
   private volatile long revision;
   private volatile String status;
   private volatile float level;
   private volatile long generation;
   private volatile BooleanSupplier permission = () -> false;
   private volatile long bridgeRevision;
   private volatile MicSource source;
   private volatile TalkMode mode;
   private volatile String device;
   private volatile boolean deviceMuted;
   private boolean ready;
   private long arrival;
   Consumer<short[]> beforeFilter;
   private final VoiceFilter filter = new VoiceFilter();
   private int hangover;

   interface Input {
      TargetDataLine open(String device) throws LineUnavailableException;
   }

   public Microphone(Settings settings, boolean call, BooleanSupplier authorized, Consumer<short[]> sink) {
      this(settings, call, authorized, sink, Microphone::open);
   }

   Microphone(Settings settings, boolean call, BooleanSupplier authorized, Consumer<short[]> sink, Input input) {
      this(settings, call, authorized, sink, input, false);
   }

   Microphone(Settings settings, boolean call, BooleanSupplier authorized, Consumer<short[]> sink, Input input, boolean independentTest) {
      this.independentTest = independentTest && !call;
      this.settings = settings;
      this.call = call;
      this.authorized = authorized;
      this.sink = sink;
      this.input = input;
   }

   public static List<String> devices(boolean input) {
      List<String> names = new ArrayList<>();
      names.add("");
      DataLine.Info line = new DataLine.Info(input ? TargetDataLine.class : SourceDataLine.class, FORMAT);
      for (Mixer.Info info : AudioSystem.getMixerInfo()) {
         if (AudioSystem.getMixer(info).isLineSupported(line)) names.add(info.getName());
      }
      return names;
   }

   public static Mixer.Info mixer(String name) throws LineUnavailableException {
      if (name.isEmpty()) return null;
      for (Mixer.Info info : AudioSystem.getMixerInfo()) {
         if (name.equals(info.getName())) return info;
      }
      throw new LineUnavailableException();
   }

   static TargetDataLine open(String name) throws LineUnavailableException {
      TargetDataLine line = name.isEmpty() ? AudioSystem.getTargetDataLine(FORMAT)
         : AudioSystem.getTargetDataLine(FORMAT, mixer(name));
      try {
         line.open(FORMAT, 11520);
         line.start();
         return line;
      } catch (LineUnavailableException | RuntimeException e) {
         line.close();
         throw e;
      }
   }

   public void mute(boolean value) {
      if (muted != value) {
         muted = value;
         revision++;
      }
   }

   public void press(boolean value) {
      if (value) lastPress = System.nanoTime();
      if (pressed != value) {
         pressed = value;
         if (settings.talkMode == TalkMode.PUSH_TO_TALK) revision++;
      }
   }

   public void stop() {
      stopped = true;
   }

   public String status() {
      if (!settings.allowMic) return "Enable mic in Settings";
      if (muted) return "Muted";
      if (deviceMuted) return "Device muted";
      if (!independentTest && VoiceBridge.blocked()) return "Simple VC muted";
      if (call && settings.talkMode == TalkMode.PUSH_TO_TALK && !held()) return "Push to talk";
      return status;
   }

   public String suppressionEngine() {
      return capturing() ? filter.engine : "Idle";
   }

   boolean suppressionApplied() {
      return filter.suppression;
   }

   public float level() {
      return capturing() ? level : 0;
   }

   private boolean held() {
      return pressed && System.nanoTime() - lastPress < 300_000_000L;
   }

   public boolean capturing() {
      return current() && !deviceMuted && ("Independent".equals(status) || "Simple VC".equals(status));
   }

   private boolean permitted() {
      return !stopped && !muted && settings.allowMic && (independentTest ? settings.micSource == MicSource.INDEPENDENT : !VoiceBridge.blocked())
         && (!call || settings.talkMode != TalkMode.PUSH_TO_TALK || held()) && authorized.getAsBoolean();
   }

   public BooleanSupplier permission() {
      return permission;
   }

   public boolean current() {
      return permitted() && generation == revision && (independentTest || bridgeRevision == VoiceBridge.revision())
         && source == settings.micSource && mode == settings.talkMode && device != null && device.equals(settings.inputDevice);
   }

   public void run() {
      try {
         OWNER.lockInterruptibly();
         try {
            while (!stopped && authorized.getAsBoolean()) {
               if (!permitted()) {
                  level = 0;
                  if (!call) return;
                  Thread.sleep(40);
                  continue;
               }
               generation = revision;
               bridgeRevision = VoiceBridge.revision();
               source = settings.micSource;
               mode = settings.talkMode;
               deviceMuted = false;
               device = settings.inputDevice;
               permission = new BooleanSupplier() {
                  public boolean getAsBoolean() {
                     return permission == this && !deviceMuted && current();
                  }
               };
               int delay = 500;
               while (current()) {
                  if (source != MicSource.SIMPLE_VC) {
                     try (TargetDataLine line = input.open(device)) {
                        delay = 500;
                        try {
                           capture(line);
                        } finally {
                           filter.close();
                        }
                        status = "Mic stopped";
                     } catch (SecurityException denied) {
                        status = "Mic access denied";
                        pause(delay);
                        delay = Math.min(5000, delay * 2);
                        continue;
                     } catch (LineUnavailableException | RuntimeException unavailable) {
                        status = device.isEmpty() ? "Check mic or permissions" : "Selected mic unavailable";
                     }
                  } else {
                     status = "Waiting for Simple VC";
                  }
                  level = 0;
                  if (source == MicSource.SIMPLE_VC || source == MicSource.AUTO && device.isEmpty() && !deviceMuted) {
                     bridge(delay);
                  } else {
                     pause(delay);
                  }
                  delay = Math.min(5000, delay * 2);
               }
            }
         } finally {
            OWNER.unlock();
         }
      } catch (InterruptedException ignored) {
         Thread.currentThread().interrupt();
      } finally {
         level = 0;
      }
   }

   private void pause(int ms) throws InterruptedException {
      for (int left = ms; left > 0 && current(); left -= 50) Thread.sleep(50);
   }

   private void capture(TargetDataLine line) throws InterruptedException {
      reset();
      BooleanControl mute = line.isControlSupported(BooleanControl.Type.MUTE)
         ? (BooleanControl)line.getControl(BooleanControl.Type.MUTE) : null;
      long last = System.nanoTime();
      status = "Independent";
      while (current()) {
         if (mute != null && mute.getValue()) {
            deviceMuted = true;
            level = 0;
            status = "Device muted";
            Thread.sleep(100);
            line.flush();
            last = System.nanoTime();
            reset();
            continue;
         }
         deviceMuted = false;
         if (!line.isOpen()) return;
         if (line.available() < raw.length) {
            if (System.nanoTime() - last > 800_000_000L) return;
            Thread.sleep(5);
            continue;
         }
         if (line.read(raw, 0, raw.length) != raw.length) return;
         last = System.nanoTime();
         if (mute != null && mute.getValue()) continue;
         status = "Independent";
         for (int i = 0; i < frame.length; i++) {
            frame[i] = (short)(raw[2 * i] & 255 | raw[2 * i + 1] << 8);
         }
         deliver(true);
         if (line.available() < raw.length) Thread.sleep(12);
      }
   }

   private synchronized void receive(short[] pcm) {
      if (!current()) return;
      System.arraycopy(pcm, 0, pending, 0, pending.length);
      arrival = System.nanoTime();
      ready = true;
      notifyAll();
   }

   private void bridge(int delay) throws InterruptedException {
      reset();
      long retry = System.nanoTime() + delay * 1_000_000L;
      synchronized (this) {
         ready = false;
         arrival = 0;
      }
      VoiceBridge.setSink(this::receive);
      try {
         while (current()) {
            synchronized (this) {
               long now = System.nanoTime();
               if (!ready || now - arrival > 120_000_000L) {
                  ready = false;
                  if (arrival != 0 && now - arrival > 400_000_000L) {
                     if (source == MicSource.AUTO) return;
                     status = "Waiting for Simple VC";
                     level = 0;
                     reset();
                     arrival = 0;
                  }
                  if (source == MicSource.AUTO && arrival == 0 && now >= retry) return;
                  wait(50);
                  continue;
               }
               System.arraycopy(pending, 0, frame, 0, frame.length);
               ready = false;
            }
            status = "Simple VC";
            deliver(false);
         }
      } finally {
         VoiceBridge.setSink(null);
      }
   }

   private void reset() {
      filter.reset();
      hangover = 0;
   }

   private void deliver(boolean independent) {
      if (beforeFilter != null && current()) beforeFilter.accept(frame);
      float rms = filter.process(frame, settings, independent);
      level = filter.level;
      if (call && mode == TalkMode.VOICE) {
         boolean gatedSpeech = settings.speechGate > 0
            ? filter.speechOpen
            : filter.speechProbability >= 0 ? filter.speechProbability >= 0.5F : rms >= 600;
         if (gatedSpeech) hangover = filter.speechOpen ? 6 : 10;
         else if (hangover == 0) return;
         else hangover--;
      }
      if (current()) sink.accept(frame);
   }
}
