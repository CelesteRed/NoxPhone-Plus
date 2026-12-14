package dev.phonemod.phone.call;

import dev.phonemod.phone.data.Settings;
import dev.phonemod.phone.voice.Microphone;
import io.github.jaredmdobson.concentus.OpusApplication;
import io.github.jaredmdobson.concentus.OpusDecoder;
import io.github.jaredmdobson.concentus.OpusEncoder;
import io.github.jaredmdobson.concentus.OpusSignal;
import java.util.Arrays;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.function.BiConsumer;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;
import java.util.function.BooleanSupplier;

public final class AudioIO {
   public static final int RATE = 48000;
   public static final int FRAME = 960;
   private static final AudioFormat FORMAT = new AudioFormat(48000.0F, 16, 1, true, false);
   private final BiConsumer<Integer, byte[]> sender;
   private volatile boolean running;
   private final Microphone mic;
   private final byte[] encoded = new byte[1275];
   private volatile String speakerProblem;
   private BooleanSupplier lastPermission;
   private volatile float volume = 1.0F;
   private volatile String micProblem;
   private Thread micThread;
   private Thread playThread;
   private OpusEncoder encoder;
   private int seq;
   private final OpusPacketBuffer jitter = new OpusPacketBuffer();
   private final GroupAudioMixer groupMixer;
   private final ArrayBlockingQueue<short[]> pcmIn = new ArrayBlockingQueue<>(25);

   public AudioIO(BooleanSupplier authorized, BiConsumer<Integer, byte[]> sender) {
      this(authorized, sender, null);
   }

   AudioIO(BooleanSupplier authorized, BiConsumer<Integer, byte[]> sender, java.util.Set<String> peers) {
      this.sender = sender;
      this.groupMixer = peers == null ? null : new GroupAudioMixer(peers);
      this.mic = new Microphone(Settings.get(), true, () -> this.running && authorized.getAsBoolean(), this::encodeAndSend);
   }

   public void setMuted(boolean m) {
      this.mic.mute(m);
   }

   public boolean capturing() {
      return this.mic.capturing();
   }

   public void setVolume(float v) {
      this.volume = v;
   }

   public String micProblem() {
      if (this.micProblem != null) return this.micProblem;
      return this.speakerProblem == null ? this.mic.status() : this.speakerProblem;
   }

   public void start() {
      if (!this.running) {
         this.running = true;
         this.micThread = new Thread(this::startInput, "phone-mic");
         this.micThread.setDaemon(true);
         this.micThread.start();
         this.playThread = new Thread(this::playLoop, "phone-speaker");
         this.playThread.setDaemon(true);
         this.playThread.start();
      }
   }

   private void startInput() {
      try {
         this.encoder = new OpusEncoder(48000, 1, OpusApplication.OPUS_APPLICATION_VOIP);
         this.encoder.setBitrate(40000);
         this.encoder.setSignalType(OpusSignal.OPUS_SIGNAL_VOICE);
         this.encoder.setComplexity(5);
         this.encoder.setUseInbandFEC(true);
         this.encoder.setPacketLossPercent(8);
      } catch (Exception var2) {
         this.micProblem = "Voice encoder unavailable";
      }

      if (running && encoder != null && micProblem == null) mic.run();
   }

   public void stop() {
      this.running = false;
      this.mic.stop();
      if (this.micThread != null) {
         this.micThread.interrupt();
      }

      if (this.playThread != null) {
         this.playThread.interrupt();
      }

      this.jitter.clear();
      this.pcmIn.clear();
   }

   private void encodeAndSend(short[] frame) {
      try {
         if (this.lastPermission != this.mic.permission()) {
            if (this.lastPermission != null) this.encoder.resetState();
            this.lastPermission = this.mic.permission();
         }
         int n = this.encoder.encode(frame, 0, FRAME, this.encoded, 0, this.encoded.length);
         if (n > 0 && this.mic.current()) {
            this.sender.accept(this.seq++, Arrays.copyOf(this.encoded, n));
         }
      } catch (Exception e) {
         this.micProblem = "Voice encoding failed";
      }
   }

   public void press(boolean pressed) {
      this.mic.press(pressed);
   }

   public String suppressionEngine() {
      return mic.suppressionEngine();
   }

   public String source() {
      return mic.status();
   }

   public int bufferedMs() {
      return (groupMixer == null ? jitter.size() + pcmIn.size() : groupMixer.buffered()) * 20;
   }

   public float level() {
      return this.mic.level();
   }

   public BooleanSupplier permission() {
      return this.mic.permission();
   }

   void playGroupOpus(String from, int seq, byte[] data) {
      if (running && groupMixer != null && groupMixer.offer(from,seq,data,System.nanoTime()))
         java.util.concurrent.locks.LockSupport.unpark(playThread);
   }

   public void playOpus(int seq, byte[] data) {
      if (this.running && jitter.offer(seq, data, System.nanoTime())) {
         java.util.concurrent.locks.LockSupport.unpark(playThread);
      }
   }

   public void play(byte[] pcm, int rate) {
      if (this.running && pcm != null && rate >= 8000 && rate <= 48000 && pcm.length <= rate / 2 && pcm.length % 2 == 0) {
         short[] s = toShorts(pcm);
         if (rate != 48000 && rate > 0) {
            s = resample(s, rate, 48000);
         }

         for (int i = 0; i + 960 <= s.length; i += 960) {
            short[] f = Arrays.copyOfRange(s, i, i + 960);
            if (!this.pcmIn.offer(f)) {
               this.pcmIn.poll();
               this.pcmIn.offer(f);
            }
         }
         java.util.concurrent.locks.LockSupport.unpark(playThread);
      }
   }

   private void playLoop() {
      while (this.running) {
         this.playDevice(Settings.get().outputDevice);
         if (this.speakerProblem != null && this.running) {
            try {
               Thread.sleep(1500);
            } catch (InterruptedException e) {
               return;
            }
         }
      }
   }

   static long startupWait(int buffered, int target, long quietNs) {
      if (buffered == 0) return 100_000_000L;
      return buffered >= target ? 0 : Math.max(0, 60_000_000L - quietNs);
   }

   private void playDevice(String output) {
      SourceDataLine line = null;

      OpusDecoder decoder;
      try {
         decoder = new OpusDecoder(48000, 1);
      } catch (Exception var23) {
         this.speakerProblem = "Voice decoder unavailable";
         return;
      }

      short[] pcm = new short[5760];
      byte[] out = new byte[1920];
      Long next = null;
      int target = 3;
      int lateCount = 0;
      int steadyFrames = 0;
      int concealed = 0;
      float agc = 1.0F;

      try {
         line = output.isEmpty() ? AudioSystem.getSourceDataLine(FORMAT)
            : AudioSystem.getSourceDataLine(FORMAT, Microphone.mixer(output));
         line.open(FORMAT, 7680);
         line.start();
         this.speakerProblem = null;
         if (groupMixer != null) {
            playGroupDevice(line, output, out);
            return;
         }

         long lastWrite = System.nanoTime();
         while (this.running && output.equals(Settings.get().outputDevice)) {
            if (next == null && pcmIn.isEmpty()) {
               long wait = startupWait(jitter.size(), target, System.nanoTime() - jitter.lastArrival());
               if (wait > 0) {
                  java.util.concurrent.locks.LockSupport.parkNanos(wait);
                  lastWrite = System.nanoTime();
                  continue;
               }
            }
            if (!line.isOpen() || System.nanoTime() - lastWrite > 1_000_000_000L) {
               throw new IllegalStateException("Output stalled");
            }
            if (line.available() < out.length) {
               Thread.sleep(8);
               continue;
            }
            lastWrite = System.nanoTime();
            short[] frame = null;
            if (!this.pcmIn.isEmpty()) {
               frame = this.pcmIn.poll();
            }

            int samples = frame == null ? 0 : frame.length;
            if (frame == null) {
               if (next == null) {
                  Integer first = jitter.first();
                  if (first == null) continue;
                  next = first.longValue();
               }

               Integer first = jitter.first();
               if (first != null && (long)first - next > 8) {
                  next = first.longValue();
                  decoder.resetState();
               }
               byte[] pkt = this.jitter.consume(next);
               try {
                  if (pkt != null) {
                     samples = decoder.decode(pkt, 0, pkt.length, pcm, 0, 5760, false);
                     concealed = 0;
                  } else {
                     byte[] after = this.jitter.peek(next + 1);
                     samples = decoder.decode(after, 0, after == null ? 0 : after.length, pcm, 0, FRAME, after != null);
                     concealed++;
                     lateCount++;
                  }
                  if (samples <= 0) throw new IllegalArgumentException("Invalid Opus packet");
               } catch (Exception badPacket) {
                  decoder.resetState();
                  next++;
                  writeSilence(line, out);
                  continue;
               }
               samples = Math.min(samples, FRAME);
               frame = pcm;

               next = next + 1;

               if (this.jitter.size() == 0 && System.nanoTime() - jitter.lastArrival() > 120_000_000L && concealed > 3) {
                  next = null;
                  if (lateCount - concealed > 2) {
                     target = Math.min(8, target + 1);
                  }

                  lateCount = 0;
                  decoder.resetState();
                  writeSilence(line, out);
                  continue;
               }

               if (++steadyFrames > 250) {
                  if (lateCount == 0 && target > 2) {
                     target--;
                  }

                  lateCount = 0;
                  steadyFrames = 0;
               }

               if (this.jitter.size() > target + 5) {
                  this.jitter.dropOldest();
                  Integer head = this.jitter.first();
                  next = head == null ? null : head.longValue();
                  decoder.resetState();
               }

               if (concealed > 0) {
                  float f = Math.max(0.0F, 1.0F - concealed * 0.25F);

                  for (int i = 0; i < samples; i++) {
                     frame[i] = (short)(frame[i] * f);
                  }
               }
            }

            double rms = 0.0;

            for (int i = 0; i < samples; i++) {
               short s = frame[i];
               rms += (double)s * s;
            }

            rms = Math.sqrt(rms / Math.max(1, samples));
            if (rms > 400.0) {
               float want = (float)Math.max(1.0, Math.min(2.5, 3500.0 / rms));
               agc += (want - agc) * (want < agc ? 0.3F : 0.03F);
            }

            float v = this.volume * Settings.get().callVolume * agc;
            int n = samples;

            for (int i = 0; i < n; i++) {
               float x = frame[i] * v;
               if (x > 24000.0F) {
                  x = 24000.0F + (x - 24000.0F) * 0.25F;
               }

               if (x < -24000.0F) {
                  x = -24000.0F + (x + 24000.0F) * 0.25F;
               }

               int s = Math.max(-32768, Math.min(32767, Math.round(x)));
               out[2 * i] = (byte)s;
               out[2 * i + 1] = (byte)(s >> 8);
            }

            line.write(out, 0, n * 2);
         }
      } catch (Exception var24) {
         this.speakerProblem = "Check output device";
         this.jitter.clear();
         this.pcmIn.clear();
      } finally {
         if (line != null) {
            try {
               line.flush();
            } finally {
               line.close();
            }
         }
      }
   }

   private void playGroupDevice(SourceDataLine line, String output, byte[] out) throws InterruptedException {
      short[] frame = new short[FRAME];
      long nextFrame=System.nanoTime();
      while (running && output.equals(Settings.get().outputDevice)) {
         if (!line.isOpen()) throw new IllegalStateException("Output closed");
         long now=System.nanoTime();
         if (now<nextFrame) { java.util.concurrent.locks.LockSupport.parkNanos(nextFrame-now); continue; }
         if (line.available() < out.length) { Thread.sleep(8); continue; }
         nextFrame=now+20_000_000L;
         if (!groupMixer.mix(frame,now)) {
            java.util.concurrent.locks.LockSupport.parkNanos(10_000_000L);
            continue;
         }
         float gain = volume * Settings.get().callVolume;
         for (int i=0;i<FRAME;i++) {
            int v=Math.clamp(Math.round(frame[i]*gain),Short.MIN_VALUE,Short.MAX_VALUE);
            out[2*i]=(byte)v; out[2*i+1]=(byte)(v>>8);
         }
         line.write(out,0,out.length);
      }
   }

   private static void writeSilence(SourceDataLine line, byte[] buf) {
      Arrays.fill(buf, (byte)0);
      line.write(buf, 0, buf.length);
   }

   private static short[] toShorts(byte[] b) {
      short[] s = new short[b.length / 2];

      for (int i = 0; i < s.length; i++) {
         s[i] = (short)(b[2 * i] & 255 | b[2 * i + 1] << 8);
      }

      return s;
   }

   private static short[] resample(short[] in, int from, int to) {
      int m = (int)((long)in.length * to / from);
      short[] out = new short[m];

      for (int i = 0; i < m; i++) {
         double pos = (double)i * from / to;
         int i0 = (int)pos;
         int i1 = Math.min(in.length - 1, i0 + 1);
         double f = pos - i0;
         out[i] = (short)Math.round(in[i0] + (in[i1] - in[i0]) * f);
      }

      return out;
   }
}
