package dev.phonemod.phone.voice;

import dev.phonemod.phone.call.AudioIO;
import dev.phonemod.phone.data.Settings;
import io.github.jaredmdobson.concentus.OpusApplication;
import io.github.jaredmdobson.concentus.OpusEncoder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sound.sampled.AudioSystem;
import static dev.phonemod.phone.voice.VoiceChecks.await;

final class NeuralChecks {
   private static java.lang.reflect.Field field(Class<?> type, String name) throws Exception {
      var f = type.getDeclaredField(name);
      f.setAccessible(true);
      return f;
   }

   static void run() throws Exception {
      Settings s = new Settings();
      s.micSource = Settings.MicSource.INDEPENDENT;
      s.allowMic = s.advancedSuppression = true;
      VoiceFilter filter = new VoiceFilter();
      filter.reset();
      boolean supported = NeuralFilter.supported();
      filter.process(new short[960], s, true);
      if (!supported) {
         assert filter.engine.equals("Basic fallback");
         System.out.println("PASS unsupported platform fallback");
         return;
      }
      assert filter.engine.equals("nnnoiseless") : filter.engine;
      filter.process(new short[960], s, false);
      assert filter.engine.equals("Off");
      filter.close();
      s.advancedSuppression = false;
      s.deepFilterSuppression = true;
      s.maximumSuppression = false;
      filter.process(new short[960], s, true);
      if (!DeepFilterFilter.supported()) {
         assert filter.engine.equals("Basic fallback");
         System.out.println("PASS DeepFilterNet3 unsupported fallback: " + DeepFilterFilter.lastError);
      } else {
         assert filter.engine.equals("DeepFilterNet3") : filter.engine;
         short[] zeros = new short[960];
         long[] times = new long[500];
         for (int i = 0; i < times.length; i++) {
            long start = System.nanoTime();
            filter.process(zeros, s, true);
            times[i] = System.nanoTime() - start;
         }
         Arrays.sort(times);
         System.out.println("PASS DeepFilterNet3 native frame and state, p95 " + times[475]/1e6 + " ms");
      }
      filter.close();
      s.deepFilterSuppression = s.maximumSuppression = false;
      s.advancedSuppression = true;
      try (MicTest test = LocalAudioChecks.independent(s, () -> true, new AtomicInteger())) {
         test.start(MicTest.Mode.RECORD);
         await(() -> test.recordedMs() >= 80 && test.status().contains("nnnoiseless"));
         assert test.playbackLabel().equals("Noise-Suppressed Audio");
         test.stop();
         await(() -> test.mode() == null);
         assert test.status().equals("Clip · nnnoiseless");
      } finally {
         VoiceBridge.disable(false);
         VoiceBridge.mute(false);
      }

      var instance = field(Settings.class, "instance");
      Object previous = instance.get(null);
      try (var fake = new VoiceChecks.Fixture()) {
         fake.tone = true;
         instance.set(null, s);
         var packets = new AtomicInteger();
         AudioIO call = new AudioIO(() -> true, (seq, data) -> {
            if (data.length > 0) packets.incrementAndGet();
         });
         Microphone mic = (Microphone)field(AudioIO.class, "mic").get(call);
         field(Microphone.class, "input").set(mic, (Microphone.Input)fake::open);
         field(AudioIO.class, "encoder").set(call, new OpusEncoder(48000, 1, OpusApplication.OPUS_APPLICATION_VOIP));
         field(AudioIO.class, "running").set(call, true);
         Thread worker = new Thread(mic::run);
         worker.start();
         try {
            await(() -> call.suppressionEngine().equals("nnnoiseless") && packets.get() >= 4);
            s.advancedSuppression = false;
            await(() -> call.suppressionEngine().equals("Basic filter"));
            s.noiseSuppression = false;
            await(() -> call.suppressionEngine().equals("Off"));
         } finally {
            call.stop();
            worker.join(1000);
         }
         assert !worker.isAlive() && fake.live.get() == 0;
      } finally {
         instance.set(null, previous);
      }
      System.out.println("PASS nnnoiseless microphone recording, outgoing Opus and mode changes");

      s.advancedSuppression = s.noiseSuppression = true;
      var unavailable = field(NeuralFilter.class, "unavailable");
      unavailable.setBoolean(null, true);
      try {
         filter.process(new short[960], s, true);
         assert filter.engine.equals("Basic fallback");
      } finally {
         unavailable.setBoolean(null, false);
      }
      try (var gate = new VoiceChecks.Fixture()) {
         gate.s.allowMic = gate.s.advancedSuppression = true;
         gate.s.micSource = Settings.MicSource.INDEPENDENT;
         gate.s.talkMode = Settings.TalkMode.VOICE;
         gate.start();
         await(() -> gate.mic.suppressionEngine().equals("nnnoiseless"));
         Thread.sleep(100);
         assert gate.sent.get() == 0;
      }
      System.out.println("PASS forced Basic fallback and neural silence gate");
      s.advancedSuppression = s.noiseSuppression = true;
      for (int sensitivity = 1; sensitivity <= 5; sensitivity++) {
         s.speechGate = sensitivity;
         VoiceFilter gateFilter = new VoiceFilter();
         gateFilter.reset();
         field(VoiceFilter.class, "selected").set(gateFilter, Settings.Suppression.PERFORMANCE);
         float[] probability = {0};
         var fake = new SuppressionEngine() {
            @Override public String name() { return "nnnoiseless"; }
            @Override public boolean process(short[] frame) { return true; }
            @Override public float speechProbability() { return probability[0]; }
            @Override public void close() {}
         };
         field(VoiceFilter.class, "neural").set(gateFilter, fake);
         float threshold = 0.8F - sensitivity * 0.1F;
         probability[0] = threshold + 0.01F;
         gateFilter.process(new short[960], s, true);
         assert gateFilter.speechOpen;
         probability[0] = threshold - 0.16F;
         gateFilter.process(new short[960], s, true);
         assert gateFilter.speechOpen;
         for (int i = 0; i < 12; i++) gateFilter.process(new short[960], s, true);
         assert !gateFilter.speechOpen;
         gateFilter.close();
      }
      System.out.println("PASS speech gate sensitivity, hysteresis, release and hangover");
      short[] noise = new short[240000];
      Random random = new Random(9);
      for (int i = 0; i < noise.length; i++) noise[i] = (short)(random.nextGaussian() * 900);
      compare("background", noise, null, s);
      if (!Files.exists(Path.of("tools-cache/speech9.wav"))) return;
      short[] speech = read("speech9");
      compare("speech", speech, speech, s);
      for (String name : new String[]{"keyboard_typing", "clapping"}) {
         short[] input = read(name);
         compare(name, input, null, s);
         double ratio = Math.sqrt(energy(speech) / energy(input)) * 0.5;
         for (int i = 0; i < speech.length; i++) input[i] = (short)Math.clamp(Math.round(speech[i] + input[i] * ratio), -32768, 32767);
         compare("speech+" + name, input, speech, s);
      }
   }

   private static double energy(short[] samples) {
      double sum = 0;
      for (short x : samples) sum += x * x;
      return sum;
   }

   private static short[] read(String name) throws Exception {
      try (var src = AudioSystem.getAudioInputStream(Path.of("tools-cache", name + ".wav").toFile());
           var pcm = AudioSystem.getAudioInputStream(Microphone.FORMAT, src)) {
         byte[] bytes = pcm.readNBytes(480000);
         short[] samples = new short[240000];
         int peak = 1;
         for (int i = 0; i < bytes.length / 2; i++) {
            samples[i] = (short)((bytes[2*i] & 255) | bytes[2*i+1] << 8);
            peak = Math.max(peak, Math.abs((int)samples[i]));
         }
         for (int i = 0; i < samples.length; i++) samples[i] = (short)(samples[i] * 20000 / peak);
         return samples;
      }
   }

   private static void compare(String label, short[] input, short[] clean, Settings s) {
      short[] pcm = new short[960];
      for (boolean advanced : new boolean[]{false, true}) {
         s.advancedSuppression = advanced;
         VoiceFilter f = new VoiceFilter();
         f.reset();
         long[] times = new long[input.length / pcm.length];
         double in = 0, out = 0, ref = 0, cross = 0, before = 0, after = 0;
         for (int j = 0; j < times.length; j++) {
            System.arraycopy(input, j * 960, pcm, 0, 960);
            long start = System.nanoTime();
            f.process(pcm, s, true);
            times[j] = System.nanoTime() - start;
            assert !advanced || f.engine.equals("nnnoiseless");
            for (int k = 0; k < pcm.length; k++) {
               int i = j * 960 + k - (advanced ? 480 : 0);
               if (i < 0 || i >= input.length - 480) continue;
               double x = input[i], y = pcm[k], r = clean == null ? x : clean[i];
               in += x*x;
               out += y*y;
               ref += r*r;
               cross += r*y;
               before += (x-r)*(x-r);
               after += (y-r)*(y-r);
            }
         }
         f.close();
         Arrays.sort(times);
         double db = 10 * Math.log10(out / in), corr = cross / Math.sqrt(out * ref);
         System.out.printf(java.util.Locale.ROOT, "%s %s RMS %+.2f dB corr %.3f error gain %.2f dB p95 %.3f ms%n",
            label, advanced ? "advanced" : "basic", db, corr, before == 0 ? 0 : 10*Math.log10(before/after), times[237]/1e6);
         if (advanced && label.equals("background")) assert db < -6;
         if (advanced && label.equals("speech")) assert corr > 0.85 && db > -3;
         if (advanced && label.startsWith("speech+")) assert after < before;
         if (advanced && (label.equals("keyboard_typing") || label.equals("clapping"))) assert db < -2;
      }
   }
}
