package dev.phonemod.phone.call;

import java.util.TreeMap;

/** One receive stream. TCP and UDP may arrive concurrently; retired sequences never re-enter. */
final class OpusPacketBuffer {
   private static final int MAX_PACKETS = 100;
   private final TreeMap<Integer, byte[]> packets = new TreeMap<>();
   private long floor;
   private long lastArrival;

   synchronized boolean offer(int sequence, byte[] data, long now) {
      if (sequence < floor || data == null || data.length == 0 || data.length > 1275 || packets.containsKey(sequence)) return false;
      packets.put(sequence, data.clone());
      while (packets.size() > MAX_PACKETS) dropOldest();
      lastArrival = now;
      return true;
   }

   synchronized Integer first() { return packets.isEmpty() ? null : packets.firstKey(); }
   synchronized int size() { return packets.size(); }
   synchronized long lastArrival() { return lastArrival; }
   synchronized byte[] peek(long sequence) {
      return sequence < floor || sequence > Integer.MAX_VALUE ? null : packets.get((int) sequence);
   }

   synchronized byte[] consume(long sequence) {
      if (sequence < floor) return null;
      byte[] data = peek(sequence);
      retireThrough(sequence);
      return data;
   }

   private void retireThrough(long sequence) {
      floor = Math.max(floor, sequence + 1);
      if (floor > Integer.MAX_VALUE) packets.clear();
      else packets.headMap((int) floor, false).clear();
   }

   synchronized void dropOldest() {
      if (!packets.isEmpty()) retireThrough(packets.firstKey());
   }

   synchronized void clear() {
      if (!packets.isEmpty()) retireThrough(packets.lastKey());
   }
}
