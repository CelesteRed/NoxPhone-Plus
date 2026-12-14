package dev.phonemod.phone.media;

/** Two uploaded slots and one pending decode. Never promote a frame ahead of the clock. */
final class VideoFramePlan {
   static boolean promote(int shown, int spare, int desired) {
      return spare >= 0 && spare != shown && (spare == desired || shown < spare && spare < desired);
   }
   static int next(int shown, int spare, int desired, int following) {
      if (shown != desired) return spare == desired ? -1 : desired;
      return following != desired && spare != following ? following : -1;
   }
}
