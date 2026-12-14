package dev.phonemod.phone.render;

/**
 * Pure selfie geometry: where the front camera sits for a given head pitch and framing, and how the holding arm
 * reaches into the shot.
 *
 * <p>Camera space is the player's yaw-aligned local frame in blocks: x = player's left, y = world up,
 * z = horizontal forward, origin at the eye (right-handed). Model space is vanilla's unscaled humanoid model space
 * in pixels: x = player's left, y = down, z = backward (forward is -z); a part rotates vectors by Ry(yRot)·Rx(xRot).
 *
 * <p>Image coordinates are normalised to the visible preview: x = +1 at the right edge, y = +1 at the top edge.
 * The preview is not mirrored, so the right of the image is the camera's right, which is the player's left.
 */
public final class SelfiePose {
   /** Steepest upward look the selfie follows (Minecraft pitch is negative when looking up). */
   public static final double MAX_UP = 75.0;
   /** Steepest downward look the selfie follows. */
   public static final double MAX_DOWN = 55.0;
   /** Eye height above the neck joint the head pivots on, in blocks at scale 1. */
   public static final double EYE_ABOVE_NECK = 0.214;
   /** Head-box centre above the neck joint, in blocks at scale 1. */
   public static final double CENTRE_ABOVE_NECK = 0.234;
   /** The lens aims this far below the head centre (head frame), which frames the face slightly high. */
   public static final double AIM_BELOW_CENTRE = 0.06;
   /** Model pixels per block: the player model is drawn at 15/16. */
   public static final double PX = 16.0 / 0.9375;
   /** Arm box length from the shoulder pivot to the end of the hand, in pixels. */
   public static final double ARM_LENGTH = 10.0;
   /** Arm scale limits: the hand end lands on its target unless that needs more than this. */
   public static final double MIN_STRETCH = 0.6;
   public static final double MAX_STRETCH = 2.5;

   /** Framing steps per side (arrow presses from the centre to the limit). */
   public static final int FRAME_STEPS = 10;
   /** How far one framing step moves the head, as a fraction of the preview's half-width / half-height. */
   public static final double FRAME_STEP = 0.04;
   /** Widest vertical FOV that gets full framing steps; wider lenses move the phone the same distance. */
   public static final double FRAME_FOV = 80.0;
   /** Narrowest preview the framing is sized for (portrait 9:16); wider crops simply move less of their width. */
   public static final double VIEW_ASPECT = 9.0 / 16.0;

   /**
    * Hand end depth in front of the lens, as a fraction of the lens-to-head distance (between lens and body): the
    * preferred depth, and the range searched for the depth where an unstretched arm reaches.
    */
   public static final double HAND_DEPTH = 0.6;
   public static final double HAND_NEAR = 0.15;
   public static final double HAND_FAR = 0.8;
   /** Below the neck the hand stays at least this far in front of the eye (blocks), clear of the chest even with the body turned. */
   public static final double HAND_CLEAR = 0.25;
   /** The hand stays at least this far from the head centre (blocks at scale 1). */
   public static final double HEAD_CLEAR = 0.4;
   /** Hand end height in the image (lower half). */
   public static final double HAND_Y = -0.6;
   /** The hand stays at least this far below the head centre in the image. */
   public static final double HAND_BELOW_FACE = 0.5;
   /** Highest the hand is lifted in the image when a lower hand would run into the body. */
   public static final double HAND_TOP = -0.35;
   /** Lowest the hand goes in the image. */
   public static final double HAND_LOW = -0.85;
   /** Hand end offset toward the holding side of the image. */
   public static final double HAND_X = 0.1;

   private SelfiePose() {
   }

   public static double clampPitch(double pitch) {
      return Math.max(-MAX_UP, Math.min(MAX_DOWN, pitch));
   }

   public static int clampFrame(int step) {
      return Math.max(-FRAME_STEPS, Math.min(FRAME_STEPS, step));
   }

   /** Head-box centre relative to the eye in camera space, for a head pitched by {@code pitch} degrees. */
   public static double[] headCentre(double pitch, double s) {
      double pr = Math.toRadians(pitch);
      return new double[]{0.0, (-EYE_ABOVE_NECK + CENTRE_ABOVE_NECK * Math.cos(pr)) * s, CENTRE_ABOVE_NECK * Math.sin(pr) * s};
   }

   /**
    * Centred front camera placement in camera space relative to the eye.
    *
    * @param pitch head pitch in degrees (already clamped)
    * @param side  signed lens offset toward the player's left, blocks at scale 1
    * @param down  lens offset below the head centre along the head's up axis
    * @param fwd   lens offset in front of the head centre along the view direction
    * @return {posX, posY, posZ, targetX, targetY, targetZ}
    */
   public static double[] camera(double pitch, double side, double down, double fwd, double s) {
      double pr = Math.toRadians(pitch);
      // view direction and head up axis, both in the (y, z) plane
      double fy = -Math.sin(pr), fz = Math.cos(pr);
      double uy = Math.cos(pr), uz = Math.sin(pr);
      double[] c = headCentre(pitch, s);
      return new double[]{
         c[0] + side * s,
         c[1] + (fy * fwd - uy * down) * s,
         c[2] + (fz * fwd - uz * down) * s,
         c[0],
         c[1] - uy * AIM_BELOW_CENTRE * s,
         c[2] - uz * AIM_BELOW_CENTRE * s
      };
   }

   /**
    * Front camera shot with framing: the centred placement translated in its own image plane, so the head moves
    * {@code frameX/frameY} steps right/up in the preview while the orientation stays parallel to the centred one.
    *
    * @param vfov   vertical field of view of the pass, degrees
    * @param aspect width / height of the rendered image (the visible preview is assumed no wider than this and
    *               no narrower than {@link #VIEW_ASPECT})
    */
   public static Shot shot(double pitch, double side, double down, double fwd, double s, int frameX, int frameY,
                           double vfov, double aspect) {
      double[] c = camera(pitch, side, down, fwd, s);
      double[] dir = norm(c[3] - c[0], c[4] - c[1], c[5] - c[2]);
      double[] right = norm(-dir[2], 0.0, dir[0]);
      double[] up = cross(right, dir);
      double tanV = Math.tan(Math.toRadians(vfov) / 2.0);
      double tanH = tanV * Math.min(aspect, VIEW_ASPECT);
      double[] head = headCentre(pitch, s);
      double depth = (head[0] - c[0]) * dir[0] + (head[1] - c[1]) * dir[1] + (head[2] - c[2]) * dir[2];
      // the head moves opposite to the lens in the image
      // a wide lens moves the phone as far as the normal one does (less of the frame), so it stays clear of the body
      double reach = frameReach(vfov);
      double tx = -clampFrame(frameX) * FRAME_STEP * reach * depth * tanH;
      double ty = -clampFrame(frameY) * FRAME_STEP * reach * depth * tanV;
      double[] t = {right[0] * tx + up[0] * ty, right[1] * tx + up[1] * ty, right[2] * tx + up[2] * ty};
      return new Shot(
         new double[]{c[0] + t[0], c[1] + t[1], c[2] + t[2]},
         new double[]{c[3] + t[0], c[4] + t[1], c[5] + t[2]},
         dir, right, up, tanV, tanH, head, depth
      );
   }

   /** Fraction of a full step the head moves in the image at this vertical FOV (1 up to {@link #FRAME_FOV}). */
   public static double frameReach(double vfov) {
      return Math.min(1.0, Math.tan(Math.toRadians(FRAME_FOV) / 2.0) / Math.tan(Math.toRadians(vfov) / 2.0));
   }

   /** A placed camera in camera space. {@code depth} is the lens-to-head-centre distance along {@code dir}. */
   public record Shot(double[] pos, double[] target, double[] dir, double[] right, double[] up,
                      double tanV, double tanH, double[] head, double depth) {
      /** Image position of a camera-space point: {x, y, depth}. */
      public double[] project(double[] p) {
         double rx = p[0] - pos[0], ry = p[1] - pos[1], rz = p[2] - pos[2];
         double z = rx * dir[0] + ry * dir[1] + rz * dir[2];
         double x = rx * right[0] + ry * right[1] + rz * right[2];
         double y = rx * up[0] + ry * up[1] + rz * up[2];
         return new double[]{x / (z * tanH), y / (z * tanV), z};
      }

      /** Camera-space point seen at image position (x, y) and the given depth. */
      public double[] point(double x, double y, double z) {
         double a = x * z * tanH, b = y * z * tanV;
         return new double[]{
            pos[0] + dir[0] * z + right[0] * a + up[0] * b,
            pos[1] + dir[1] * z + right[1] * a + up[1] * b,
            pos[2] + dir[2] * z + right[2] * a + up[2] * b
         };
      }

      /**
       * Where the holding hand should end, in camera space: lower-middle of the image, between lens and body,
       * kept clear below the face, at the depth where the arm from {@code shoulder} reaches without stretching
       * when there is one.
       *
       * @param hold     +1 when the phone is in the left hand, -1 for the right
       * @param shoulder the arm's pivot in camera space (blocks at scale 1)
       */
      public double[] hand(double hold, double[] shoulder) {
         double headY = project(head)[1];
         double y = Math.max(HAND_LOW, Math.min(HAND_Y, headY - HAND_BELOW_FACE));
         // the player's left is the image's right
         double x = HAND_X * hold;
         double reach = ARM_LENGTH / PX;
         double[] best = null;
         double score = Double.MAX_VALUE;
         // lift the hand toward the middle only when the lower ray runs into the body
         for (double yy = y; yy <= HAND_TOP + 1.0E-9 || best == null; yy += 0.05) {
            for (int i = 0; i <= 64; i++) {
               double z = depth * (HAND_NEAR + (HAND_FAR - HAND_NEAR) * i / 64.0);
               double[] p = point(x, yy, z);
               double dx = p[0] - shoulder[0], dy = p[1] - shoulder[1], dz = p[2] - shoulder[2];
               double sc = Math.abs(Math.sqrt(dx * dx + dy * dy + dz * dz) - reach) + 0.02 * Math.abs(z - HAND_DEPTH * depth);
               // keep clear of the chest and the head
               double chest = p[1] < -EYE_ABOVE_NECK ? HAND_CLEAR - p[2] : 0.0;
               double hx = p[0] - head[0], hy = p[1] - head[1], hz = p[2] - head[2];
               double face = HEAD_CLEAR - Math.sqrt(hx * hx + hy * hy + hz * hz);
               double clash = Math.max(chest, face);
               if (clash > 0.0) {
                  sc += 1.0 + 10.0 * clash;
               }
               if (sc < score) {
                  score = sc;
                  best = p;
               }
            }
            if (score < 1.0) {
               break;
            }
         }

         return best;
      }
   }

   /**
    * Camera-space point (blocks at scale 1, relative to the eye) to model space (pixels), given the head part's
    * pivot (the neck) and its yaw relative to the body.
    */
   public static double[] toModel(double[] p, double headX, double headY, double headZ, double headYRot) {
      double[] r = rotate(0.0, headYRot, p[0] * PX, -(p[1] + EYE_ABOVE_NECK) * PX, -p[2] * PX);
      return new double[]{headX + r[0], headY + r[1], headZ + r[2]};
   }

   /** Model-space point (pixels) back to camera space (blocks at scale 1, relative to the eye). */
   public static double[] fromModel(double[] m, double headX, double headY, double headZ, double headYRot) {
      double[] r = rotate(0.0, -headYRot, m[0] - headX, m[1] - headY, m[2] - headZ);
      return new double[]{r[0] / PX, -r[1] / PX - EYE_ABOVE_NECK, -r[2] / PX};
   }

   /** Rotates {@code v} like a model part: Ry(yRot)·Rx(xRot)·v. */
   public static double[] rotate(double xRot, double yRot, double x, double y, double z) {
      double cx = Math.cos(xRot), sx = Math.sin(xRot);
      double y1 = y * cx - z * sx, z1 = y * sx + z * cx;
      double cy = Math.cos(yRot), sy = Math.sin(yRot);
      return new double[]{x * cy + z1 * sy, y1, -x * sy + z1 * cy};
   }

   /** Rotation that turns a hanging arm (+y) toward the unit direction {@code d}: {xRot, yRot}. */
   public static double[] aimArm(double dx, double dy, double dz) {
      return new double[]{-Math.acos(Math.max(-1.0, Math.min(1.0, dy))), Math.atan2(-dx, -dz)};
   }

   /**
    * Arm pose reaching from the shoulder pivot toward {@code target} (model pixels).
    *
    * @return {xRot, yRot, yScale, distance in pixels}
    */
   public static double[] arm(double shoulderX, double shoulderY, double shoulderZ, double[] target) {
      double dx = target[0] - shoulderX, dy = target[1] - shoulderY, dz = target[2] - shoulderZ;
      double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
      if (dist < 1.0E-6) {
         return new double[]{0.0, 0.0, 1.0, dist};
      }
      double[] rot = aimArm(dx / dist, dy / dist, dz / dist);
      double scale = Math.max(MIN_STRETCH, Math.min(MAX_STRETCH, dist / ARM_LENGTH));
      return new double[]{rot[0], rot[1], scale, dist};
   }

   /** Model-space end of the hand for an arm pose from {@link #arm}. */
   public static double[] handEnd(double shoulderX, double shoulderY, double shoulderZ, double[] pose) {
      double[] v = rotate(pose[0], pose[1], 0.0, ARM_LENGTH * pose[2], 0.0);
      return new double[]{shoulderX + v[0], shoulderY + v[1], shoulderZ + v[2]};
   }

   private static double[] norm(double x, double y, double z) {
      double l = Math.sqrt(x * x + y * y + z * z);
      return new double[]{x / l, y / l, z / l};
   }

   private static double[] cross(double[] a, double[] b) {
      return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
   }
}
