package dev.phonemod.lab;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.time.Clock;
import dev.phonemod.phone.net.Frames;
import java.io.*;
import java.net.*;
import java.util.UUID;

final class LoopbackRelay implements AutoCloseable {
   private final ServerSocket server = new ServerSocket(0, 2, InetAddress.getLoopbackAddress());
   private final Client[] clients = new Client[2];
   private String call;
   private Client caller;
   private boolean answered;
   private SharedChecklist list;
   private String listId;

   LoopbackRelay() throws IOException {
      server.setSoTimeout(3000);
   }

   static JsonObject packet(String type) {
      JsonObject o = new JsonObject();
      o.addProperty("t", type);
      return o;
   }

   static final class Link implements AutoCloseable {
      final Socket socket;
      final DataInputStream in;
      final DataOutputStream out;

      Link(Socket socket) throws IOException {
         this.socket = socket;
         socket.setSoTimeout(5000);
         socket.setTcpNoDelay(true);
         in = new DataInputStream(socket.getInputStream());
         out = new DataOutputStream(socket.getOutputStream());
      }

      void send(JsonObject json, byte[] data) throws IOException {
         Frames.write(out, json, data);
      }

      Frames.Frame expect(String type) throws IOException {
         Frames.Frame frame = Frames.read(in);
         if (!type.equals(frame.type())) throw new IOException("Unexpected response to " + type);
         return frame;
      }

      public void close() throws IOException {
         socket.close();
      }
   }

   private static final class Client {
      final String id = UUID.randomUUID().toString();
      final String key = UUID.randomUUID().toString();
      final Link link;
      Thread worker;
      boolean online, muted;
      SharedChecklist.Peer peer;
      int last = -1;

      Client(Link link) {
         this.link = link;
      }
   }

   Link connect(int slot, boolean checklists) throws IOException {
      if (clients[slot] != null) throw new IllegalStateException();
      Link endpoint = new Link(new Socket(server.getInetAddress(), server.getLocalPort()));
      try {
         Client client = new Client(new Link(server.accept()));
         clients[slot] = client;
         client.worker = Thread.startVirtualThread(() -> serve(client, slot));
         JsonObject hello = packet("hello");
         hello.addProperty("protocol", 1);
         if (checklists) hello.addProperty("cap", "checklist/1");
         endpoint.send(hello, null);
         endpoint.expect("challenge");
         JsonObject login = packet("login");
         login.addProperty("fixture", client.key);
         endpoint.send(login, null);
         if (!client.id.equals(endpoint.expect("welcome").str("uuid"))) throw new IOException("Test login failed");
         return endpoint;
      } catch (IOException e) {
         endpoint.close();
         throw e;
      }
   }

   String id(int slot) {
      return clients[slot].id;
   }

   private void serve(Client c, int slot) {
      try (Link link = c.link) {
         Frames.Frame hello = link.expect("hello");
         if (!"1".equals(hello.str("protocol"))) return;
         if ("checklist/1".equals(hello.str("cap"))) c.peer = new SharedChecklist.Peer(UUID.fromString(c.id), 1);
         link.send(packet("challenge"), null);
         if (!c.key.equals(link.expect("login").str("fixture"))) return;
         synchronized (this) {
            c.online = true;
            JsonObject welcome = packet("welcome");
            welcome.addProperty("uuid", c.id);
            link.send(welcome, null);
         }
         while (!link.socket.isClosed()) {
            Frames.Frame f = Frames.read(link.in);
            synchronized (this) {
               if (!route(c, clients[1 - slot], f)) link.send(packet("error"), null);
            }
         }
      } catch (IOException disconnected) {
         // Closing either test socket ends its session.
      } finally {
         synchronized (this) {
            c.online = false;
            list = null;
            listId = null;
            Client other = clients[1 - slot];
            if (call != null && other != null && other.online) {
               try {
                  end(other, "disconnected");
               } catch (IOException ignored) {
               }
            }
         }
      }
   }

   private boolean route(Client c, Client other, Frames.Frame f) throws IOException {
      if (f.type().equals("ping")) {
         c.link.send(packet("pong"), null);
         return true;
      }
      if (other == null || !other.online) return false;
      if (f.type().startsWith("list_")) return checklist(c, other, f);
      String id = f.str("callId");
      if (f.type().equals("msg")) {
         if (!other.id.equals(f.str("to")) || f.str("id") == null || f.str("text") == null) return false;
         f.json().addProperty("from", c.id);
         other.link.send(f.json(), f.data());
         JsonObject sent = packet("sent");
         sent.addProperty("id", f.str("id"));
         sent.addProperty("ok", true);
         c.link.send(sent, null);
         return true;
      }
      if (f.type().equals("call")) {
         if (call != null || !other.id.equals(f.str("to")) || id == null || id.isBlank()) return false;
         call = id;
         caller = c;
         answered = c.muted = other.muted = false;
         c.last = other.last = -1;
         JsonObject ring = signal("ring");
         ring.addProperty("from", c.id);
         ring.addProperty("fromName", "Test peer");
         other.link.send(ring, null);
         c.link.send(signal("ringing"), null);
         return true;
      }
      if (call == null || !call.equals(id)) return false;
      switch (f.type()) {
         case "answer" -> {
            if (answered || c == caller) return false;
            answered = true;
            c.link.send(signal("answered"), null);
            other.link.send(signal("answered"), null);
         }
         case "cstate" -> {
            if (!answered) return false;
            c.muted = f.bool("mute");
            other.link.send(f.json(), null);
         }
         case "a" -> {
            if (!answered || c.muted || !"o".equals(f.str("c")) || f.data().length < 1 || f.data().length > 1275) return false;
            int next;
            try {
               next = Integer.parseInt(f.str("s"));
            } catch (NumberFormatException invalid) {
               return false;
            }
            if (next <= c.last) return false;
            c.last = next;
            other.link.send(f.json(), f.data());
         }
         case "decline_call" -> {
            if (answered || c == caller) return false;
            end(other, "declined");
         }
         case "hangup" -> end(other, "ended");
         default -> { return false; }
      }
      return true;
   }

   private boolean checklist(Client c, Client other, Frames.Frame f) throws IOException {
      if (c.peer == null || other.peer == null || f.data().length != 0) return false;
      if (f.type().equals("list_invite")) {
         if (list != null || !other.id.equals(f.str("to"))) return false;
         list = new SharedChecklist(c.peer, other.peer, Clock.systemUTC());
         listId = UUID.randomUUID().toString();
         JsonObject invite = packet("list_invite");
         invite.addProperty("from", c.id);
         invite.addProperty("list", listId);
         other.link.send(invite, null);
         c.link.send(invite, null);
         return true;
      }
      if (list == null || !listId.equals(f.str("list"))) return false;
      JsonObject state = packet("list_state");
      state.addProperty("list", listId);
      try {
         switch (f.type()) {
            case "list_accept" -> list.accept(c.peer);
            case "list_add" -> list.add(c.peer, Integer.parseInt(f.str("rev")), f.str("title"));
            case "list_mark" -> {
               if (!f.json().has("done") || !f.json().get("done").isJsonPrimitive()
                  || !f.json().getAsJsonPrimitive("done").isBoolean()) return false;
               list.mark(c.peer, Integer.parseInt(f.str("rev")), Integer.parseInt(f.str("index")), f.bool("done"));
            }
            case "list_close" -> {
               list.close(c.peer);
               list = null;
               listId = null;
               state.addProperty("t", "list_closed");
            }
            default -> { return false; }
         }
         if (list != null) {
            SharedChecklist.Snapshot snapshot = list.read(c.peer);
            state.addProperty("rev", snapshot.revision());
            JsonArray items = new JsonArray();
            for (SharedChecklist.Item item : snapshot.items()) {
               JsonObject row = new JsonObject();
               row.addProperty("title", item.title());
               row.addProperty("done", item.done());
               items.add(row);
            }
            state.add("items", items);
         }
      } catch (IllegalArgumentException | IllegalStateException | SecurityException invalid) {
         return false;
      }
      c.link.send(state, null);
      other.link.send(state, null);
      return true;
   }

   private JsonObject signal(String type) {
      JsonObject o = packet(type);
      o.addProperty("callId", call);
      return o;
   }

   private void end(Client peer, String reason) throws IOException {
      JsonObject o = signal("hangup");
      o.addProperty("reason", reason);
      call = null;
      caller = null;
      answered = false;
      peer.link.send(o, null);
   }

   public void close() throws IOException {
      server.close();
      for (Client client : clients) {
         if (client != null) client.link.close();
      }
      for (Client client : clients) {
         if (client == null) continue;
         try {
            client.worker.join(1000);
         } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
         }
         if (client.worker.isAlive()) throw new IOException("Relay worker still active");
      }
   }
}
