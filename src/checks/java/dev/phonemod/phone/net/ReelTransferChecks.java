package dev.phonemod.phone.net;

import java.util.Arrays;

/** Legacy relay responses are keyed by immutable media ID, not request ID. */
public final class ReelTransferChecks {
   public static void run() {
      byte[] first = new byte[512 * 1024];
      byte[] last = {1, 2, 3};
      first[0] = 42;
      var d = new MediaDownloadBuffer();
      assert d.receive(1, 2, last) == MediaDownloadBuffer.Result.IGNORE : "old response tail must not poison retry";
      assert d.size() == 0;
      assert d.receive(0, 2, first) == MediaDownloadBuffer.Result.ACCEPT;
      assert d.receive(0, 2, first.clone()) == MediaDownloadBuffer.Result.IGNORE : "duplicate start must not poison retry";
      byte[] wrong = first.clone(); wrong[0] = 99;
      assert d.receive(0, 2, wrong) == MediaDownloadBuffer.Result.REJECT;
      assert d.receive(1, 2, last) == MediaDownloadBuffer.Result.ACCEPT && d.complete();
      assert d.size() == first.length + last.length;
      assert Arrays.equals(Arrays.copyOfRange(d.toByteArray(), first.length, d.size()), last);
      for (int chunk : new int[]{16, 32, 64, 128, 256, 512}) {
         var b = new MediaDownloadBuffer();
         assert b.receive(0, 2, new byte[chunk * 1024]) == MediaDownloadBuffer.Result.ACCEPT;
         assert b.receive(1, 2, last) == MediaDownloadBuffer.Result.ACCEPT && b.complete();
      }
      var bad = new MediaDownloadBuffer();
      assert bad.receive(1, Integer.MAX_VALUE, last) == MediaDownloadBuffer.Result.REJECT;
      assert bad.receive(0, 4097, new byte[16 * 1024]) == MediaDownloadBuffer.Result.REJECT;
      assert bad.receive(0, 129, first) == MediaDownloadBuffer.Result.REJECT;
      assert bad.receive(0, 2, last) == MediaDownloadBuffer.Result.REJECT;
      assert bad.receive(0, 1, new byte[512 * 1024 + 1]) == MediaDownloadBuffer.Result.REJECT;
      assert bad.receive(0, 3, first) == MediaDownloadBuffer.Result.ACCEPT;
      assert bad.receive(2, 3, last) == MediaDownloadBuffer.Result.REJECT : "gaps after start must fail";
      assert bad.receive(1, 2, first) == MediaDownloadBuffer.Result.REJECT;
      assert !MediaDownloadBuffer.timedOut(0, 0, false, 30_000_000_000L);
      assert MediaDownloadBuffer.timedOut(0, 0, false, 45_000_000_000L);
      assert !MediaDownloadBuffer.timedOut(0, 30_000_000_000L, true, 49_000_000_000L);
      assert MediaDownloadBuffer.timedOut(0, 30_000_000_000L, true, 50_000_000_000L);
      assert MediaDownloadBuffer.timedOut(0, 119_000_000_000L, true, 120_000_000_000L);
      System.out.println("PASS reel startup, idle and absolute transfer deadlines");
      System.out.println("PASS reel retry stale tails, identical duplicates, chunk compatibility, gaps and resource limits");
   }
   public static void main(String[] args) { run(); }
}
