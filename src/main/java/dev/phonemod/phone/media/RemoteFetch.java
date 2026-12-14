package dev.phonemod.phone.media;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/** Optional, bounded external HTTP requests. No redirect or plaintext fallback. */
public final class RemoteFetch {
   private final BooleanSupplier allowed;
   private final Set<CompletableFuture<?>> pending = new HashSet<>();
   private HttpClient http;
   private long generation;
   public RemoteFetch(BooleanSupplier allowed) { this.allowed = allowed; }

   static boolean valid(URI uri) {
      return uri != null && "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null
         && uri.getUserInfo() == null && uri.getFragment() == null && (uri.getPort() == -1 || uri.getPort() == 443);
   }

   public byte[] get(URI uri, int max) throws Exception {
      if (!valid(uri) || max < 1 || max > 32 * 1024 * 1024) throw new IOException("Invalid remote media request");
      CompletableFuture<HttpResponse<byte[]>> request;
      long started;
      synchronized (this) {
         if (!allowed.getAsBoolean()) throw new IOException("Local only");
         if (pending.size() >= 4) throw new IOException("Remote media queue busy");
         if (http == null) http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).followRedirects(HttpClient.Redirect.NEVER).build();
         request = http.sendAsync(HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(10)).GET().build(),
            info -> new LimitedBody(max));
         pending.add(request);
         started = generation;
      }
      try {
         HttpResponse<byte[]> response = request.get(10, TimeUnit.SECONDS);
         synchronized (this) {
            if (started != generation || !allowed.getAsBoolean() || response.statusCode() != 200) throw new IOException("Remote media unavailable");
            return response.body();
         }
      } finally {
         request.cancel(true);
         synchronized (this) { pending.remove(request); }
      }
   }

   public synchronized void cancel() {
      generation++;
      for (var request : pending) request.cancel(true);
      pending.clear();
   }

   static final class LimitedBody implements HttpResponse.BodySubscriber<byte[]> {
      private final int max;
      private final CompletableFuture<byte[]> result = new CompletableFuture<>();
      private final ByteArrayOutputStream out = new ByteArrayOutputStream();
      private Flow.Subscription subscription;
      LimitedBody(int max) { this.max = max; }
      public CompletionStage<byte[]> getBody() { return result; }
      public void onSubscribe(Flow.Subscription s) { subscription = s; s.request(1); }
      public void onNext(List<ByteBuffer> parts) {
         if (result.isDone()) return;
         for (ByteBuffer part : parts) {
            if (part.remaining() > max - out.size()) {
               subscription.cancel();
               result.completeExceptionally(new IOException("Remote media exceeds limit"));
               return;
            }
            byte[] bytes = new byte[part.remaining()];
            part.get(bytes);
            out.writeBytes(bytes);
         }
         subscription.request(1);
      }
      public void onError(Throwable error) { result.completeExceptionally(error); }
      public void onComplete() { result.complete(out.toByteArray()); }
   }
}
