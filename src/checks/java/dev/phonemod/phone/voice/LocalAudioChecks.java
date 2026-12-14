package dev.phonemod.phone.voice;

import dev.phonemod.phone.data.Settings;
import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sound.sampled.SourceDataLine;
import static dev.phonemod.phone.voice.VoiceChecks.await;

public class LocalAudioChecks {
   static void run() throws Exception {
      Settings s = new Settings();
      VoiceFilter filter = new VoiceFilter();
      filter.reset();
      short[] frame = new short[960];
      for (int i = 0; i < 40; i++) tone(filter, s, frame, 140);
      assert Math.abs(frame[0]) < 28 : "background attenuation";
      tone(filter, s, frame, 4000);
      assert Math.abs(frame[959]) > 3500 : "speech attack";
      filter.reset();
      java.util.Arrays.fill(frame, (short)140);
      for (int i = 0; i < 40; i++) filter.process(frame, s, false);
      for (short sample : frame) assert sample == 140 : "bridge filtered twice";
      s.noiseSuppression = false;
      s.autoGain = true;
      filter.reset();
      for (int i = 0; i < 80; i++) tone(filter, s, frame, 1200);
      assert frame[959] > 3000 : "quiet speech";
      s.micGain = 300;
      tone(filter, s, frame, 30000);
      for (short sample : frame) assert Math.abs((int)sample) <= 32000;
      System.out.println("PASS noise attenuation, speech recovery, automatic gain and peak limit");

      s.micGain = 100;
      s.autoGain = false;
      s.micSource = Settings.MicSource.SIMPLE_VC;
      AtomicInteger played = new AtomicInteger();
      AtomicInteger lines = new AtomicInteger();
      short[] sound = new short[960];
      java.util.Arrays.fill(sound, (short)8000);
      MicTest test = new MicTest(s, () -> true, name -> { throw new AssertionError(); }, output(played, lines));
      runBridgeTest(test, s, sound, played, lines);
   }

   public static MicTest independent(Settings settings, java.util.function.BooleanSupplier available, AtomicInteger played) {
      VoiceChecks.Fixture fake = new VoiceChecks.Fixture();
      fake.tone = true;
      VoiceBridge.disable(true);
      VoiceBridge.mute(true);
      return new MicTest(settings, available, fake::open, output(played, new AtomicInteger()));
   }

   private static MicTest.Output output(AtomicInteger played, AtomicInteger lines) {
      return name -> (SourceDataLine)Proxy.newProxyInstance(LocalAudioChecks.class.getClassLoader(), new Class[]{SourceDataLine.class},
            (obj, method, args) -> switch (method.getName()) {
               case "open" -> lines.incrementAndGet();
               case "close" -> lines.decrementAndGet();
               case "start", "flush" -> null;
               case "isOpen" -> true;
               case "available", "getBufferSize" -> 5760;
               case "write" -> {
                  byte[] data = (byte[])args[0];
                  int i = (int)args[1];
                  played.set((data[i] & 255) | data[i + 1] << 8);
                  yield 1920;
               }
               default -> throw new AssertionError(method.getName());
            });
   }

   private static void runBridgeTest(MicTest test, Settings s, short[] sound, AtomicInteger played, AtomicInteger lines) throws Exception {
      try (test) {
         test.start(MicTest.Mode.MONITOR);
         assert test.mode() == null;
         s.allowMic = true;
         test.start(MicTest.Mode.METER);
         await(() -> {
            VoiceBridge.micAudio(sound);
            return test.level() > 0;
         });
         assert played.get() == 0 && test.recordedMs() == 0;
         test.stop();
         await(() -> test.mode() == null);
         test.start(MicTest.Mode.MONITOR);
         await(() -> {
            VoiceBridge.micAudio(sound);
            return played.get() > 0;
         });
         assert played.get() == 2000;
         VoiceBridge.mute(true);
         await(() -> test.mode() == null);
         assert lines.get() == 0;
         VoiceBridge.mute(false);
         s.micGain = 50;
         test.start(MicTest.Mode.RECORD);
         await(() -> {
            VoiceBridge.micAudio(sound);
            return test.recordedMs() >= 80;
         });
         test.stop();
         await(() -> test.mode() == null);
         assert test.recordedMs() <= 5000 && lines.get() == 0;
         assert test.playbackLabel().equals("Phone Audio (Filter Off)");
         test.start(MicTest.Mode.PLAY);
         await(() -> test.mode() == null);
         assert played.get() == 4000 && lines.get() == 0;
         test.start(MicTest.Mode.ORIGINAL);
         await(() -> test.mode() == null);
         assert played.get() == 8000 && lines.get() == 0;
         System.out.println("PASS paired local processed and original playback");
         test.start(MicTest.Mode.METER);
         s.allowMic = false;
         await(() -> test.mode() == null);
         assert test.recordedMs() == 0;
      }
      assert test.recordedMs() == 0;
      try (VoiceChecks.Fixture fake = new VoiceChecks.Fixture();
           MicTest local = new MicTest(fake.s, () -> fake.authorized, fake::open, name -> { throw new AssertionError(); })) {
         fake.s.micSource = Settings.MicSource.INDEPENDENT;
         VoiceBridge.disable(true);
         VoiceBridge.mute(true);
         local.start(MicTest.Mode.RECORD);
         assert local.mode() == null && fake.opens.get() == 0;
         fake.s.allowMic = true;
         local.start(MicTest.Mode.RECORD);
         await(() -> local.recordedMs() >= 40);
         for (int i = 0; i < 4; i++) {
            int before = local.recordedMs();
            VoiceBridge.disable((i & 1) == 1);
            VoiceBridge.mute((i & 2) != 0);
            VoiceBridge.micAudio(sound);
            await(() -> local.recordedMs() > before);
            assert fake.opens.get() == 1;
         }
         fake.s.allowMic = false;
         await(() -> local.mode() == null);
         assert fake.live.get() == 0 && local.recordedMs() == 0;
         fake.s.allowMic = true;
         fake.s.micSource = Settings.MicSource.AUTO;
         assert !local.canStart();
         fake.s.micSource = Settings.MicSource.SIMPLE_VC;
         assert !local.canStart();
         fake.s.micSource = Settings.MicSource.INDEPENDENT;
         fake.authorized = false;
         assert !local.canStart();
         fake.start();
         fake.authorized = true;
         Thread.sleep(80);
         assert fake.opens.get() == 1 : "call bypassed Simple VC mute";
      }
      System.out.println("PASS independent test across Simple VC mute and disable changes, revocation and call isolation");
      System.out.println("PASS synthetic local meter, monitor, recording, playback, mute and cleanup");
   }

   private static void tone(VoiceFilter filter, Settings s, short[] frame, int amplitude) {
      for (int i = 0; i < frame.length; i++) frame[i] = (short)(i % 2 == 0 ? -amplitude : amplitude);
      filter.process(frame, s, true);
   }
}
