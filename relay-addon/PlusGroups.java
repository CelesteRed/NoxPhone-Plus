package dev.phonemod.relay;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.*;

/** Fixed-roster, consent-gated calls for verified sessions on a privately upgraded relay. */
final class PlusGroups {
   private final RelayServer relay;
   private final Map<Conn, Call> active = new IdentityHashMap<>();
   private long generation;
   private static final int MAX_CALLS = 128;
   PlusGroups(RelayServer relay) { this.relay = relay; }
   boolean requested() { return Boolean.parseBoolean(relay.config.getProperty("plus-group-calls", "false").trim()); }
   boolean enabled() {
      // TCP is bound to loopback by the installer; expose only through a trusted TLS TCP proxy.
      return relay.onlineMode && requested();
   }
   synchronized boolean busy(Conn c) { return active.containsKey(c); }
   private boolean current(Conn c) { return c != null && c.uuid != null && c.plusGroupCap && relay.online.get(c.uuid) == c; }
   private static final class Call {
      final String id;
      final Map<Conn, GroupRoute.Session> roster;
      final GroupRoute route;
      final long created = System.nanoTime();
      final Map<Conn, Rate> rates = new IdentityHashMap<>();
      boolean started, closed;
      Conn screenOwner;
      Call(String id, Map<Conn, GroupRoute.Session> roster, GroupRoute route) { this.id = id; this.roster = roster; this.route = route; }
   }
   private static final class Rate {
      long window = System.nanoTime();
      int voice, screen;
      boolean take(boolean picture) {
         long now = System.nanoTime();
         if (now-window >= 1_000_000_000L) { window = now; voice = screen = 0; }
         return picture ? ++screen <= 5 : ++voice <= 75;
      }
   }
   private static JsonObject event(String type, String id) {
      JsonObject j = Conn.msg(type); j.addProperty("callId", id); return j;
   }
   private void fail(Conn c, String id, String reason) {
      if (id == null || id.length() != 36) return;
      JsonObject j = event("pg_end",id); j.addProperty("reason",reason); c.send(j,null);
   }
   private static UUID uuid(String value) {
      if (value == null || value.length()!=36) throw new IllegalArgumentException();
      UUID u = UUID.fromString(value);
      if (!u.toString().equals(value)) throw new IllegalArgumentException();
      return u;
   }
   synchronized boolean handle(Conn c, Frames.Frame f) {
      if (!f.type().startsWith("pg_")) return false;
      if (!enabled() || !current(c)) return true;
      String id = f.str("callId");
      try {
         uuid(id);
         if ("pg_invite".equals(f.type())) { invite(c,id,f); return true; }
         Call call = active.get(c);
         if (call == null || call.closed || !call.id.equals(id)) return true;
         GroupRoute.Session sender = call.roster.get(c);
         long rev = Long.parseLong(f.str("rev"));
         if (rev != call.route.revision()) return true;
         if (!call.roster.keySet().stream().allMatch(this::current)) { close(call,"Participant disconnected"); return true; }
         switch (f.type()) {
            case "pg_accept" -> {
               if (f.data().length != 0) return true;
               if (call.route.accept(sender,rev) && call.route.ready() && !call.started) {
                  call.started = true;
                  broadcast(call, "pg_ready", null);
               }
            }
            case "pg_leave" -> close(call,"Participant left");
            case "pg_audio", "pg_screen" -> {
               if (!call.started || !call.rates.computeIfAbsent(c,k->new Rate()).take(f.type().equals("pg_screen"))) return true;
               int seq = Integer.parseInt(f.str("seq"));
               long stream = "pg_screen".equals(f.type()) ? Long.parseLong(f.str("stream")) : 0;
               List<GroupRoute.Delivery> deliveries = stream == 0 && "pg_audio".equals(f.type())
                  ? call.route.voice(sender,rev,seq,f.data()) : call.route.screen(sender,rev,stream,seq,f.data());
               for (var delivery : deliveries) {
                  Conn recipient = relay.online.get(delivery.recipient().peer().toString());
                  if (recipient == null || !delivery.recipient().equals(call.roster.get(recipient))) continue;
                  JsonObject packet = event(f.type(),id); packet.addProperty("from",c.uuid);
                  packet.addProperty("rev",rev); packet.addProperty("seq",seq);
                  if (stream > 0) packet.addProperty("stream",stream);
                  recipient.sendPlus(packet,delivery.payload(),() -> valid(call,delivery,recipient));
               }
            }
            case "pg_offer_screen" -> {
               if (!call.started || f.data().length != 0 || call.screenOwner!=null && call.screenOwner!=c) return true;
               long stream = call.route.offerScreen(sender,rev);
               if (stream > 0) {
                  call.screenOwner=c;
                  JsonObject event = event("pg_screen_offer",id);
                  event.addProperty("rev",rev); event.addProperty("from",c.uuid); event.addProperty("stream",stream);
                  for (Conn p : call.roster.keySet()) p.send(event,null);
               }
            }
            case "pg_view_screen", "pg_unview_screen" -> {
               if (!call.started || f.data().length != 0) return true;
               UUID owner = uuid(f.str("owner")); long stream = Long.parseLong(f.str("stream"));
               boolean view = "pg_view_screen".equals(f.type());
               boolean changed = view ? call.route.viewScreen(sender,owner,rev,stream) : call.route.stopViewing(sender,owner,rev,stream);
               if (changed) {
                  JsonObject ack = event("pg_screen_view",id); ack.addProperty("rev",rev); ack.addProperty("from",owner.toString());
                  ack.addProperty("stream",stream); ack.addProperty("view",view); c.send(ack,null);
               }
            }
            case "pg_stop_screen" -> {
               if (f.data().length != 0) return true;
               if (call.route.stopScreen(sender,rev)) {
                  call.screenOwner=null;
                  JsonObject event = event("pg_screen_stop",id); event.addProperty("rev",rev); event.addProperty("from",c.uuid);
                  for (Conn p : call.roster.keySet()) p.send(event,null);
               }
            }
            default -> { }
         }
      } catch (RuntimeException invalid) { /* malformed group frames cannot alter authorized state */ }
      return true;
   }
   private synchronized boolean valid(Call call, GroupRoute.Delivery d, Conn recipient) {
      return !call.closed && enabled() && current(recipient) && active.get(recipient) == call
         && call.roster.keySet().stream().allMatch(this::current) && call.route.valid(d);
   }
   private void invite(Conn caller, String id, Frames.Frame f) {
      if (f.data().length != 0 || !f.json().has("members") || !f.json().get("members").isJsonArray()) { fail(caller,id,"Invalid group"); return; }
      JsonArray members = f.json().getAsJsonArray("members");
      if (members.isEmpty() || members.size() > 7 || active.size()+members.size()+1 > MAX_CALLS*2 || busy(caller)
         || relay.activeCallOf(caller.uuid) != null || active.values().stream().anyMatch(c->c.id.equals(id))) { fail(caller,id,"Group unavailable"); return; }
      if (System.nanoTime() - caller.lastPlusInvite < 3_000_000_000L && caller.lastPlusInvite != 0) { fail(caller,id,"Try again shortly"); return; }
      caller.lastPlusInvite = System.nanoTime();
      Map<Conn,GroupRoute.Session> roster = new LinkedHashMap<>();
      roster.put(caller,new GroupRoute.Session(uuid(caller.uuid),++generation,true));
      for (var e:members) {
         if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isString()) { fail(caller,id,"Invalid group"); return; }
         String u = uuid(e.getAsString()).toString(); Conn p = relay.online.get(u);
         if (!current(p) || busy(p) || relay.activeCallOf(u)!=null || roster.containsKey(p)) { fail(caller,id,"Everyone must be online, available and updated"); return; }
         roster.put(p,new GroupRoute.Session(uuid(u),++generation,true));
      }
      GroupRoute route;
      try { route = new GroupRoute(List.copyOf(roster.values()),(a,b)->relay.store.areContacts(a.toString(),b.toString())); }
      catch (IllegalArgumentException denied) { fail(caller,id,"All participants must be mutual contacts"); return; }
      Call call = new Call(id,roster,route);
      for (Conn p:roster.keySet()) active.put(p,call);
      JsonObject offer = event("pg_offer",id); offer.addProperty("rev",route.revision()); offer.addProperty("from",caller.uuid);
      JsonArray names = new JsonArray();
      for (Conn p:roster.keySet()) { JsonObject j = new JsonObject(); j.addProperty("uuid",p.uuid); j.addProperty("name",p.name); names.add(j); }
      offer.add("members",names);
      for (Conn p:roster.keySet()) p.send(offer,null);
   }
   private void broadcast(Call call,String type,String reason) {
      JsonObject j = event(type,call.id); j.addProperty("rev",call.route.revision()); if (reason != null) j.addProperty("reason",reason);
      for (Conn p:call.roster.keySet()) if (current(p)) p.send(j,null);
   }
   private void close(Call call,String reason) {
      if (call.closed) return;
      call.closed = true; for (Conn p:call.roster.keySet()) active.remove(p,call);
      broadcast(call,"pg_end",reason);
   }
   synchronized void disconnect(Conn c) { Call call = active.get(c); if (call != null) close(call,"Participant disconnected"); }
   synchronized void reap() {
      for (Call c:new HashSet<>(active.values()))
         if (!enabled() || !c.roster.keySet().stream().allMatch(this::current)
            || !c.started && System.nanoTime()-c.created > 45_000_000_000L) close(c,"Call expired or participant disconnected");
   }
}
