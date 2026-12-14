package dev.phonemod.lab;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.LongSupplier;

/** Isolated relay routing core. A real adapter must supply authenticated sessions,
 * enforce rate limits and recheck delivery validity immediately before network writes.
 * Nothing in this class is exposed to the existing legacy relay. */
final class GroupRoute {
   record Session(UUID peer, long generation, boolean capable) {
      Session { Objects.requireNonNull(peer); if (generation <= 0) throw new IllegalArgumentException("Session generation"); }
   }
   private final GroupConsent consent;
   private final BiPredicate<UUID, UUID> allowed;
   private final LongSupplier clock;
   private final Map<UUID, Session> sessions = new HashMap<>();
   private final Map<UUID, Replay> voices = new HashMap<>();
   private final Map<UUID, ScreenReplay> screens = new HashMap<>();
   private long screenGeneration;
   private record ScreenReplay(long stream, Replay replay) {}

   GroupRoute(Session a, Session b, BiPredicate<UUID, UUID> allowed) {
      this(a, b, allowed, System::nanoTime);
   }
   GroupRoute(Session a, Session b, BiPredicate<UUID, UUID> allowed, LongSupplier clock) {
      this(List.of(a, b), allowed, clock);
   }
   GroupRoute(List<Session> roster, BiPredicate<UUID, UUID> allowed) {
      this(roster, allowed, System::nanoTime);
   }
   GroupRoute(List<Session> roster, BiPredicate<UUID, UUID> allowed, LongSupplier clock) {
      this.allowed = Objects.requireNonNull(allowed);
      this.clock = Objects.requireNonNull(clock);
      if (roster.size() < 2 || roster.size() > GroupConsent.MAX_PEERS) throw new IllegalArgumentException("Invalid roster");
      for (Session peer : roster) {
         if (!peer.capable() || sessions.putIfAbsent(peer.peer(), peer) != null) throw new IllegalArgumentException("Peer unavailable");
      }
      for (Session a : roster) for (Session b : roster)
         if (!a.equals(b) && !permitted(a,b)) throw new IllegalArgumentException("Peer unavailable");
      consent = new GroupConsent(sessions.keySet());
   }
   synchronized boolean ready() { return consent.ready(); }
   synchronized long revision() { return consent.revision(); }
   private boolean current(Session s) { return s != null && s.equals(sessions.get(s.peer())); }
   private boolean permitted(Session a, Session b) { return allowed.test(a.peer(), b.peer()) && allowed.test(b.peer(), a.peer()); }
   synchronized boolean accept(Session s, long r) { return current(s) && consent.accept(s.peer(), r); }
   synchronized boolean invite(Session from, Session to, long r) {
      if (!current(from) || to == null || !to.capable() || sessions.containsKey(to.peer()) || !permitted(from, to)) return false;
      // The new peer must be eligible to communicate with every existing participant.
      if (sessions.values().stream().anyMatch(s -> !permitted(s, to))) return false;
      if (!consent.invite(from.peer(), to.peer(), r)) return false;
      sessions.put(to.peer(), to);
      resetMedia();
      return true;
   }
   synchronized boolean disconnect(Session s) {
      if (!current(s) || !consent.disconnect(s.peer())) return false;
      sessions.remove(s.peer());
      resetMedia();
      return true;
   }
   private void resetMedia() { voices.clear(); screens.clear(); screenGeneration++; }
   synchronized long offerScreen(Session s, long r) {
      if (!current(s)) return 0;
      long stream = consent.offerScreen(s.peer(), r);
      if (stream > 0 && !screens.containsKey(s.peer())) {
         screens.put(s.peer(), new ScreenReplay(stream, new Replay()));
         screenGeneration++;
      }
      return stream;
   }
   synchronized boolean viewScreen(Session viewer, UUID owner, long r, long stream) {
      Session sender = sessions.get(owner);
      if (!current(viewer) || sender == null || !permitted(viewer, sender) || !consent.viewScreen(viewer.peer(), owner, r, stream)) return false;
      screenGeneration++;
      return true;
   }
   synchronized boolean stopViewing(Session viewer, UUID owner, long r, long stream) {
      if (!current(viewer) || !consent.stopViewing(viewer.peer(), owner, r, stream)) return false;
      screenGeneration++;
      return true;
   }
   synchronized boolean stopScreen(Session s, long r) {
      if (!current(s) || !consent.stopScreen(s.peer(), r)) return false;
      screens.remove(s.peer());
      screenGeneration++;
      return true;
   }
   synchronized List<Delivery> voice(Session s, long r, int seq, byte[] payload) {
      if (!current(s) || !payloadOk(payload, 1275)) return List.of();
      return route(s, r, 0, seq, payload, voices.computeIfAbsent(s.peer(), k -> new Replay()));
   }
   synchronized List<Delivery> screen(Session s, long r, long stream, int seq, byte[] payload) {
      if (!current(s) || !payloadOk(payload, 512 * 1024)) return List.of();
      ScreenReplay screen = screens.get(s.peer());
      if (stream <= 0 || screen == null || screen.stream() != stream) return List.of();
      return route(s, r, stream, seq, payload, screen.replay());
   }
   private static boolean payloadOk(byte[] p, int max) { return p != null && p.length > 0 && p.length <= max; }
   private List<Delivery> route(Session sender, long r, long stream, int seq, byte[] data, Replay replay) {
      if (r != revision() || seq < 0) return List.of();
      List<Session> audience = new ArrayList<>();
      for (Session recipient : sessions.values()) if (eligible(sender, recipient, r, stream)) audience.add(recipient);
      if (audience.isEmpty() || !replay.accept(seq)) return List.of();
      byte[] snapshot = data.clone(); // One bounded immutable payload, shared across deliveries.
      long now = clock.getAsLong();
      return audience.stream().map(to -> new Delivery(sender, to, r, stream, screenGeneration, seq, now, snapshot)).toList();
   }
   private boolean eligible(Session sender, Session recipient, long r, long stream) {
      if (!current(sender) || !current(recipient) || sender.equals(recipient) || !permitted(sender, recipient)) return false;
      return stream == 0 ? consent.canForward(sender.peer(), recipient.peer(), r) : consent.canShare(sender.peer(), recipient.peer(), r, stream);
   }
   synchronized boolean valid(Delivery d) {
      if (d == null || d.owner() != this) return false;
      long age = clock.getAsLong() - d.created;
      return age >= 0 && age <= (d.stream == 0 ? 500_000_000L : 250_000_000L)
         && (d.stream == 0 || d.screenGeneration == screenGeneration)
         && eligible(d.sender, d.recipient, d.revision, d.stream);
   }
   final class Delivery {
      private final Session sender, recipient;
      private final long revision, stream, screenGeneration, created;
      private final int sequence;
      private final byte[] payload;
      private Delivery(Session sender, Session recipient, long revision, long stream, long screenGeneration, int sequence, long created, byte[] payload) {
         this.sender = sender; this.recipient = recipient; this.revision = revision; this.stream = stream;
         this.screenGeneration = screenGeneration; this.sequence = sequence; this.created = created; this.payload = payload;
      }
      private GroupRoute owner() { return GroupRoute.this; }
      Session sender() { return sender; }
      Session recipient() { return recipient; }
      long revision() { return revision; }
      long stream() { return stream; }
      int sequence() { return sequence; }
      byte[] payload() { return payload.clone(); }
   }
   /** 64-packet window allows limited reordering while dropping duplicates and old media. */
   private static final class Replay {
      private int high = -1;
      private long seen;
      boolean accept(int seq) {
         if (seq > high) {
            long delta = (long)seq - high;
            seen = delta >= 64 ? 1 : (seen << delta) | 1;
            high = seq;
            return true;
         }
         int delta = high - seq;
         if (delta >= 64 || (seen & (1L << delta)) != 0) return false;
         seen |= 1L << delta;
         return true;
      }
   }
}
