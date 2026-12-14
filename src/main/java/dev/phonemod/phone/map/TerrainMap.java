package dev.phonemod.phone.map;

import dev.phonemod.phone.media.DynImage;
import dev.phonemod.phone.ui.G;
import java.util.Arrays;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;

public final class TerrainMap {
   public interface Tiles {
      void request(ClientLevel level, int chunkX, int chunkZ, java.util.function.Consumer<int[]> callback);
   }

   public static volatile Tiles tiles;
   private final DynImage overlay = new DynImage("jm_tile");
   private long pendingUntil, retryAt;
   private int generation, tileX, tileZ;

   public String tileLabel() {
      if (pendingUntil != 0) return "Loading";
      return overlay.ready() ? "Hide tile" : "JM tile";
   }

   public void toggleTile(ClientLevel level) {
      if (overlay.ready()) {
         overlay.release();
         return;
      }
      var mc = net.minecraft.client.Minecraft.getInstance();
      long now = System.nanoTime();
      if (tiles == null || level != mc.level || mc.getSingleplayerServer() == null || level.dimension() != Level.OVERWORLD
         || pendingUntil != 0 || now < retryAt) return;
      tileX = ((int)Math.floor(x) >> 4) - 6;
      tileZ = ((int)Math.floor(z) >> 4) - 6;
      int token = ++generation;
      pendingUntil = now + 8_000_000_000L;
      retryAt = now + 3_000_000_000L;
      try {
         tiles.request(level, tileX, tileZ, data -> mc.execute(() -> {
            if (generation != token || pendingUntil == 0 || mc.level != level) return;
            pendingUntil = 0;
            if (data != null && data.length == SIZE * SIZE) overlay.set(data, SIZE, SIZE);
            dev.phonemod.phone.Phone.get().dirty();
         }));
      } catch (RuntimeException | LinkageError e) {
         pendingUntil = 0;
      }
   }

   public record Marker(String name, int x, int y, int z) {}
   public static java.util.function.Function<ClientLevel, java.util.List<Marker>> markers;

   public interface Provider {
      int color(ClientLevel level, int x, int z);
      default void endBatch() {}
   }

   private java.util.concurrent.CompletableFuture<Exploration> loading;
   private Exploration cache;

   public boolean remembering() { return loading != null; }

   public void remember(java.nio.file.Path dir, String scope, java.nio.file.Path save) {
      loading = Exploration.open(dir, scope, save);
   }

   public void forget() {
      finish(true);
      Arrays.fill(pixels, UNKNOWN);
      delay = row = 0;
      dirty = true;
   }

   private void finish(boolean erase) {
      session = null;
      if (loading == null) return;
      int[] snapshot = pixels.clone();
      int x0 = left, z0 = top;
      loading.thenCompose(store -> {
         if (!erase) store.copy(snapshot, x0, z0, true);
         return store.finish(erase);
      }).exceptionally(error -> {
         System.err.println("[phone] Local terrain cache update failed");
         return null;
      });
      loading = null;
      cache = null;
   }

   private static final int SIZE = 192;
   public static final int UNKNOWN = 0xff24313c;
   private final int[] pixels = new int[SIZE * SIZE];
   private final DynImage image = new DynImage("terrain");
   private final Provider source;
   private int left, top, row, delay;
   private boolean dirty;
   public double x, z;
   public float scale = 3;
   private int[] overview;
   private Exploration session;

   public boolean loadingTiles() { return loading != null && cache == null; }

   public TerrainMap(Provider source) {
      this.source = source;
      Arrays.fill(pixels, UNKNOWN);
   }

   public static final class Surface implements Provider {
      private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

      private net.minecraft.world.level.chunk.ChunkAccess chunk;
      private int chunkX = Integer.MIN_VALUE, chunkZ;
      private int lookups;

      public void endBatch() {
         chunk = null;
         chunkX = Integer.MIN_VALUE;
      }

      public int color(ClientLevel level, int x, int z) {
         if (level.dimension() == Level.NETHER) return UNKNOWN;
         if (chunkX != x >> 4 || chunkZ != z >> 4) {
            chunkX = x >> 4;
            chunkZ = z >> 4;
            chunk = level.getChunk(chunkX, chunkZ, ChunkStatus.FULL, false);
            lookups++;
         }
         if (chunk == null) return UNKNOWN;
         int y = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x & 15, z & 15);
         if (y < level.getMinY()) return UNKNOWN;
         pos.set(x, y, z);
         var state = chunk.getBlockState(pos);
         MapColor color = state.getMapColor(level, pos);
         if (color == MapColor.NONE) return UNKNOWN;
         int slope = (z & 15) == 0 ? 0 : y - chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x & 15, (z - 1) & 15);
         int west = (x & 15) == 0 ? 0 : y - chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, (x - 1) & 15, z & 15);
         int light = Math.clamp(224 + Math.clamp(slope, -3, 2) * 13 + Math.clamp(west, -2, 2) * 7, 166, 255);
         int c = color.col;
         if (color == MapColor.WATER) {
            c = net.minecraft.client.renderer.BiomeColors.getAverageWaterColor(level, pos);
            light = 245;
            for (int depth = 1; depth <= 4 && y - depth >= level.getMinY(); depth++) {
               pos.setY(y - depth);
               if (chunk.getBlockState(pos).getFluidState().isEmpty()) break;
               light -= 16;
            }
         } else if (color == MapColor.GRASS) {
            c = net.minecraft.client.renderer.BiomeColors.getAverageGrassColor(level, pos);
         } else if (state.is(net.minecraft.tags.BlockTags.LEAVES)) {
            c = net.minecraft.client.renderer.BiomeColors.getAverageFoliageColor(level, pos);
            light -= 15;
         }
         return 0xff000000 | ((c >> 16 & 255) * light / 255 << 16)
            | ((c >> 8 & 255) * light / 255 << 8) | (c & 255) * light / 255;
      }
   }

   public void center(double x, double z) {
      this.x = Math.clamp(x, -30000000, 30000000);
      this.z = Math.clamp(z, -30000000, 30000000);
   }

   public void zoom(int delta, double dx, double dy) {
      float next = scale;
      for (int i = 0; i < Math.min(10L, Math.abs((long)delta)); i++) {
         if (delta < 0) next = next <= 2 ? Math.max(0.25F, next / 2) : next - 1;
         else next = next < 2 ? next * 2 : Math.min(8, next + 1);
      }
      if (scale == next) return;
      if (scale < 2 || next < 2) dirty = true;
      center(x + dx / scale - dx / next, z + dy / scale - dy / next);
      scale = next;
   }

   public void tick(ClientLevel level) {
      if (pendingUntil != 0 && System.nanoTime() >= pendingUntil) pendingUntil = 0;
      int nx = (int)Math.floor(x) - SIZE / 2, nz = (int)Math.floor(z) - SIZE / 2;
      if (loading != null && loading.isCompletedExceptionally()) loading = null;
      boolean restore = cache == null && loading != null && (cache = loading.getNow(null)) != null;
      if (nx != left || nz != top) {
         if (cache != null) cache.copy(pixels, left, top, true);
         else if (session != null) session.copy(pixels, left, top, true);
         restore = true;
         int dx = nx - left, dz = nz - top;
         int width = SIZE - Math.abs(dx);
         for (int i = 0; i < SIZE; i++) {
            int r = dz < 0 ? SIZE - 1 - i : i;
            int dest = r * SIZE;
            if (width <= 0 || r + dz < 0 || r + dz >= SIZE) {
               Arrays.fill(pixels, dest, dest + SIZE, UNKNOWN);
            } else {
               System.arraycopy(pixels, (r + dz) * SIZE + Math.max(0, dx), pixels, dest + Math.max(0, -dx), width);
               if (dx > 0) Arrays.fill(pixels, dest + width, dest + SIZE, UNKNOWN);
               if (dx < 0) Arrays.fill(pixels, dest, dest - dx, UNKNOWN);
            }
         }
         left = nx;
         top = nz;
         delay = 0;
         dirty = true;
      }
      if (restore && cache != null) {
         cache.copy(pixels, left, top, false);
         dirty = true;
      }
      if (level != null && level.dimension() == Level.NETHER) {
         var player = net.minecraft.client.Minecraft.getInstance().player;
         if (player == null) return;
         if (player.onGround()) observe(level, player.getOnPos());
         if (net.minecraft.client.Minecraft.getInstance().hitResult instanceof net.minecraft.world.phys.BlockHitResult hit
            && hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK
            && hit.getDirection() == net.minecraft.core.Direction.UP
            && hit.getLocation().distanceToSqr(player.getEyePosition()) <= player.blockInteractionRange() * player.blockInteractionRange())
            observe(level, hit.getBlockPos());
         return;
      }
      sample(level);
   }

   private void observe(ClientLevel level, BlockPos foot) {
      int col = foot.getX() - left, r = foot.getZ() - top;
      if (col < 0 || col >= SIZE || r < 0 || r >= SIZE || !level.hasChunkAt(foot)) return;
      MapColor ground = level.getBlockState(foot).getMapColor(level, foot);
      int i = r * SIZE + col;
      if (ground != MapColor.NONE && pixels[i] != (0xff000000 | ground.col)) {
         pixels[i] = 0xff000000 | ground.col;
         dirty = true;
      }
   }

   private void sample(ClientLevel level) {
      if (delay > 0) {
         delay--;
         return;
      }
      for (int end = row + 8; row < end; row++) {
         int r = SIZE / 2 + (row % 2 == 0 ? row / 2 : -1 - row / 2);
         for (int col = 0; col < SIZE; col++) {
            int index = r * SIZE + col;
            int color = source.color(level, left + col, top + r);
            if ((cache == null || color != UNKNOWN) && pixels[index] != color) {
               pixels[index] = color;
               dirty = true;
            }
         }
      }
      source.endBatch();
      if (row == SIZE) {
         row = 0;
         delay = 40;
      }
   }

   public boolean needsUpload() {
      return dirty;
   }

   public int chunkLookups() {
      return source instanceof Surface surface ? surface.lookups : 0;
   }

   public int colorAt(int blockX, int blockZ) {
      int col = blockX - left, r = blockZ - top;
      return col < 0 || col >= SIZE || r < 0 || r >= SIZE ? UNKNOWN : pixels[r * SIZE + col];
   }

   public void draw(G g, int cx, int cy) {
      int stride = scale < 2 ? (int)(2 / scale) : 1;
      int ox = stride == 1 ? left : (Math.floorDiv(left + SIZE / 2, stride) - SIZE / 2) * stride;
      int oz = stride == 1 ? top : (Math.floorDiv(top + SIZE / 2, stride) - SIZE / 2) * stride;
      if (dirty) {
         if (stride > 1) {
            if (overview == null) overview = new int[pixels.length];
            if (cache == null && session == null) session = Exploration.session();
            Exploration source = cache != null ? cache : session;
            source.copy(pixels, left, top, true);
            source.overview(overview, ox, oz, stride);
         }
         image.set(stride == 1 ? pixels : overview, SIZE, SIZE);
         dirty = false;
      }
      if (image.ready()) g.image(image.id, cx + (float)((ox - x) * scale), cy + (float)((oz - z) * scale),
         SIZE * scale * stride, SIZE * scale * stride, SIZE, SIZE);
      if (overlay.ready()) g.image(overlay.id, cx + (float)((tileX * 16 - x) * scale), cy + (float)((tileZ * 16 - z) * scale),
         SIZE * scale, SIZE * scale, SIZE, SIZE);
   }

   public void close() {
      generation++;
      overlay.release();
      finish(false);
      image.release();
   }
}
