package dev.phonemod.phone.media;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import dev.phonemod.phone.Ids;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

public final class DynImage {
   private static final AtomicInteger COUNTER = new AtomicInteger();
   public final Identifier id;
   private DynamicTexture tex;
   private int w;
   private int h;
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

   public void set(int[] argb, int width, int height) {
      if (this.tex == null || width != this.w || height != this.h) {
         if (this.tex != null) {
            Minecraft.getInstance().getTextureManager().release(this.id);
         }

         this.tex = this.smooth ? new DynamicTexture(this.id::toString, width, height, false) {
            {
               this.sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
            }
         } : new DynamicTexture(this.id::toString, width, height, false);
         Minecraft.getInstance().getTextureManager().register(this.id, this.tex);
         this.w = width;
         this.h = height;
      }

      NativeImage img = this.tex.getPixels();
      if (img != null) {
         for (int y = 0; y < height; y++) {
            int row = y * width;

            for (int x = 0; x < width; x++) {
               img.setPixel(x, y, argb[row + x]);
            }
         }

         this.tex.upload();
      }
   }

   public void release() {
      if (this.tex != null) {
         Minecraft.getInstance().getTextureManager().release(this.id);
         this.tex = null;
      }
   }
}
