package dev.phonemod.phone.ui;

import dev.phonemod.phone.data.Settings;

public final class Theme {
   public static final int BLUE = -16087809;
   public static final int GREEN = -13577896;
   public static final int RED = -50384;
   public static final int ORANGE = -24822;
   public static final int GREY_BUBBLE_LIGHT = -1447445;
   public static final int GREY_BUBBLE_DARK = -14277334;

   private Theme() {
   }

   public static boolean dark() {
      return Settings.get().darkMode;
   }

   public static int bg() {
      return dark() ? -16777216 : -1;
   }

   public static int bg2() {
      return dark() ? -14935010 : -855305;
   }

   public static int card() {
      return dark() ? -14935010 : -1;
   }

   public static int text() {
      return dark() ? -1 : -16777216;
   }

   public static int sub() {
      return dark() ? -7434605 : -7697778;
   }

   public static int line() {
      return dark() ? -13092806 : -2565924;
   }

   public static int field() {
      return dark() ? -14935010 : -1118480;
   }

   public static int bubbleOther() {
      return dark() ? -14277334 : -1447445;
   }

   public static int bubbleOtherText() {
      return text();
   }
}
