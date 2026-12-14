package dev.phonemod.phone.net;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

/** Client-side input checks; relay authorization remains mandatory. */
final class MessageGuard {
   static final int MAX_MEMBERS = 32;
   private static final Pattern GROUP = Pattern.compile("[a-zA-Z0-9_-]{1,128}");

   static boolean uuid(String value) {
      if (value == null || value.length() != 36) return false;
      try { return UUID.fromString(value).toString().equalsIgnoreCase(value); }
      catch (IllegalArgumentException bad) { return false; }
   }

   static boolean groupId(String id) { return id != null && GROUP.matcher(id).matches(); }

   // Existing groups must not acquire new outbound recipients from an incoming message.
   // Future authoritative membership updates require an explicit authenticated protocol.
   static List<String> recipients(List<String> existing, List<String> incoming, String me, String from) {
      if (!uuid(from) || !uuid(me) || from.equalsIgnoreCase(me) || incoming.size() > MAX_MEMBERS) return null;
      LinkedHashSet<String> members = new LinkedHashSet<>();
      for (String id : incoming) {
         if (!uuid(id)) return null;
         members.add(UUID.fromString(id).toString());
      }
      if (!members.remove(UUID.fromString(me).toString()) || !members.contains(UUID.fromString(from).toString())) return null;
      if (existing != null) {
         if (existing.size() != members.size() || !members.containsAll(existing)) return null;
         return new ArrayList<>(existing);
      }
      return new ArrayList<>(members);
   }

   private MessageGuard() {}
}
