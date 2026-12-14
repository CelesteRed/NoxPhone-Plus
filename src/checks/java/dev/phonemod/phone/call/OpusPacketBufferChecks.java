package dev.phonemod.phone.call;

public final class OpusPacketBufferChecks {
   public static void main(String[] args) { run(); }
   public static void run() {
      if (!OpusPacketBufferChecks.class.desiredAssertionStatus()) throw new AssertionError("Assertions disabled");
      OpusPacketBuffer q = new OpusPacketBuffer();
      byte[] one = {1};
      assert q.offer(2, one, 10);
      assert q.offer(0, one, 20);
      assert q.offer(1, one, 30);
      assert q.first() == 0 && q.size() == 3;
      assert !q.offer(1, one, 40) && q.lastArrival() == 30;
      one[0] = 9;
      assert q.consume(0)[0] == 1;
      assert !q.offer(0, one, 50) && q.lastArrival() == 30;
      assert q.consume(1)[0] == 1;
      assert q.consume(2)[0] == 1;
      assert q.first() == null;
      assert q.consume(3) == null;
      assert !q.offer(3, one, 60); // A concealed packet is also retired.
      assert q.offer(5, one, 70);
      assert q.peek(5)[0] == 9;
      assert q.consume(4) == null && q.peek(5) != null;
      assert !q.offer(4, one, 80);
      assert !q.offer(-1, one, 90) && !q.offer(6, new byte[1276], 90);
      assert q.lastArrival() == 70;
      q.clear();
      assert q.first() == null && !q.offer(5, one, 100);
      for (int i = 6; i < 150; i++) assert q.offer(i, one, i + 100);
      assert q.size() == 100 && q.first() == 50;
      assert !q.offer(49, one, 300);
      q.dropOldest();
      assert q.first() == 51 && !q.offer(50, one, 301);
      q.consume(Integer.MAX_VALUE);
      assert q.size() == 0 && !q.offer(Integer.MAX_VALUE, one, 302);
      OpusPacketBuffer other = new OpusPacketBuffer();
      assert other.offer(0, one, 1) && other.consume(0)[0] == 9;
      System.out.println("PASS Opus packet reordering, duplicate/replay rejection, concealment retirement, ownership, bounds and independent peer state");
   }
}
