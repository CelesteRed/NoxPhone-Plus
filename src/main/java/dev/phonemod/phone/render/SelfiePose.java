package dev.phonemod.phone.render;

/**
 * Pure selfie geometry: where the front camera sits for a given head pitch, and how the holding arm reaches it.
 *
 * <p>Camera space is the player's yaw-aligned local frame in blocks: x = player's left, y = world up,
 * z = horizontal forward, origin at the eye. Model space is vanilla's unscaled humanoid model space in pixels:
 * x = player's left, y = down, z = backward (forward is -z); a part rotates vectors by Ry(yRot)·Rx(xRot).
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
   /** The hand grips the phone this far below the lens (head frame), in blocks. */
   public static final double GRIP_BELOW = 0.3;
   /** The grip sits this far toward the holding side of the lens, in blocks. */
   public static final double GRIP_SIDE = 0.08;
   /** Model pixels per block: the player model is drawn at 15/16. */
   public static final double PX = 16.0 / 0.9375;
   /** Arm box length from the shoulder pivot to the end of the hand, in pixels. */
   public static final double ARM_LENGTH = 10.0;
   /** Largest arm stretch. */
   public static final double MAX_STRETCH = 3.0;

   private SelfiePose() {
   }

   public static double clampPitch(double pitch) {
      return Math.max(-MAX_UP, Math.min(MAX_DOWN, pitch));
   }

   /** Head-box centre relative to the eye in camera space, for a head pitched by {@code pitch} degrees. */
   public static double[] headCentre(double pitch, double s) {
      double pr = Math.toRadians(pitch);
      return new double[]{0.0, (-EYE_ABOVE_NECK + CENTRE_ABOVE_NECK * Math.cos(pr)) * s, CENTRE_ABOVE_NECK * Math.sin(pr) * s};
   }

   /**
    * Front camera placement in camera space relative to the eye.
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

   /** Rotates {@code v} like a model part: Ry(yRot)·Rx(xRot)·v. */
   public static double[] rotate(double xRot, double yRot, double x, double y, double z) {
      double cx = Math.cos(xRot), sx = Math.sin(xRot);
      double y1 = y * cx - z * sx, z1 = y * sx + z * cx;
      double cy = Math.cos(yRot), sy = Math.sin(yRot);
      return new double[]{x * cy + z1 * sy, y1, -x * sy + z1 * cy};
   }

   /**
    * Model-space point (pixels) where the hand holds the phone.
    *
    * @param hold +1 when the phone is in the left hand, -1 for the right
    */
   public static double[] grip(double headX, double headY, double headZ, double headXRot, double headYRot,
                               double hold, double side, double down, double fwd) {
      double lx = (side + hold * GRIP_SIDE) * PX;
      double ly = -CENTRE_ABOVE_NECK * PX + (down + GRIP_BELOW) * PX;
      double lz = -fwd * PX;
      double[] r = rotate(headXRot, headYRot, lx, ly, lz);
      return new double[]{headX + r[0], headY + r[1], headZ + r[2]};
   }

   /** Rotation that turns a hanging arm (+y) toward the unit direction {@code d}: {xRot, yRot}. */
   public static double[] aimArm(double dx, double dy, double dz) {
      return new double[]{-Math.acos(Math.max(-1.0, Math.min(1.0, dy))), Math.atan2(-dx, -dz)};
   }

   /**
    * Arm pose reaching from the shoulder pivot to the grip.
    *
    * @return {xRot, yRot, yScale, distance in pixels}
    */
   public static double[] arm(double shoulderX, double shoulderY, double shoulderZ, double[] grip) {
      double dx = grip[0] - shoulderX, dy = grip[1] - shoulderY, dz = grip[2] - shoulderZ;
      double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
      if (dist < 1.0E-6) {
         return new double[]{0.0, 0.0, 1.0, dist};
      }
      double[] rot = aimArm(dx / dist, dy / dist, dz / dist);
      double scale = Math.max(1.0, Math.min(MAX_STRETCH, dist / ARM_LENGTH));
      return new double[]{rot[0], rot[1], scale, dist};
   }
}
