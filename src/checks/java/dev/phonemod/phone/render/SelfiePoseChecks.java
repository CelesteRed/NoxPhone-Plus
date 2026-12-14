package dev.phonemod.phone.render;

public class SelfiePoseChecks {
   private static final double FWD = 0.95, DOWN = 0.04;

   public static void run() {
      assert SelfiePose.clampPitch(-90) == -SelfiePose.MAX_UP;
      assert SelfiePose.clampPitch(90) == SelfiePose.MAX_DOWN;
      assert SelfiePose.clampPitch(12.5) == 12.5;

      int cases = 0;
      double offset0 = Double.NaN;
      for (double s : new double[]{0.5, 1.0, 2.0}) {
         for (double side : new double[]{0.0, 0.2, -0.2}) {
            for (double pitch = -SelfiePose.MAX_UP; pitch <= SelfiePose.MAX_DOWN; pitch += 5) {
               double[] cam = SelfiePose.camera(pitch, side, DOWN, FWD, s);
               double[] c = SelfiePose.headCentre(pitch, s);
               double dx = cam[3] - cam[0], dy = cam[4] - cam[1], dz = cam[5] - cam[2];
               double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
               dx /= len; dy /= len; dz /= len;
               if (pitch <= -20) {
                  assert cam[1] > c[1] + 0.25 * s : pitch;
                  assert dy < -0.3 : pitch;
               } else if (pitch >= 20) {
                  assert cam[1] < c[1] - 0.25 * s : pitch;
                  assert dy > 0.3 : pitch;
               } else if (pitch == 0) {
                  assert Math.abs(cam[1] - c[1]) < 0.05 * s;
                  assert Math.abs(dy) < 0.03;
               }
               // the camera keeps facing the player and the head centre stays on (just off) the aim ray
               double hx = c[0] - cam[0], hy = c[1] - cam[1], hz = c[2] - cam[2];
               double along = hx * dx + hy * dy + hz * dz;
               assert along > 0.8 * s;
               double px = hx - along * dx, py = hy - along * dy, pz = hz - along * dz;
               double off = Math.sqrt(px * px + py * py + pz * pz) / s;
               assert off < SelfiePose.AIM_BELOW_CENTRE + 1e-9 : off;
               if (side == 0.0) {
                  if (Double.isNaN(offset0)) offset0 = off;
                  assert Math.abs(off - offset0) < 1e-9 : "face drifts at pitch " + pitch;
               }
               cases++;
            }
         }
      }

      double[] up = armAt(-60, 1), level = armAt(0, 1), down = armAt(40, 1);
      assert up[0] < level[0] && level[0] < down[0] : up[0] + " " + level[0] + " " + down[0];
      double[] upR = armAt(-60, -1), levelR = armAt(0, -1);
      assert upR[0] < levelR[0];
      assert Math.abs(level[1] + levelR[1]) < 1e-9 : "arms are not mirrored";

      int arms = 0;
      for (double hold : new double[]{1, -1}) {
         for (double yaw = -1.2; yaw <= 1.2; yaw += 0.4) {
            for (double pitch = -SelfiePose.MAX_UP; pitch <= SelfiePose.MAX_DOWN; pitch += 10) {
               for (double headY : new double[]{0.0, 4.2}) {
                  double shoulderX = 5 * hold, shoulderY = 2 + headY * 0.75;
                  double[] g = SelfiePose.grip(0, headY, 0, Math.toRadians(pitch), yaw, hold, 0.1 * hold, DOWN, FWD);
                  double[] a = SelfiePose.arm(shoulderX, shoulderY, 0, g);
                  double dx = g[0] - shoulderX, dy = g[1] - shoulderY, dz = g[2];
                  double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
                  double[] v = SelfiePose.rotate(a[0], a[1], 0, 1, 0);
                  assert Math.abs(v[0] - dx / d) < 1e-9 && Math.abs(v[1] - dy / d) < 1e-9 && Math.abs(v[2] - dz / d) < 1e-9;
                  assert Math.abs(a[3] - d) < 1e-9;
                  assert a[2] >= 1 && a[2] <= SelfiePose.MAX_STRETCH;
                  assert a[2] * SelfiePose.ARM_LENGTH >= Math.min(d, SelfiePose.MAX_STRETCH * SelfiePose.ARM_LENGTH) - 1e-9;
                  arms++;
               }
            }
         }
      }
      double[] fwd = SelfiePose.aimArm(0, 0, -1);
      assert Math.abs(fwd[0] + Math.PI / 2) < 1e-12 && Math.abs(fwd[1]) < 1e-12;
      System.out.println("PASS selfie pose: pitch clamp, " + cases + " camera orbits keep the face centred, "
         + arms + " arm reaches round-trip and stretch to the grip");
   }

   private static double[] armAt(double pitch, double hold) {
      double[] g = SelfiePose.grip(0, 0, 0, Math.toRadians(pitch), 0, hold, 0, DOWN, FWD);
      return SelfiePose.arm(5 * hold, 2, 0, g);
   }
}
