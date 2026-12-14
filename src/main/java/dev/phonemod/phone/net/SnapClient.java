package dev.phonemod.phone.net;

import com.google.gson.*;
import dev.phonemod.phone.Phone;
import dev.phonemod.phone.data.PhoneData;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Consumer;

/** SnapCraft relay protocol from NoxPhone 1.31.2, using Plus connection and media guards. */
public final class SnapClient {
   public record Snap(String id, String owner, String name, String media, boolean video, String caption, int seconds, long ts, boolean story) {}
   public record Sent(String id, boolean opened, boolean video, long ts) {}
   private static List<Snap> inbox = List.of(), stories = List.of();
   private static Map<String, Sent> sent = Map.of();
   private static Map<String, Integer> streaks = Map.of();
   private static Map<String, Long> streakEnds = Map.of();
   private static final Set<String> seenStories = new LinkedHashSet<>();
   private static final Set<String> consumed = new LinkedHashSet<>();
   private static boolean loaded;
   private static long lastRefresh;
   private record Pending(String cid, long session, long deadline, boolean story, int recipients, Consumer<String> done) {}
   private static Pending pending;
   private SnapClient() {}

   public static List<Snap> inbox() { return inbox; }
   public static List<Snap> stories() {
      long now = System.currentTimeMillis();
      return stories.stream().filter(s -> SnapRules.storyActive(s.ts, now)).toList();
   }
   public static Sent sent(String id) { return sent.get(id); }
   public static int streak(String id) { return streaks.getOrDefault(id, 0); }
   public static boolean expiring(String id) {
      long left = streakEnds.getOrDefault(id, 0L) - System.currentTimeMillis();
      return left > 0 && left < 4 * 3_600_000L;
   }
   public static boolean seen(Snap snap) { return seenStories.contains(snap.id); }
   public static boolean loaded() { return loaded; }
   public static boolean sending() { return pending != null; }

   private static String str(JsonObject j, String k, int max) {
      JsonElement e = j.get(k);
      if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isString()) return "";
      String s = e.getAsString();
      return s.length() <= max ? s : "";
   }
   private static long num(JsonObject j, String k, long fallback) {
      try { return j.get(k).getAsLong(); } catch (RuntimeException e) { return fallback; }
   }
   private static boolean bool(JsonObject j, String k) {
      try { return j.get(k).getAsBoolean(); } catch (RuntimeException e) { return false; }
   }
   private static JsonArray array(JsonObject j, String k) { return j.has(k) && j.get(k).isJsonArray() ? j.getAsJsonArray(k) : new JsonArray(); }
   private static JsonObject object(JsonObject j, String k) { return j.has(k) && j.get(k).isJsonObject() ? j.getAsJsonObject(k) : new JsonObject(); }
   private static boolean known(String id) { return MessageGuard.uuid(id) && PhoneData.get().contacts.containsKey(id); }
   private static boolean own(String id) { return id.equals(RelayClient.get().myUuid()); }
   private static Snap parse(JsonObject j, String owner, String name, boolean story) {
      String id = str(j, "id", 128), media = str(j, "media", 128), kind = str(j, "kind", 10);
      long ts = num(j, "ts", 0);
      if (!SnapRules.id(id) || !SnapRules.id(media) || !(kind.equals("photo") || kind.equals("video"))
          || !(known(owner) || story && own(owner)) || ts <= 0 || ts > System.currentTimeMillis() + 60_000L) return null;
      return new Snap(id, owner, name.isBlank() ? PhoneData.get().nameOf(owner) : SnapRules.caption(name), media, kind.equals("video"),
          SnapRules.caption(str(j, "cap", 80)), SnapRules.seconds((int)Math.clamp(num(j, "secs", 5), 1L, 60L)), ts, story);
   }
   public static void refresh() {
      RelayClient r = RelayClient.get();
      if (!r.connected() || lastRefresh != 0 && System.nanoTime() - lastRefresh < 2_000_000_000L) return;
      lastRefresh = System.nanoTime();
      long session = r.sessionId();
      r.sendForSession(session, RelayClient.msg("s_inbox"), null);
      r.sendForSession(session, RelayClient.msg("s_stories"), null);
   }
   public static void tick() {
      if (pending != null && (System.nanoTime() >= pending.deadline || !RelayClient.get().activeSession(pending.session)))
         finish("Send not confirmed. Check the chat before retrying.");
   }
   private static void finish(String error) {
      Pending p = pending;
      pending = null;
      if (p != null) p.done.accept(error);
      Phone.get().dirty();
   }
   public static void disconnect() {
      inbox = stories = List.of(); sent = Map.of(); streaks = Map.of(); streakEnds = Map.of();
      seenStories.clear(); consumed.clear(); loaded = false; lastRefresh = 0;
      finish("Connection closed");
   }
   public static void handle(JsonObject j, String type) {
      try {
         switch (type) {
            case "s_inbox" -> {
               if (!j.has("snaps") || !j.get("snaps").isJsonArray()) return;
               LinkedHashMap<String, Snap> next = new LinkedHashMap<>();
               int scanned = 0;
               for (JsonElement e : array(j, "snaps")) {
                  if (++scanned > 100) break;
                  if (!e.isJsonObject()) continue;
                  var o = e.getAsJsonObject();
                  Snap s = parse(o, str(o, "from", 36), str(o, "name", 64), false);
                  if (s != null && !consumed.contains(s.id)) next.putIfAbsent(s.id, s);
               }
               inbox = List.copyOf(next.values());
               Map<String, Sent> out = new HashMap<>();
               scanned = 0;
               for (JsonElement e : array(j, "sent")) {
                  if (++scanned > 200) break;
                  if (!e.isJsonObject()) continue;
                  var o = e.getAsJsonObject(); String to = str(o, "to", 36), id = str(o, "id", 128);
                  if (known(to) && SnapRules.id(id)) out.put(to, new Sent(id, bool(o, "opened"), "video".equals(str(o,"kind",10)), num(o,"ts",0)));
               }
               sent = Map.copyOf(out);
               Map<String,Integer> ns = new HashMap<>(); Map<String,Long> ne = new HashMap<>();
               JsonObject days = object(j,"streaks"), left = object(j,"streakLeft");
               for (String id : PhoneData.get().contacts.keySet()) {
                  long n = Math.clamp(num(days,id,0),0,100_000);
                  if (n > 0) { ns.put(id,(int)n); ne.put(id,System.currentTimeMillis()+Math.clamp(num(left,id,0),0,86_400_000)); }
               }
               streaks = Map.copyOf(ns); streakEnds = Map.copyOf(ne); loaded = true;
            }
            case "s_stories" -> {
               List<Snap> next = new ArrayList<>(); Set<String> ids = new HashSet<>(); int scanned = 0;
               for (JsonElement e : array(j,"stories")) {
                  if (++scanned > 200 || next.size() >= 300) break;
                  if (!e.isJsonObject()) continue;
                  JsonObject o = e.getAsJsonObject(); String owner = str(o,"uuid",36), name = str(o,"name",64);
                  int items = 0;
                  for (JsonElement item : array(o,"items")) {
                     if (++items > 30 || next.size() >= 300) break;
                     if (!item.isJsonObject()) continue;
                     Snap s = parse(item.getAsJsonObject(), owner, name, true);
                     if (s != null && SnapRules.storyActive(s.ts, System.currentTimeMillis()) && ids.add(s.id)) next.add(s);
                  }
               }
               stories = List.copyOf(next); seenStories.retainAll(ids);
            }
            case "s_new" -> {
               JsonObject o = object(j,"snap"); Snap s = parse(o,str(o,"from",36),str(o,"name",64),false);
               if (s == null || consumed.contains(s.id) || inbox.stream().anyMatch(x -> x.id.equals(s.id))) return;
               ArrayList<Snap> next = new ArrayList<>(inbox); next.add(s);
               if (next.size() > 100) next.removeFirst(); inbox = List.copyOf(next);
               long days = Math.clamp(num(j,"streak",0),0,100_000);
               if (days > 0) {
                  var ns = new HashMap<>(streaks); ns.put(s.owner,(int)days); streaks = Map.copyOf(ns);
                  var ne = new HashMap<>(streakEnds); ne.put(s.owner,System.currentTimeMillis()+Math.clamp(num(j,"left",0),0,86_400_000)); streakEnds = Map.copyOf(ne);
               }
               Phone.get().notify("SnapCraft", "New snap from " + s.name, null, "snap", () -> Phone.get().open("snap"));
            }
            case "s_opened" -> {
               String by = str(j,"by",36); Sent old = sent.get(by);
               if (old != null && old.id.equals(str(j,"id",128))) { var next = new HashMap<>(sent); next.put(by,new Sent(old.id,true,old.video,old.ts)); sent = Map.copyOf(next); }
            }
            case "s_sent" -> {
               Pending p = pending;
               if (p != null && SnapRules.ack(p.cid,p.session,str(j,"cid",128),RelayClient.get().sessionId())) {
                  long count = num(j,"count",0);
                  finish(count < p.recipients ? (p.story ? "Story sent; some friends were skipped" : "Some friends did not receive the snap") : null); lastRefresh = 0; refresh();
               }
            }
            // Screenshot notifications are advisory only; no promise of prevention or verified identity.
            case "s_shot" -> { if (known(str(j,"by",36))) Phone.get().notify("SnapCraft", "A friend reported a screenshot", null,"snap",null); }
         }
         Phone.get().dirty();
      } catch (RuntimeException malformed) { /* Reject a malformed snapshot without interrupting the relay. */ }
   }
   public static boolean viewed(Snap s) {
      RelayClient r = RelayClient.get();
      if (!r.connected() || !SnapRules.id(s.id) || !(known(s.owner) || s.story && own(s.owner))) return false;
      if (s.story && seenStories.contains(s.id)) return true;
      if (!s.story && consumed.contains(s.id)) return true;
      JsonObject o = RelayClient.msg(s.story ? "s_story_seen" : "s_open"); o.addProperty("id", s.id);
      if (s.story) o.addProperty("owner", s.owner);
      if (!r.sendForSession(r.sessionId(),o,null)) return false;
      if (s.story) seenStories.add(s.id);
      else { consumed.add(s.id); while (consumed.size()>512) consumed.remove(consumed.iterator().next()); inbox = inbox.stream().filter(x -> !x.id.equals(s.id)).toList(); }
      return true;
   }
   public static void send(Path file, boolean video, String caption, int seconds, Collection<String> to, boolean story, Consumer<String> done) {
      RelayClient r = RelayClient.get(); long session = r.sessionId();
      List<String> recipients = SnapRules.recipients(to,PhoneData.get().contacts.keySet(),r.myUuid());
      if (pending != null || !r.activeSession(session) || !story && recipients.isEmpty()) { done.accept("Choose a friend or story and connect first"); return; }
      try { if (!Files.isRegularFile(file) || Files.size(file) > 15L*1024*1024) { done.accept("Choose media smaller than 15 MiB"); return; } }
      catch (java.io.IOException e) { done.accept("Media unavailable"); return; }
      String cid = UUID.randomUUID().toString();
      Pending p = new Pending(cid,session,System.nanoTime()+90_000_000_000L,story,recipients.size(),done); pending = p;
      MediaClient.upload(file,(id,error)-> {
         if (pending != p) return;
         if (error != null || !SnapRules.id(id) || !r.activeSession(session)) { finish(error == null ? "Connection changed" : error); return; }
         // Recheck membership after the asynchronous upload, and never change the chosen roster silently.
         if (!SnapRules.recipients(recipients,PhoneData.get().contacts.keySet(),r.myUuid()).equals(recipients)) { finish("Contacts changed; choose recipients again"); return; }
         JsonObject o = RelayClient.msg("s_send"); o.addProperty("cid",cid); o.addProperty("kind",video ? "video" : "photo");
         o.addProperty("media",id); o.addProperty("cap",SnapRules.caption(caption)); o.addProperty("secs",SnapRules.seconds(seconds)); o.addProperty("story",story);
         JsonArray arr = new JsonArray(); for (String u : recipients) arr.add(u); o.add("to",arr);
         if (!r.sendForSession(session,o,null)) finish("Connection closed");
      });
   }
}
