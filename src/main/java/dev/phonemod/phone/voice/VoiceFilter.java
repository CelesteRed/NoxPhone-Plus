package dev.phonemod.phone.voice;

import dev.phonemod.phone.data.Settings;

final class VoiceFilter {
   private float previous, filtered, floor, gate, automatic;
   private int hold, speechHold;
   private float envelope;
   boolean speechOpen;
   float level;
   boolean suppression;
   private SuppressionEngine neural;
   private Settings.Suppression selected;
   private int deepFilterLimit;
   float speechProbability;
   volatile String engine = "Idle";

   void close() {
      if (neural != null) neural.close();
      neural = null;
      selected = null;
      engine = "Idle";
   }

   void reset() {
      close();
      previous = filtered = level = 0;
      floor = 220;
      automatic = gate = 1;
      hold = speechHold = 0;
      envelope = 0;
      speechOpen = false;
   }

   float process(short[] frame, Settings s, boolean independent) {
      Settings.Suppression mode = independent ? s.suppressionMode() : Settings.Suppression.OFF;
      if (mode != selected) {
         reset();
         selected = mode;
         neural = SuppressionEngine.open(mode, s.deepFilterLimit);
         deepFilterLimit = s.deepFilterLimit;
      }
      if (neural instanceof DeepFilterFilter deepFilter && deepFilterLimit != s.deepFilterLimit) {
         deepFilterLimit = s.deepFilterLimit;
         deepFilter.attenuation(deepFilterLimit);
      }
      suppression = mode != Settings.Suppression.OFF;
      if (neural != null && !neural.process(frame)) {
         neural.close();
         neural = null;
      }
      speechProbability = neural == null ? -1 : neural.speechProbability();
      boolean basic = suppression && neural == null;
      engine = !suppression ? "Off" : neural != null ? neural.name() : mode == Settings.Suppression.BASIC ? "Basic filter" : "Basic fallback";
      if (!basic) {
         filtered = previous = 0;
         gate = 1;
      }
      double energy = 0;
      int peak = 0;
      for (int i = 0; i < frame.length; i++) {
         int x = frame[i];
         if (basic) {
            filtered = 0.9896F * (filtered + x - previous);
            previous = x;
            x = Math.clamp(Math.round(filtered), -32768, 32767);
            frame[i] = (short)x;
         }
         peak = Math.max(peak, Math.abs(x));
         energy += (double)x * x;
      }

      float rms = (float)Math.sqrt(energy / frame.length);
      float manual = s.micGain / 100F;
      floor = Math.clamp(floor + (rms - floor) * (rms < floor ? 0.08F : 0.001F), 55F, 650F);
      boolean speech = rms > Math.max(330F, floor * 2.3F);
      int sensitivity = Math.clamp(s.speechGate, 0, 5);
      boolean gated = speechProbability >= 0 && sensitivity > 0;
      if (selected == Settings.Suppression.MAXIMUM && sensitivity > 0) {
         float threshold = Math.max(330F, floor * (2.3F - sensitivity * 0.15F));
         if (speech && rms > threshold) speechHold = 10;
         else if (speechHold > 0) speechHold--;
         gated = true;
      }
      if (gated) {
         float threshold = 0.8F - sensitivity * 0.1F;
         if (speechProbability >= threshold - (speechOpen ? 0.15F : 0)) speechHold = 10;
         else if (speechHold > 0) speechHold--;
      } else {
         speechHold = 0;
         envelope = 0;
      }
      speechOpen = speechHold > 0;
      if (speech) hold = 7;
      else if (hold > 0) hold--;
      float start = automatic * gate;
      float target = 1;
      if (basic && hold == 0) {
         float ratio = Math.clamp((rms / floor - 1.1F) / 1.2F, 0F, 1F);
         target = 0.10F + 0.90F * ratio * ratio;
      }
      gate += (target - gate) * (target > gate ? 0.95F : 0.18F);
      if (s.autoGain && speechProbability >= 0 && speechProbability < 0.5F) {
         // Don't learn gain from residual noise or sustain a previous speech boost.
         if (automatic > 1) automatic += (1 - automatic) * 0.25F;
      } else if (s.autoGain && speech) {
         float want = Math.clamp(3600F / rms, 0.35F, 3F);
         automatic += (want - automatic) * (want < automatic ? 0.5F : 0.035F);
      } else if (!s.autoGain) {
         automatic = 1;
      }
      float end = automatic * gate;
      float limit = 32000F / Math.max(peak, 1);
      start = Math.min(limit, start * manual);
      end = Math.min(limit, end * manual);
      float step = (end - start) / frame.length;
      double outputEnergy = 0;
      // At 48 kHz, open over 4 ms and fade over 120 ms after the 200 ms hold.
      for (int i = 0; i < frame.length; i++) {
         if (gated) envelope = speechOpen ? Math.min(1, envelope + 1F / 192) : Math.max(0, envelope - 1F / 5760);
         int sample = Math.round(frame[i] * (start + step * i) * (gated ? envelope : 1));
         frame[i] = (short)sample;
         outputEnergy += sample * sample;
      }
      level = Math.min(1F, (float)Math.sqrt(outputEnergy / frame.length) / 6000F);
      return rms * manual;
   }
}
