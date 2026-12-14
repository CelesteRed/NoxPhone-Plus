package dev.phonemod.lab;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

final class SharedChecklist {
   record Item(String title, boolean done) {}
   record Snapshot(int revision, List<Item> items) {}
   record Peer(UUID id, int version) {}

   private final Peer owner;
   private final Peer guest;
   private final Clock clock;
   private final Instant created;
   private final List<Item> items = new ArrayList<>();
   private boolean accepted;
   private boolean closed;
   private int revision;

   SharedChecklist(Peer owner, Peer guest, Clock clock) {
      if (owner.version != 1 || guest.version != 1 || owner.id == null || guest.id == null || owner.id.equals(guest.id)) {
         throw new IllegalArgumentException();
      }
      this.owner = owner;
      this.guest = guest;
      this.clock = clock;
      this.created = clock.instant();
   }

   private void check(Peer peer, boolean editing) {
      if (!owner.equals(peer) && !guest.equals(peer)) throw new SecurityException();
      Duration ttl = accepted ? Duration.ofHours(1) : Duration.ofMinutes(5);
      if (closed || !clock.instant().isBefore(created.plus(ttl))) {
         closed = true;
         items.clear();
         throw new IllegalStateException();
      }
      if (editing && !accepted) throw new SecurityException();
   }

   synchronized void accept(Peer peer) {
      check(peer, false);
      if (!guest.equals(peer) || accepted) throw new SecurityException();
      accepted = true;
   }

   synchronized Snapshot read(Peer peer) {
      check(peer, true);
      return new Snapshot(revision, List.copyOf(items));
   }

   synchronized void add(Peer peer, int expected, String title) {
      check(peer, true);
      if (expected != revision) throw new IllegalStateException();
      if (items.size() >= 64 || title == null || title.isBlank() || title.length() > 120
         || title.chars().anyMatch(Character::isISOControl)) throw new IllegalArgumentException();
      items.add(new Item(title.strip(), false));
      revision++;
   }

   synchronized void mark(Peer peer, int expected, int index, boolean done) {
      check(peer, true);
      if (expected != revision) throw new IllegalStateException();
      if (index < 0 || index >= items.size()) throw new IllegalArgumentException();
      items.set(index, new Item(items.get(index).title, done));
      revision++;
   }

   synchronized void close(Peer peer) {
      check(peer, false);
      closed = true;
      items.clear();
   }
}
