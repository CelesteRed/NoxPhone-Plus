package dev.phonemod.phone.render;

public class SelfiePoseChecks {
   private static final double FWD = 0.95, DOWN = 0.04;
   /** Front camera (side 0) and back-of-focus placement (side ±0.2), as SelfieCam interpolates them. */
   private static final double[] SIDES = {0.0, 0.2, -0.2};
   private static final double[] FOVS = {62.0, 80.0, 96.0};
   private static final double ASPECT = 9.0 / 16.0;

   public static void run() {
      assert SelfiePose.clampPitch(-90) == -SelfiePose.MAX_UP;
      assert SelfiePose.clampPitch(90) == SelfiePose.MAX_DOWN;
      assert SelfiePose.clampPitch(12.5) == 12.5;
      assert SelfiePose.clampFrame(99) == SelfiePose.FRAME_STEPS && SelfiePose.clampFrame(-99) == -SelfiePose.FRAME_STEPS;

      int cases = 0;
      double offset0 = Double.NaN;
      for (double s : new double[]{0.5, 1.0, 2.0}) {
         for (double side : SIDES) {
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

      // arrow framing: the preview is not mirrored, so +x is the right of the preview
      int frames = 0;
      for (double fov : FOVS) {
         for (double side : SIDES) {
            for (double pitch = -SelfiePose.MAX_UP; pitch <= SelfiePose.MAX_DOWN; pitch += 10) {
               SelfiePose.Shot centre = SelfiePose.shot(pitch, side, DOWN, FWD, 1, 0, 0, fov, ASPECT);
               double[] h0 = centre.project(centre.head());
               assert Math.abs(h0[0]) < 0.15 && h0[1] > 0 && h0[1] < 0.15 : h0[0] + " " + h0[1];
               for (int fx = -SelfiePose.FRAME_STEPS; fx <= SelfiePose.FRAME_STEPS; fx++) {
                  for (int fy = -SelfiePose.FRAME_STEPS; fy <= SelfiePose.FRAME_STEPS; fy += 5) {
                     SelfiePose.Shot shot = SelfiePose.shot(pitch, side, DOWN, FWD, 1, fx, fy, fov, ASPECT);
                     // same orientation as the centred shot
                     for (int i = 0; i < 3; i++) {
                        assert Math.abs(shot.dir()[i] - centre.dir()[i]) < 1e-12;
                     }
                     double[] h = shot.project(shot.head());
                     double step = SelfiePose.FRAME_STEP * SelfiePose.frameReach(fov);
                     assert fov > SelfiePose.FRAME_FOV || step == SelfiePose.FRAME_STEP;
                     assert Math.abs(h[0] - h0[0] - fx * step) < 1e-9 : h[0];
                     assert Math.abs(h[1] - h0[1] - fy * step) < 1e-9 : h[1];
                     assert Math.abs(h[0]) <= 0.55 && Math.abs(h[1]) <= 0.6 : "head leaves the frame";
                     frames++;
                  }
               }
               // each arrow moves the head that way, and clamps at the limit
               SelfiePose.Shot right = SelfiePose.shot(pitch, side, DOWN, FWD, 1, 1, 0, fov, ASPECT);
               SelfiePose.Shot up = SelfiePose.shot(pitch, side, DOWN, FWD, 1, 0, 1, fov, ASPECT);
               assert right.project(right.head())[0] > h0[0] && up.project(up.head())[1] > h0[1];
               SelfiePose.Shot past = SelfiePose.shot(pitch, side, DOWN, FWD, 1, 15, -15, fov, ASPECT);
               SelfiePose.Shot edge = SelfiePose.shot(pitch, side, DOWN, FWD, 1, 10, -10, fov, ASPECT);
               assert past.pos()[0] == edge.pos()[0] && past.pos()[1] == edge.pos()[1];
            }
         }
      }

      // the hand ends in the lower middle of the shot, between lens and body, below the face
      int arms = 0;
      double maxStretch = 0;
      double[] armUp = null, armLevel = null, armDown = null;
      for (double hold : new double[]{1, -1}) {
         for (double fov : FOVS) {
            for (double side : SIDES) {
               for (double pitch = -SelfiePose.MAX_UP; pitch <= SelfiePose.MAX_DOWN; pitch += 5) {
                  for (int fx = -SelfiePose.FRAME_STEPS; fx <= SelfiePose.FRAME_STEPS; fx += 5) {
                     for (int fy = -SelfiePose.FRAME_STEPS; fy <= SelfiePose.FRAME_STEPS; fy += 5) {
                        SelfiePose.Shot shot = SelfiePose.shot(pitch, side * hold, DOWN, FWD, 1, fx, fy, fov, ASPECT);
                        double sx = 5 * hold, sy = 2, sz = 0;
                        double[] shoulder = SelfiePose.fromModel(new double[]{sx, sy, sz}, 0, 0, 0, 0);
                        double[] target = SelfiePose.toModel(shot.hand(hold, shoulder), 0, 0, 0, 0);
                        double[] a = SelfiePose.arm(sx, sy, sz, target);
                        double[] end = SelfiePose.fromModel(SelfiePose.handEnd(sx, sy, sz, a), 0, 0, 0, 0);
                        double[] p = shot.project(end);
                        double[] h = shot.project(shot.head());
                        String at = "pitch " + pitch + " frame " + fx + "," + fy + " fov " + fov + " hold " + hold;
                        assert p[2] > 0.12 * shot.depth() && p[2] < 0.9 * shot.depth() : "hand depth " + p[2] + " " + at;
                        assert Math.abs(p[0]) <= 0.3 : "hand x " + p[0] + " " + at;
                        assert p[1] < -0.3 && p[1] > -0.95 : "hand y " + p[1] + " " + at;
                        assert h[1] - p[1] >= 0.45 : "hand on the face " + at;
                        assert end[1] >= -SelfiePose.EYE_ABOVE_NECK || end[2] >= SelfiePose.HAND_CLEAR - 0.01
                           : "hand in the chest " + end[2] + " " + at;
                        double hx = end[0] - shot.head()[0], hy = end[1] - shot.head()[1], hz = end[2] - shot.head()[2];
                        assert Math.sqrt(hx * hx + hy * hy + hz * hz) >= SelfiePose.HEAD_CLEAR - 0.03 : "hand in the head " + at;
                        maxStretch = Math.max(maxStretch, a[2]);
                        if (hold == 1 && side == 0 && fov == 80 && fx == 0 && fy == 0) {
                           if (pitch == -60) armUp = a;
                           if (pitch == 0) armLevel = a;
                           if (pitch == 40) armDown = a;
                        }
                        arms++;
                     }
                  }
               }
            }
         }
      }
      assert armUp[0] < armLevel[0] && armLevel[0] < armDown[0] : "arm is not raised when looking up";

      // arm formula round-trips and the scale reaches the target up to the clamps
      int reaches = 0;
      for (double yaw = -1.2; yaw <= 1.2; yaw += 0.4) {
         for (double tx = -12; tx <= 12; tx += 6) {
            for (double ty = -20; ty <= 14; ty += 8.5) {
               for (double tz = -20; tz <= 8; tz += 7) {
                  double[] m = {tx, ty, tz};
                  double[] back = SelfiePose.toModel(SelfiePose.fromModel(m, 1, 4.2, -2, yaw), 1, 4.2, -2, yaw);
                  assert Math.abs(back[0] - tx) < 1e-9 && Math.abs(back[1] - ty) < 1e-9 && Math.abs(back[2] - tz) < 1e-9;
                  double[] a = SelfiePose.arm(5, 2, 0, m);
                  double dx = tx - 5, dy = ty - 2, dz = tz;
                  double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
                  double[] v = SelfiePose.rotate(a[0], a[1], 0, 1, 0);
                  assert Math.abs(v[0] - dx / d) < 1e-9 && Math.abs(v[1] - dy / d) < 1e-9 && Math.abs(v[2] - dz / d) < 1e-9;
                  double clamped = Math.max(SelfiePose.MIN_STRETCH * SelfiePose.ARM_LENGTH,
                     Math.min(SelfiePose.MAX_STRETCH * SelfiePose.ARM_LENGTH, d));
                  assert Math.abs(a[2] * SelfiePose.ARM_LENGTH - clamped) < 1e-9;
                  reaches++;
               }
            }
         }
      }
      double[] fwd = SelfiePose.aimArm(0, 0, -1);
      assert Math.abs(fwd[0] + Math.PI / 2) < 1e-12 && Math.abs(fwd[1]) < 1e-12;
      System.out.println("PASS selfie pose: " + cases + " camera orbits keep the face centred, " + frames
         + " framings follow the arrows, " + arms + " hands in the lower middle (max stretch "
         + String.format("%.2f", maxStretch) + "), " + reaches + " arm reaches round-trip");
   }
}
