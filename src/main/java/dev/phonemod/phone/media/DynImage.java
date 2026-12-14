package dev.phonemod.phone.media;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.phonemod.phone.Ids;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.resources.Identifier;

/** A texture whose pixels we set from code. Only touch it on the render thread. */
public final class DynImage {
   private static final AtomicInteger COUNTER = new AtomicInteger();
   public final Identifier id;
   /** 26.4's texture manager only loads textures through providers: this one points at our texture */
   private final TexHandle handle = new TexHandle();
   private GpuTexture tex;
   private GpuTextureView view;
   private ByteBuffer buf;
   private int w;
   private int h;
   private boolean registered;
   private final boolean smooth;

   public DynImage(String name) {
      this(name, false);
   }

   public DynImage(String name, boolean smooth) {
      this.smooth = smooth;
      this.id = Ids.of("dyn/" + name.toLowerCase().replaceAll("[^a-z0-9_./-]", "_") + "_" + COUNTER.incrementAndGet());
   }

   public int width() {
      return this.w;
   }

   public int height() {
      return this.h;
   }

   public boolean ready() {
      return this.tex != null;
   }

   /** argb pixels, row by row */
   public void set(int[] argb, int width, int height) {
      var device = RenderSystem.getDevice();
      if (this.tex == null || width != this.w || height != this.h) {
         this.closeGpu();
         this.tex = device.createTexture(this.id::toString, GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING,
            GpuFormat.RGBA8_UNORM, width, height, 1, 1);
         this.view = device.createTextureView(this.tex);
         this.handle.view = this.view;
         this.handle.sampler = RenderSystem.getSamplerCache().getClampToEdge(this.smooth ? FilterMode.LINEAR : FilterMode.NEAREST);
         this.buf = ByteBuffer.allocateDirect(width * height * 4).order(ByteOrder.LITTLE_ENDIAN);
         this.w = width;
         this.h = height;
         if (!this.registered) {
            this.handle.register(this.id);
            this.registered = true;
         }
      }

      // RGBA bytes: as a little-endian int that's ABGR
      var ints = this.buf.clear().asIntBuffer();
      int n = width * height;
      for (int i = 0; i < n; i++) {
         int c = argb[i];
         ints.put((c & 0xFF00FF00) | (c >> 16 & 0xFF) | (c & 0xFF) << 16);
      }

      this.buf.position(0).limit(n * 4);
      device.createCommandEncoder().writeToTexture(this.tex, this.buf, 0, 0, 0, 0, width, height);
   }

   private void closeGpu() {
      try {
         if (this.view != null) this.view.close();
      } catch (Throwable ignored) {
      }

      try {
         if (this.tex != null) this.tex.close();
      } catch (Throwable ignored) {
      }

      this.view = null;
      this.tex = null;
   }

   public void release() {
      if (this.registered) {
         TexHandle.release(this.id);
         this.registered = false;
      }

      this.handle.view = null;
      this.closeGpu();
   }
}
