package dev.phonemod.phone.net;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

final class SnapRules {
   private static final Pattern ID = Pattern.compile("[a-zA-Z0-9_-]{1,128}");
   static boolean id(String s) { return s != null && ID.matcher(s).matches(); }
   static String caption(String s) {
      if (s == null) return "";
      s = s.replaceAll("[\\p{Cntrl}]", " ");
      int end = Math.min(s.length(), 80);
      if (end > 0 && Character.isHighSurrogate(s.charAt(end - 1))) end--;
      return s.substring(0, end);
   }
   static int seconds(int n) { return Math.clamp(n, 1, 60); }
   static List<String> recipients(Collection<String> requested, Set<String> contacts, String me) {
      LinkedHashSet<String> result = new LinkedHashSet<>();
      for (String id : requested) {
         if (MessageGuard.uuid(id) && !id.equals(me) && contacts.contains(id)) result.add(id);
         if (result.size() == 32) break;
      }
      return List.copyOf(result);
   }
   static boolean storyActive(long ts, long now) { return ts > 0 && ts <= now && now - ts < 86_400_000L; }
   static boolean ack(String expected, long session, String received, long current) {
      return expected != null && Objects.equals(expected, received) && session == current;
   }
   private SnapRules() {}
}
