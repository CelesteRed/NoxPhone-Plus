package dev.phonemod.phone.net;

import java.io.IOException;
import java.net.Socket;
import java.net.URI;
import java.util.Locale;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/** Explicit transport selection; parsing never performs a DNS lookup. */
public record RelayEndpoint(String host, int port, boolean tls) {
   public static RelayEndpoint parse(String input) {
      if (input == null || input.isBlank() || input.length() > 512 || input.chars().anyMatch(c -> Character.isWhitespace(c) || Character.isISOControl(c)))
         throw new IllegalArgumentException("Invalid relay address");
      URI uri = URI.create(input.contains("://") ? input : "tcp://" + input);
      String scheme = uri.getScheme();
      if ((!"tcp".equalsIgnoreCase(scheme) && !"tls".equalsIgnoreCase(scheme)) || uri.getHost() == null
          || uri.getUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null
          || !uri.getRawPath().isEmpty() || uri.getRawAuthority().endsWith(":"))
         throw new IllegalArgumentException("Use host:port or tls://host:port");
      int port = uri.getPort() == -1 ? 25590 : uri.getPort();
      if (port < 1 || port > 65535) throw new IllegalArgumentException("Invalid relay port");
      String host = uri.getHost().toLowerCase(Locale.ROOT);
      if (host.startsWith("[") && host.endsWith("]")) host = host.substring(1, host.length()-1);
      if (host.contains("%")) throw new IllegalArgumentException("Scoped relay address is unsupported");
      return new RelayEndpoint(host, port, "tls".equalsIgnoreCase(scheme));
   }

   /** True when both addresses name the same relay: scheme, host and port ("host" and "tcp://host:25590" match). */
   public static boolean same(String a, String b) {
      return canonical(a).equals(canonical(b));
   }

   public static String scope(String address, String legacy) {
      String key = canonical(address);
      if (key.equals(canonical(legacy))) return "";
      try {
         byte[] digest = java.security.MessageDigest.getInstance("SHA-256").digest(key.getBytes(java.nio.charset.StandardCharsets.UTF_8));
         return java.util.HexFormat.of().formatHex(digest, 0, 16);
      } catch (java.security.NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
   }

   private static String canonical(String address) {
      if (address == null || address.isBlank()) return "local";
      try {
         RelayEndpoint endpoint = parse(address.trim());
         return (endpoint.tls ? "tls://" : "tcp://") + endpoint.host + ":" + endpoint.port;
      } catch (IllegalArgumentException invalid) { return "invalid:" + address; }
   }

   Socket transport(Socket socket) throws IOException {
      return tls ? transport(socket, (SSLSocketFactory) SSLSocketFactory.getDefault()) : socket;
   }

   Socket transport(Socket socket, SSLSocketFactory factory) throws IOException {
      if (!tls) return socket;
      SSLSocket secure = (SSLSocket) factory.createSocket(socket, host, port, true);
      try {
         var parameters = secure.getSSLParameters();
         parameters.setEndpointIdentificationAlgorithm("HTTPS");
         parameters.setProtocols(new String[]{"TLSv1.3", "TLSv1.2"});
         secure.setSSLParameters(parameters);
         secure.startHandshake();
         return secure;
      } catch (IOException | RuntimeException e) {
         try { secure.close(); } catch (IOException ignored) {}
         throw e;
      }
   }
}
