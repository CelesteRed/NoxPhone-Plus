package dev.phonemod.phone.render;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack.Pose;
import net.minecraft.client.renderer.texture.OverlayTexture;

public final class PhoneBack {
   private static final float WU = 0.12F;
   private static final float WV = 0.5F;

   private PhoneBack() {
   }

   public static void draw(Pose pose, VertexConsumer vc, float w, float h, float zb, int dir, float depth, int caseColor, float outerR, int light) {
      float d = dir;
      int caseC = caseColor | 0xFF000000;
      float inset = w * 0.035F;
      int glass = lighten(PhoneMesh.shade(caseC, 0.96F), 0.06F);
      fan(pose, vc, PhoneMesh.outline(w - 2.0F * inset, h - 2.0F * inset, Math.max(0.001F, outerR - inset), 5), zb + d * 3.0E-4F, glass, light, d);
      float[][] band = PhoneMesh.outline(w - 2.0F * inset, h * 0.18F, 0.001F, 1);

      for (float[] p : band) {
         p[1] += h * 0.33F;
      }

      fan(pose, vc, band, zb + d * 3.5E-4F, lighten(glass, 0.04F), light, d);
      float side = -dir;
      float bs = w * 0.44F;
      float br = w * 0.12F;
      float m = w * 0.07F;
      float cx = side * (w / 2.0F - m - bs / 2.0F);
      float cy = h / 2.0F - m - bs / 2.0F;
      float bumpH = depth * 0.22F;
      int bump = PhoneMesh.shade(caseC, 0.84F);
      int bumpSide = PhoneMesh.shade(caseC, 0.7F);
      float[][] bo = shift(PhoneMesh.outline(bs, bs, br, 5), cx, cy);
      float bz = zb + d * bumpH;
      walls(pose, vc, bo, zb, bz, bumpSide, light, dir);
      fan(pose, vc, bo, bz, bump, light, d);
      fan(pose, vc, shift(PhoneMesh.outline(bs * 0.92F, bs * 0.92F, br * 0.85F, 5), cx, cy), bz + d * 2.0E-4F, lighten(bump, 0.05F), light, d);
      float lr = bs * 0.205F;
      float k = bs * 0.235F;
      float lensH = depth * 0.1F;
      lens(pose, vc, cx + side * k, cy + k, bz, lr, lensH, light, dir);
      lens(pose, vc, cx + side * k, cy - k, bz, lr, lensH, light, dir);
      lens(pose, vc, cx - side * k, cy, bz, lr, lensH, light, dir);
      disc(pose, vc, cx - side * k, cy + k * 1.05F, bz + d * 4.0E-4F, lr * 0.42F, -4672344, light, d);
      disc(pose, vc, cx - side * k, cy + k * 1.05F, bz + d * 6.0E-4F, lr * 0.3F, -725032, light, d);
      disc(pose, vc, cx - side * k, cy - k * 1.05F, bz + d * 4.0E-4F, lr * 0.34F, -15724524, light, d);
      disc(pose, vc, cx, cy + k * 1.25F, bz + d * 4.0E-4F, lr * 0.09F, -14671836, light, d);
      int em = lighten(glass, 0.12F);
      float ey = h * 0.02F;
      disc(pose, vc, 0.0F, ey, zb + d * 5.0E-4F, w * 0.085F, em, light, d);
      disc(pose, vc, 0.0F, ey, zb + d * 6.0E-4F, w * 0.062F, glass, light, d);
      disc(pose, vc, 0.0F, ey, zb + d * 7.0E-4F, w * 0.026F, em, light, d);
      float yb = -h / 2.0F - 4.0E-4F;
      float zc = zb - d * depth / 2.0F;
      int hole = -15987698;
      box(pose, vc, -w * 0.07F, yb, zc - depth * 0.14F, w * 0.07F, yb + 8.0E-4F, zc + depth * 0.14F, hole, light);

      for (int i = 0; i < 5; i++) {
         float hx = w * (0.14F + i * 0.04F);
         float r = depth * 0.08F;
         box(pose, vc, hx - r, yb, zc - r, hx + r, yb + 8.0E-4F, zc + r, hole, light);
         box(pose, vc, -hx - r, yb, zc - r, -hx + r, yb + 8.0E-4F, zc + r, hole, light);
      }
   }

   private static void lens(Pose pose, VertexConsumer vc, float x, float y, float z, float r, float hgt, int light, int dir) {
      float d = dir;
      float[][] ring = shift(PhoneMesh.outline(2.0F * r, 2.0F * r, r, 6), x, y);
      float top = z + d * hgt;
      walls(pose, vc, ring, z, top, -14013906, light, dir);
      fan(pose, vc, ring, top, -11908528, light, d);
      disc(pose, vc, x, y, top + d * 2.0E-4F, r * 0.82F, -16250868, light, d);
      disc(pose, vc, x, y, top + d * 3.0E-4F, r * 0.55F, -15459796, light, d);
      disc(pose, vc, x, y, top + d * 4.0E-4F, r * 0.28F, -16448248, light, d);
      disc(pose, vc, x - dir * r * 0.28F, y + r * 0.3F, top + d * 5.0E-4F, r * 0.13F, -8746840, light, d);
   }

   private static void disc(Pose pose, VertexConsumer vc, float x, float y, float z, float r, int c, int light, float d) {
      fan(pose, vc, shift(PhoneMesh.outline(2.0F * r, 2.0F * r, r, 5), x, y), z, c, light, d);
   }

   private static float[][] shift(float[][] pts, float x, float y) {
      for (float[] p : pts) {
         p[0] += x;
         p[1] += y;
      }

      return pts;
   }

   private static void fan(Pose pose, VertexConsumer vc, float[][] pts, float z, int c, int light, float nz) {
      float mx = 0.0F;
      float my = 0.0F;

      for (float[] p : pts) {
         mx += p[0];
         my += p[1];
      }

      mx /= pts.length;
      my /= pts.length;

      for (int i = 0; i < pts.length; i++) {
         float[] a = pts[i];
         float[] b = pts[(i + 1) % pts.length];
         if (nz < 0.0F) {
            float[] t = a;
            a = b;
            b = t;
         }

         v(pose, vc, mx, my, z, c, light, 0.0F, 0.0F, nz);
         v(pose, vc, a[0], a[1], z, c, light, 0.0F, 0.0F, nz);
         v(pose, vc, b[0], b[1], z, c, light, 0.0F, 0.0F, nz);
         v(pose, vc, b[0], b[1], z, c, light, 0.0F, 0.0F, nz);
      }
   }

   private static void walls(Pose pose, VertexConsumer vc, float[][] pts, float z0, float z1, int c, int light, int dir) {
      for (int i = 0; i < pts.length; i++) {
         float[] a = pts[i];
         float[] b = pts[(i + 1) % pts.length];
         float nx = b[1] - a[1];
         float ny = -(b[0] - a[0]);
         float len = (float)Math.sqrt(nx * nx + ny * ny);
         if (!(len < 1.0E-7F)) {
            nx /= len;
            ny /= len;
            v(pose, vc, a[0], a[1], z0, c, light, nx, ny, 0.0F);
            v(pose, vc, a[0], a[1], z1, c, light, nx, ny, 0.0F);
            v(pose, vc, b[0], b[1], z1, c, light, nx, ny, 0.0F);
            v(pose, vc, b[0], b[1], z0, c, light, nx, ny, 0.0F);
         }
      }
   }

   private static void box(Pose pose, VertexConsumer vc, float x0, float y0, float z0, float x1, float y1, float z1, int c, int light) {
      quad(pose, vc, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, c, light, 0.0F, 0.0F, 1.0F);
      quad(pose, vc, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, c, light, 0.0F, 0.0F, -1.0F);
      quad(pose, vc, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, c, light, -1.0F, 0.0F, 0.0F);
      quad(pose, vc, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, c, light, 1.0F, 0.0F, 0.0F);
      quad(pose, vc, x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0, c, light, 0.0F, 1.0F, 0.0F);
      quad(pose, vc, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, c, light, 0.0F, -1.0F, 0.0F);
   }

   private static void quad(
      Pose pose,
      VertexConsumer vc,
      float ax,
      float ay,
      float az,
      float bx,
      float by,
      float bz,
      float cx,
      float cy,
      float cz,
      float dx,
      float dy,
      float dz,
      int c,
      int light,
      float nx,
      float ny,
      float nz
   ) {
      v(pose, vc, ax, ay, az, c, light, nx, ny, nz);
      v(pose, vc, bx, by, bz, c, light, nx, ny, nz);
      v(pose, vc, cx, cy, cz, c, light, nx, ny, nz);
      v(pose, vc, dx, dy, dz, c, light, nx, ny, nz);
   }

   private static void v(Pose pose, VertexConsumer vc, float x, float y, float z, int c, int light, float nx, float ny, float nz) {
      vc.addVertex(pose, x, y, z).setColor(c).setUv(0.12F, 0.5F).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
   }

   static int lighten(int c, float f) {
      int r = c >> 16 & 0xFF;
      int g = c >> 8 & 0xFF;
      int b = c & 0xFF;
      r += (int)((255 - r) * f);
      g += (int)((255 - g) * f);
      b += (int)((255 - b) * f);
      return 0xFF000000 | r << 16 | g << 8 | b;
   }
}
