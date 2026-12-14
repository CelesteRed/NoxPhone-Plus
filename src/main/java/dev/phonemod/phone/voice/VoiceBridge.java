package dev.phonemod.phone.voice;

import java.util.function.Consumer;

public final class VoiceBridge {
   private static volatile Consumer<short[]> sink;
   private static volatile boolean muted;
   private static volatile boolean disabled;
   private static volatile long revision;

   private VoiceBridge() {
   }

   public static void setSink(Consumer<short[]> s) {
      sink = s;
   }

   public static boolean blocked() {
      return muted || disabled;
   }

   public static long revision() {
      return revision;
   }

   static synchronized void mute(boolean value) {
      if (muted != value) {
         muted = value;
         revision++;
      }
   }

   static synchronized void disable(boolean value) {
      if (disabled != value) {
         disabled = value;
         revision++;
      }
   }

   static void micAudio(short[] pcm) {
      Consumer<short[]> s = sink;
      if (s != null && !blocked() && pcm != null && pcm.length == 960) {
         s.accept(pcm);
      }
   }
}
