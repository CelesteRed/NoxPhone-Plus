package dev.phonemod.phone.map;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

public final class Exploration {
   private static final ExecutorService IO = Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon().name("phone-map").factory());
   private final LinkedHashMap<Long, int[]> tiles = new LinkedHashMap<>();
   private final Path file;
   private static final int LIMIT = 64;

   private final Path legacy;

   private Exploration(Path file, Path legacy) {
      this.file = file;
      this.legacy = legacy;
   }

   static Exploration session() { return new Exploration(null, null); }

   public void overview(int[] out, int left, int top, int stride) {
      java.util.Arrays.fill(out, TerrainMap.UNKNOWN);
      for (var entry : tiles.entrySet()) {
         long key = entry.getKey();
         int x0 = ((int)(key >> 32) * 64 - left) / stride;
         int z0 = ((int)key * 64 - top) / stride;
         int end = Math.min(192, x0 + 64 / stride);
         if (end <= 0 || x0 >= 192) continue;
         int[] tile = entry.getValue();
         for (int z = Math.max(0, z0); z < Math.min(192, z0 + 64 / stride); z++) {
            for (int x = Math.max(0, x0); x < end; x++) {
               int color = tile[((z - z0) * 64 + x - x0) * stride];
               if (color != 0) out[z * 192 + x] = color;
            }
         }
      }
   }

   private static Path path(Path dir, String key) {
      return dir.resolve(UUID.nameUUIDFromBytes(key.getBytes(java.nio.charset.StandardCharsets.UTF_8)) + ".map");
   }

   public static CompletableFuture<Exploration> open(Path dir, String scope) {
      return open(dir, scope, null);
   }

   public static CompletableFuture<Exploration> open(Path dir, String scope, Path save) {
      return CompletableFuture.supplyAsync(() -> {
         String keyPrefix = scope;
         if (save != null) {
            try {
               keyPrefix += "|" + Files.getAttribute(save, "creationTime");
            } catch (IOException | UnsupportedOperationException e) {
               throw new CompletionException(e);
            }
         }
         Path file = path(dir, keyPrefix);
         Exploration cache = new Exploration(file, path(dir, scope));
         if (Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            try (var in = new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))) {
               int count = in.readInt();
               if (count < 0 || count > LIMIT) return cache;
               for (int i = 0; i < count; i++) {
                  long key = in.readLong();
                  int[] tile = new int[4096];
                  for (int j = 0; j < tile.length; j++) tile[j] = in.readInt();
                  cache.tiles.put(key, tile);
               }
            } catch (IOException e) {
               cache.tiles.clear();
            }
         }
         return cache;
      }, IO);
   }

   public void copy(int[] pixels, int left, int top, boolean save) {
      for (int z = top; z < top + 192; z = (z | 63) + 1) {
         for (int x = left; x < left + 192; x = (x | 63) + 1) {
            long key = (long)(x >> 6) << 32 | (z >> 6) & 0xffffffffL;
            int[] tile = tiles.get(key);
            if (tile == null && !save) continue;
            boolean changed = false;
            int endZ = Math.min(top + 192, (z | 63) + 1), endX = Math.min(left + 192, (x | 63) + 1);
            for (int j = z; j < endZ; j++) {
               for (int i = x; i < endX; i++) {
                  int p = (j - top) * 192 + i - left, t = (j & 63) * 64 + (i & 63);
                  if (save && pixels[p] != TerrainMap.UNKNOWN) {
                     if (tile == null) tile = new int[4096];
                     tile[t] = pixels[p];
                     changed = true;
                  } else if (!save && pixels[p] == TerrainMap.UNKNOWN && tile[t] != 0) {
                     pixels[p] = tile[t];
                  }
               }
            }
            if (changed) {
               tiles.putLast(key, tile);
               if (tiles.size() > LIMIT) tiles.pollFirstEntry();
            }
         }
      }
   }

   public CompletableFuture<Void> finish(boolean erase) {
      return CompletableFuture.runAsync(() -> {
         try {
            if (erase) {
               Files.deleteIfExists(file);
               if (!legacy.equals(file)) Files.deleteIfExists(legacy);
               return;
            }
            Path dir = Files.createDirectories(file.getParent());
            try (var files = Files.list(dir)) {
               var old = files.filter(p -> !p.equals(file) && p.getFileName().toString().matches("[0-9a-f-]{36}\\.map"))
                  .sorted(Comparator.comparingLong(p -> p.toFile().lastModified())).toList();
               for (int i = 0; i <= old.size() - 16; i++) Files.deleteIfExists(old.get(i));
            }
            Path tmp = Files.createTempFile(dir, "tiles", ".tmp");
            try {
               try (var out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(tmp)))) {
                  out.writeInt(tiles.size());
                  for (var entry : tiles.entrySet()) {
                     out.writeLong(entry.getKey());
                     for (int color : entry.getValue()) out.writeInt(color);
                  }
               }
               Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            } finally {
               Files.deleteIfExists(tmp);
            }
         } catch (IOException e) {
            throw new UncheckedIOException(e);
         }
      }, IO);
   }
}
