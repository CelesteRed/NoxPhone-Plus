package dev.phonemod.phone.voice;

import dev.phonemod.phone.data.Settings;

interface SuppressionEngine extends AutoCloseable {
   static SuppressionEngine open(Settings.Suppression mode, int deepFilterLimit) {
      return switch (mode) {
         case PERFORMANCE -> NeuralFilter.open();
         case QUALITY, MAXIMUM -> DeepFilterFilter.open(deepFilterLimit);
         case OFF, BASIC -> null;
      };
   }

   String name();

   // 960 mono samples at 48 kHz. Leave input intact on failure for Basic fallback.
   boolean process(short[] frame);

   default float speechProbability() {
      return -1;
   }

   @Override
   void close();
}
