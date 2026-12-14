package dev.phonemod.phone.call;

import java.util.*;

/** Exact immutable audience approved by the caller and every invited participant. */
final class GroupCallRoster {
   private final Map<String,String> peers;
   private final Set<String> members;
   GroupCallRoster(Map<String,String> names, String me, String inviter, Set<String> expected, Set<String> contacts) {
      if (names.size()<2 || names.size()>8 || !names.containsKey(me) || !names.containsKey(inviter)) throw new IllegalArgumentException("Invalid group roster");
      for (String id:names.keySet()) {
         if (!validUuid(id) || !id.equals(me) && !contacts.contains(id)) throw new IllegalArgumentException("Unknown participant");
      }
      Map<String,String> remote = new LinkedHashMap<>(names); remote.remove(me);
      if (expected != null && !remote.keySet().equals(expected)) throw new IllegalArgumentException("Unexpected participant");
      remote.replaceAll((id,n)->safeName(n));
      peers=Collections.unmodifiableMap(remote); members=Set.copyOf(names.keySet());
   }
   static boolean validUuid(String id) {
      if(id==null || id.length()!=36) return false;
      try { return UUID.fromString(id).toString().equals(id); } catch(IllegalArgumentException ex) { return false; }
   }
   static String safeName(String name) {
      return name!=null && name.matches("[A-Za-z0-9_]{1,16}") ? name : "Player";
   }
   Set<String> peers() { return peers.keySet(); }
   List<String> names() { return List.copyOf(peers.values()); }
   String first() { return peers.keySet().iterator().next(); }
   boolean contains(String id) { return id!=null && members.contains(id); }
}
