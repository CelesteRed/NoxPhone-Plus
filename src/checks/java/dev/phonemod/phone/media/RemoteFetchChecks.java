package dev.phonemod.phone.media;

import java.net.URI;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.concurrent.Flow;

public final class RemoteFetchChecks {
   private static final class Subscription implements Flow.Subscription {
      boolean cancelled;
      public void request(long n) {}
      public void cancel() { cancelled = true; }
   }
   public static void main(String[] args) throws Exception { run(); }
   public static void run() throws Exception {
      assert RemoteFetch.valid(URI.create("https://textures.minecraft.net/texture/abc"));
      for (String s : List.of("http://example.net", "file:///secret", "https://user@example.net", "https://example.net:81", "https://example.net/#x"))
         assert !RemoteFetch.valid(URI.create(s));
      var disabled = new RemoteFetch(() -> false);
      try { disabled.get(URI.create("https://example.invalid"), 1024); throw new AssertionError("Offline fetch attempted"); }
      catch (java.io.IOException expected) { assert "Local only".equals(expected.getMessage()); }
      var ok = new RemoteFetch.LimitedBody(3);
      var first = new Subscription();
      ok.onSubscribe(first);
      ok.onNext(List.of(ByteBuffer.wrap(new byte[]{1,2}), ByteBuffer.wrap(new byte[]{3})));
      ok.onComplete();
      assert java.util.Arrays.equals(ok.getBody().toCompletableFuture().join(), new byte[]{1,2,3});
      var bad = new RemoteFetch.LimitedBody(3);
      var second = new Subscription();
      bad.onSubscribe(second);
      bad.onNext(List.of(ByteBuffer.wrap(new byte[2]), ByteBuffer.wrap(new byte[2])));
      assert second.cancelled && bad.getBody().toCompletableFuture().isCompletedExceptionally();
      System.out.println("PASS offline external request gate, HTTPS policy and bounded streaming response");
   }
}
