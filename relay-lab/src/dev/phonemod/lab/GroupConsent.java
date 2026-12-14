package dev.phonemod.lab;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Relay-owned consent state for an isolated future protocol. IDs must come from authenticated sessions. */
final class GroupConsent {
   static final int MAX_PEERS = 8;
   private final Set<UUID> members = new HashSet<>(), accepted = new HashSet<>();
   private record Screen(long id, Set<UUID> viewers) {}
   private final Map<UUID, Screen> screens = new HashMap<>();
   private long streamId;
   private long revision = 1;
   private boolean closed;

   GroupConsent(UUID first, UUID second) {
      this(Set.of(first, second));
   }
   GroupConsent(Set<UUID> roster) {
      if (roster.size() < 2 || roster.size() > MAX_PEERS || roster.stream().anyMatch(Objects::isNull))
         throw new IllegalArgumentException("Invalid roster");
      members.addAll(roster);
   }
   synchronized long revision() { return revision; }
   synchronized boolean closed() { return closed; }
   private boolean member(UUID peer, long rev) { return !closed && rev == revision && members.contains(peer); }
   synchronized boolean ready() { return !closed && accepted.equals(members); }
   private void revise() {
      revision++;
      accepted.clear();
      screens.clear();
      if (members.size() < 2) closed = true;
   }
   synchronized boolean accept(UUID peer, long rev) {
      if (!member(peer, rev)) return false;
      accepted.add(peer);
      return true;
   }
   synchronized boolean invite(UUID from, UUID to, long rev) {
      if (!member(from, rev) || !ready() || to == null || members.contains(to) || members.size() >= MAX_PEERS) return false;
      members.add(to);
      revise();
      return true;
   }
   synchronized boolean leave(UUID peer, long rev) {
      if (!member(peer, rev)) return false;
      return disconnect(peer);
   }
   // Disconnect is a server event, never contingent on a client's stale revision.
   synchronized boolean disconnect(UUID peer) {
      if (closed || !members.remove(peer)) return false;
      revise();
      return true;
   }
   synchronized boolean canForward(UUID from, UUID to, long rev) {
      return member(from, rev) && member(to, rev) && !from.equals(to) && ready();
   }
   synchronized long offerScreen(UUID from, long rev) {
      if (!member(from, rev) || !ready()) return 0;
      Screen existing = screens.get(from);
      if (existing != null) return existing.id();
      long id = ++streamId;
      screens.put(from, new Screen(id, new HashSet<>()));
      return id;
   }
   synchronized boolean viewScreen(UUID viewer, UUID from, long rev, long stream) {
      Screen offer = screens.get(from);
      return canForward(from, viewer, rev) && offer != null && offer.id() == stream && offer.viewers().add(viewer);
   }
   synchronized boolean stopViewing(UUID viewer, UUID from, long rev, long stream) {
      Screen offer = screens.get(from);
      return member(viewer, rev) && offer != null && offer.id() == stream && offer.viewers().remove(viewer);
   }
   synchronized boolean stopScreen(UUID from, long rev) {
      return member(from, rev) && screens.remove(from) != null;
   }
   synchronized boolean canShare(UUID from, UUID to, long rev, long stream) {
      Screen offer = screens.get(from);
      return canForward(from, to, rev) && offer != null && offer.id() == stream && offer.viewers().contains(to);
   }
}
