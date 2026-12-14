package dev.phonemod.phone.render;

import org.joml.Matrix4f;
import org.joml.Vector3f;

public class PlacementChecks {
   public static void run() {
      for (int i = 1; i <= 2280; i++) {
         int cap = PhoneScreenTexture.capacity(i);
         assert cap >= i && cap < i + 64 && cap % 64 == 0;
      }
      int rgba = PhoneScreenTexture.capacity(810) * PhoneScreenTexture.capacity(1710) * 4;
      assert rgba == 832 * 1728 * 4;
      System.out.println("PASS 2280 texture bounds, balanced portrait RGBA bytes " + 1792 * 1792 * 4 + " -> " + rgba);
      FramePace pace = new FramePace();
      long now = 1;
      pace.sample(now);
      for (int i = 0; i < 50; i++) pace.sample(now += 40_000_000L);
      assert !pace.slow;
      for (int i = 0; i < 25; i++) pace.sample(now += 40_000_000L);
      assert pace.slow;
      for (int i = 0; i < 300; i++) pace.sample(now += 20_000_000L);
      assert pace.slow;
      for (int i = 0; i < 400; i++) pace.sample(now += 10_000_000L);
      assert pace.slow;
      pace.sample(now += 3_000_000_000L);
      for (int i = 0; i < 500; i++) pace.sample(now += 10_000_000L);
      assert !pace.slow;
      System.out.println("PASS automatic slow entry, hysteresis, pause and recovery");
      PhonePlacement p = new PhonePlacement();
      int cases = 0;
      for (int[] screen : new int[][]{{320, 240}, {426, 240}, {640, 360}, {1280, 720}, {360, 640}}) {
         for (int bottom : new int[]{31, 52}) {
            for (int position : new int[]{-100, 0, 100}) {
               for (float size : new float[]{0.6F, 1F, 1.6F}) {
                  for (int orientation = 0; orientation < 4; orientation++) {
                     int width = screen[0], height = screen[1];
                     float w = 0.28F * size, h = PhoneMesh.height(w);
                     float yaw = orientation == 0 ? 16 : 0;
                     float pitch = orientation == 0 ? -7 : 0;
                     float roll = orientation == 0 ? -6 : orientation == 2 ? 90 : 0;
                     p.fit(width, height, bottom, w, h, 0.032F, yaw, pitch, roll, orientation == 0 ? 0 : 1,
                        orientation == 3 ? 55 : 100, -0.36F, -0.12F, -0.66F, position, position);
                     Matrix4f transform = new Matrix4f().translation(p.x, p.y, p.z)
                        .rotateYXZ((float)Math.toRadians(yaw), (float)Math.toRadians(pitch), (float)Math.toRadians(roll));
                     for (int i = 0; i < 8; i++) {
                        Vector3f corner = new Vector3f((i & 1) == 0 ? w/2 : -w/2, (i & 2) == 0 ? h/2 : -h/2,
                           (i & 4) == 0 ? 0.016F : -0.016F).mulPosition(transform);
                        double k = height / (-2 * corner.z * Math.tan(Math.toRadians(35)));
                        double x = width / 2.0 + k * corner.x, y = height / 2.0 - k * corner.y;
                        assert x >= 5.99 && x <= width - 5.99;
                        assert y >= 5.99 && y <= height - bottom + 0.01 : y;
                     }
                     cases++;
                  }
               }
            }
         }
      }
      System.out.println("PASS " + cases + " projected phone placements, hotbar and survival margins");
   }
}
