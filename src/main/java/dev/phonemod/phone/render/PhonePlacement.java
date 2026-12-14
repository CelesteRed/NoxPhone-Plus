package dev.phonemod.phone.render;

import org.joml.Matrix4f;

final class PhonePlacement {
   private static final float TAN = (float)Math.tan(Math.toRadians(35));
   private final Matrix4f rotation = new Matrix4f();
   float x, y, z;

   void fit(int width, int height, int bottom, float w, float h, float depth,
            float yaw, float pitch, float roll, float focus, int size,
            float heldX, float heldY, float heldZ, float offsetX, float offsetY) {
      rotation.rotationYXZ((float)Math.toRadians(yaw), (float)Math.toRadians(pitch), (float)Math.toRadians(roll));
      float rx = extent(rotation.m00(), rotation.m10(), rotation.m20(), w, h, depth);
      float ry = extent(rotation.m01(), rotation.m11(), rotation.m21(), w, h, depth);
      float rz = extent(rotation.m02(), rotation.m12(), rotation.m22(), w, h, depth);
      float side = TAN * (width - 12F) / height;
      float top = TAN * (height - 12F) / height;
      float base = TAN * (height - 2F * bottom) / height;
      float minDistance = Math.max(rx / side, 2 * ry / (top + base));
      float near = Math.max(minDistance, (-heldZ - rz) * (1 - focus) + minDistance * 100F / size * focus);
      float xRange = Math.max(0, side * near - rx);
      float yRange = Math.max(0, (top + base) * near * 0.5F - ry);
      float mid = (top - base) * near * 0.5F;
      x = shift(heldX * (1 - focus), xRange, offsetX);
      y = mid + shift((heldY - mid) * (1 - focus), yRange, -offsetY);
      z = -near - rz;
   }

   private static float extent(float a, float b, float c, float w, float h, float d) {
      return (Math.abs(a) * w + Math.abs(b) * h + Math.abs(c) * d) / 2;
   }

   private static float shift(float value, float range, float percent) {
      float base = Math.clamp(value, -range, range);
      float target = percent < 0 ? -range : range;
      return base + (target - base) * Math.abs(percent) / 100F;
   }
}
