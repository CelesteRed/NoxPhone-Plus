package dev.phonemod.phone.net;

public final class RelayEndpointChecks {
   public static void main(String[] args) { run(); }
   public static void run() {
      var legacy = RelayEndpoint.parse("Play.Example.net:25590");
      assert legacy.host().equals("play.example.net") && legacy.port() == 25590 && !legacy.tls();
      assert RelayEndpoint.parse("tls://relay.example.net:443").tls();
      assert RelayEndpoint.parse("[::1]:25590").host().equals("::1");
      assert RelayEndpoint.parse("tcp://localhost").port() == 25590;
      for (String invalid : new String[]{"", "https://example.net", "tls://", "tls://user@host", "host/path", "host?x", "host#x", "host:0", "host:65536", "host:", "host:abc", "a b", "::1", "host\n", "tls://host/"}) {
         try { RelayEndpoint.parse(invalid); throw new AssertionError("Accepted " + invalid); }
         catch (IllegalArgumentException expected) {}
      }
      assert RelayEndpoint.scope("HOST:25590", "tcp://host").isEmpty();
      String separate = RelayEndpoint.scope("tls://host", "host");
      assert separate.matches("[0-9a-f]{32}") && !separate.equals(RelayEndpoint.scope("other", "host"));
      assert RelayEndpoint.scope("tls://HOST:25590", "host").equals(separate);
      System.out.println("PASS explicit TLS/legacy relay addresses, IPv6 and malformed address rejection");
   }
}
