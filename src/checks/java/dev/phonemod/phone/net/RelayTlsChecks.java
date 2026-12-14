package dev.phonemod.phone.net;

import javax.net.ssl.*;
import java.net.*;
import java.nio.file.*;
import java.security.KeyStore;

/** Run with an ephemeral localhost PKCS12 test certificate; no real relay contacted. */
public final class RelayTlsChecks {
   public static void main(String[] args) throws Exception {
      var store = KeyStore.getInstance("PKCS12");
      char[] password = "fixture-only".toCharArray();
      try (var in = Files.newInputStream(Path.of(args[0]))) { store.load(in, password); }
      var keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
      keys.init(store, password);
      var trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
      trust.init(store);
      var server = SSLContext.getInstance("TLS");
      server.init(keys.getKeyManagers(), trust.getTrustManagers(), null);
      var client = SSLContext.getInstance("TLS");
      client.init(null, trust.getTrustManagers(), null);
      check(server, client.getSocketFactory(), "localhost", true);
      check(server, client.getSocketFactory(), "not-localhost.invalid", false);
      check(server, (SSLSocketFactory)SSLSocketFactory.getDefault(), "localhost", false);
      System.out.println("PASS TLS loopback trusted hostname, wrong hostname rejection and untrusted certificate rejection");
   }
   private static void check(SSLContext serverContext, SSLSocketFactory factory, String name, boolean expected) throws Exception {
      try (var server = (SSLServerSocket)serverContext.getServerSocketFactory().createServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
         server.setSoTimeout(3000);
         Thread worker = Thread.startVirtualThread(() -> {
            try (var peer = (SSLSocket)server.accept()) {
               peer.setSoTimeout(3000);
               peer.startHandshake();
               if (peer.getInputStream().read() == 42) peer.getOutputStream().write(43);
            } catch (java.io.IOException rejected) { /* Negative test handshakes are expected. */ }
         });
         boolean success = false;
         try (var raw = new Socket(server.getInetAddress(), server.getLocalPort())) {
            raw.setSoTimeout(3000);
            try (var secure = new RelayEndpoint(name, server.getLocalPort(), true).transport(raw, factory)) {
               secure.getOutputStream().write(42);
               success = secure.getInputStream().read() == 43;
            } catch (SSLException rejected) { if (expected) throw rejected; }
         } finally { worker.join(4000); }
         if (success != expected) throw new AssertionError("TLS verification mismatch for " + name);
         if (worker.isAlive()) throw new AssertionError("TLS fixture did not stop");
      }
   }
}
