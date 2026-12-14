package dev.phonemod.phone.net;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;

/** Bounded assembly of a legacy TCP media response. A retry can see the previous response's tail. */
class MediaDownloadBuffer extends ByteArrayOutputStream {
   private static final int MAX_BYTES = 64 * 1024 * 1024;
   private static final int MIN_CHUNK = 16 * 1024, MAX_CHUNK = 512 * 1024;
   // Legacy relays send whole media responses sequentially; distinguish queue wait from stalled data.
   static final long TIMEOUT = 45_000_000_000L;
   private static final long IDLE_TIMEOUT = 20_000_000_000L, TOTAL_TIMEOUT = 120_000_000_000L;
   enum Result { ACCEPT, IGNORE, REJECT }
   int next, count;
   private int chunk;
   private final long start = System.nanoTime();
   private long last = start;

   Result receive(int idx, int total, byte[] data) {
      if (data == null || data.length == 0 || data.length > MAX_CHUNK || idx < 0
         || total <= idx || total > MAX_BYTES / MIN_CHUNK) return Result.REJECT;
      // TCP is ordered, but the old response may still be arriving after cancellation.
      if (next == 0 && idx != 0) return Result.IGNORE;
      if (idx == 0 && next == 0) {
         int size = total == 1 ? MAX_CHUNK : data.length;
         if (size < MIN_CHUNK || (long)(total - 1) * size + 1 > MAX_BYTES) return Result.REJECT;
         chunk = size;
         count = total;
      }
      if (total != count || data.length > chunk || idx + 1 < total && data.length != chunk) return Result.REJECT;
      if (idx < next) {
         // Only identical duplicates are harmless; never overwrite already accepted data.
         int offset = idx * chunk;
         int length = Math.min(chunk, size() - offset);
         return data.length == length && Arrays.equals(buf, offset, offset + length, data, 0, data.length)
            ? Result.IGNORE : Result.REJECT;
      }
      if (idx != next || (long)size() + data.length > MAX_BYTES) return Result.REJECT;
      writeBytes(data);
      next++;
      last = System.nanoTime();
      return Result.ACCEPT;
   }

   // The strict interface remains useful in tests; the live receiver handles IGNORE separately.
   boolean append(int idx, int total, byte[] data) {
      return idx == next && receive(idx, total, data) == Result.ACCEPT;
   }

   boolean expired(long now) { return !complete() && timedOut(start, last, next > 0, now); }
   static boolean timedOut(long start, long last, boolean started, long now) {
      return now - start >= TOTAL_TIMEOUT || now - last >= (started ? IDLE_TIMEOUT : TIMEOUT);
   }
   boolean complete() { return count > 0 && next == count; }
}
