package dev.phonemod.phone.media;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

public final class Images {
   public static final ExecutorService WORKER = Executors.newFixedThreadPool(2, r -> {
      Thread t = new Thread(r, "phone-images");
      t.setDaemon(true);
      t.setPriority(1);
      return t;
   });
   private static final int CACHE_SIZE = 48;
   private static final Map<String, Images.Entry> CACHE = new LinkedHashMap<String, Images.Entry>(16, 0.75F, true) {
      @Override
      protected boolean removeEldestEntry(java.util.Map.Entry<String, Images.Entry> e) {
         if (this.size() > CACHE_SIZE) {
            e.getValue().cancelled = true;
            e.getValue().tex.release();
            return true;
         } else {
            return false;
         }
      }
   };

   private Images() {
   }

   public static BufferedImage decode(byte[] bytes) throws IOException {
      return decode(bytes, Integer.MAX_VALUE);
   }

   public static BufferedImage decode(byte[] bytes, int maxSize) throws IOException {
      if (maxSize <= 0 || bytes == null || bytes.length > MediaLimits.IMAGE_BYTES) throw new IOException("Invalid image size");
      try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
         var readers = ImageIO.getImageReaders(input);
         if (!readers.hasNext()) throw new IOException("Invalid image");
         ImageReader reader = readers.next();
         try {
            reader.setInput(input, true, true);
            int w = reader.getWidth(0);
            int h = reader.getHeight(0);
            if (w < 1 || h < 1 || w > 8192 || h > 8192 || (long)w * h > 16_777_216) {
               throw new IOException("Image too large");
            }
            var params = reader.getDefaultReadParam();
            // Leave headroom for bilinear filtering of fine pixel-art details.
            int step = Math.max(1, Math.max(w, h) / maxSize / 2);
            if (step > 1) params.setSourceSubsampling(step, step, 0, 0);
            return reader.read(0, params);
         } finally {
            reader.dispose();
         }
      }
   }

   public static Images.Pixels pixels(BufferedImage img) {
      int w = img.getWidth();
      int h = img.getHeight();
      int[] px = img.getRGB(0, 0, w, h, null, 0, w);
      return new Images.Pixels(px, w, h);
   }

   public static BufferedImage fromPixels(int[] argb, int w, int h) {
      BufferedImage img = new BufferedImage(w, h, 1);
      img.setRGB(0, 0, w, h, argb, 0, w);
      return img;
   }

   public static BufferedImage fit(BufferedImage src, int max) {
      int w = src.getWidth();
      int h = src.getHeight();
      float s = Math.min(1.0F, (float)max / Math.max(w, h));
      if (s >= 1.0F && src.getType() == 1) {
         return src;
      } else {
         int nw = Math.max(1, Math.round(w * s));
         int nh = Math.max(1, Math.round(h * s));
         BufferedImage out = new BufferedImage(nw, nh, 1);
         Graphics2D g = out.createGraphics();
         g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
         g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
         g.drawImage(src, 0, 0, nw, nh, null);
         g.dispose();
         return out;
      }
   }

   public static byte[] jpeg(BufferedImage img, float quality) throws IOException {
      if (img.getType() != 1) {
         img = fit(img, Integer.MAX_VALUE);
      }

      ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
      ByteArrayOutputStream bos = new ByteArrayOutputStream();

      try (ImageOutputStream ios = ImageIO.createImageOutputStream(bos)) {
         writer.setOutput(ios);
         ImageWriteParam p = writer.getDefaultWriteParam();
         p.setCompressionMode(2);
         p.setCompressionQuality(quality);
         writer.write(null, new IIOImage(img, null, null), p);
      } finally {
         writer.dispose();
      }

      return bos.toByteArray();
   }

   public static DynImage file(Path path, int maxSize) {
      return file(path, maxSize, Video.isVideo(path));
   }

   /** The relay stores both JPEG snaps and video archives with the same extension. */
   public static DynImage rawFile(Path path, int maxSize) { return file(path, maxSize, false); }

   private static DynImage file(Path path, int maxSize, boolean video) {
      String key = path.toString() + "@" + maxSize + (video ? ":video" : ":image");
      Images.Entry e = CACHE.get(key);
      if (e == null) {
         Images.Entry ne = new Images.Entry(new DynImage(path.getFileName().toString(), true));
         CACHE.put(key, ne);
         WORKER.submit(() -> {
            try {
               if (ne.cancelled) return;
               byte[] bytes = video ? Video.poster(path) : MediaLimits.file(path, MediaLimits.IMAGE_BYTES);
               if (ne.cancelled) return;
               Images.Pixels p = pixels(fit(decode(bytes, maxSize), maxSize));
               Minecraft.getInstance().execute(() -> {
                  if (ne.cancelled || CACHE.get(key) != ne) return;
                  ne.tex.set(p.argb(), p.w(), p.h());
                  ne.loading = false;
                  dev.phonemod.phone.Phone.get().dirty();
               });
            } catch (Exception var5) {
               ne.failed = true;
               ne.loading = false;
            }
         });
         return null;
      } else {
         return !e.loading && !e.failed ? e.tex : null;
      }
   }

   public static void forget(Path path) {
      CACHE.entrySet().removeIf(en -> {
         if (en.getKey().startsWith(path.toString() + "@")) {
            en.getValue().cancelled = true;
            en.getValue().tex.release();
            return true;
         } else {
            return false;
         }
      });
   }

   public static Identifier fileId(Path path, int maxSize) {
      DynImage d = file(path, maxSize);
      return d == null ? null : d.id;
   }

   private static final class Entry {
      final DynImage tex;
      volatile boolean cancelled;
      volatile boolean loading = true;
      volatile boolean failed;

      Entry(DynImage t) {
         this.tex = t;
      }
   }

   public record Pixels(int[] argb, int w, int h) {
   }
}
