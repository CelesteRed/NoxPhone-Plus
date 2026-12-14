package dev.phonemod.phone.call;

import com.google.gson.JsonObject;
import dev.phonemod.phone.Phone;
import dev.phonemod.phone.Sounds;
import dev.phonemod.phone.apps.CallApp;
import dev.phonemod.phone.data.PhoneData;
import dev.phonemod.phone.data.Settings;
import dev.phonemod.phone.media.DynImage;
import dev.phonemod.phone.media.Images;
import dev.phonemod.phone.media.ViewCapture;
import dev.phonemod.phone.media.VoiceNotes;
import dev.phonemod.phone.net.Frames;
import dev.phonemod.phone.net.RelayClient;
import dev.phonemod.phone.render.SelfieView;
import java.util.UUID;
import java.util.List;
import java.util.Set;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;

public final class CallManager {
   private static final CallManager INSTANCE = new CallManager();
   public static final int VIDEO_W = 198;
   public static final int VIDEO_H = 352;
   private volatile CallManager.State state = CallManager.State.IDLE;
   private volatile String callId;
   private volatile boolean accepted;
   private volatile long session;
   private String peer;
   private String peerName;
   private boolean video;
   private boolean incoming;
   private long started;
   private long stateSince;
   private String endText;
   private boolean muted;
   private boolean speaker;
   private volatile boolean camOn;
   private boolean front;
   private boolean peerCam;
   private volatile boolean screenOffered, viewingScreen;
   private volatile long screenRevision;
   private record GroupSession(String id, long session, long rev, GroupCallRoster roster) {}
   private volatile GroupSession group;
   private volatile Set<String> requestedGroup;
   private volatile long ownStream, offeredStream;
   private volatile String offeredOwner;
   private boolean wantsShare, wantsView;
   private int screenSequence;
   public record ScreenTicket(String callId, long session, long rev, long stream) {}

   public boolean groupMode() { return group != null || requestedGroup != null; }
   public List<String> groupNames() { GroupSession g = group; return g == null ? List.of() : g.roster.names(); }
   public boolean groupAccepted() { return groupMode() && accepted; }
   public boolean sharingScreen() { return ownStream > 0; }
   public boolean requestingShare() { return wantsShare; }
   public boolean requestingView() { return wantsView; }
   public String screenOwnerName() {
      var p = offeredOwner == null ? null : PhoneData.get().contacts.get(offeredOwner);
      return p == null ? "Participant" : GroupCallRoster.safeName(p.name);
   }
   private boolean groupActive(GroupSession g) {
      return g != null && g == group && inCall() && accepted && RelayClient.get().secureGroups() && RelayClient.get().activeSession(g.session);
   }
   private JsonObject groupPacket(String type, GroupSession g) {
      JsonObject o = RelayClient.msg(type); o.addProperty("callId",g.id); o.addProperty("rev",g.rev); return o;
   }
   private boolean groupSend(String type, GroupSession g) { return RelayClient.get().sendForSession(g.session,groupPacket(type,g),null); }

   public ScreenTicket screenTicket() {
      GroupSession g=group; long stream=ownStream;
      return groupActive(g) && stream>0 ? new ScreenTicket(g.id,g.session,g.rev,stream) : null;
   }
   public boolean screenTicketValid(ScreenTicket t) { return t != null && t.equals(screenTicket()); }
   public void sendGroupScreen(ScreenTicket ticket, byte[] jpg) {
      if (!screenTicketValid(ticket) || jpg == null || jpg.length == 0 || jpg.length > 512*1024) return;
      JsonObject o=RelayClient.msg("pg_screen"); o.addProperty("callId",ticket.callId); o.addProperty("rev",ticket.rev);
      o.addProperty("stream",ticket.stream); o.addProperty("seq",screenSequence++);
      RelayClient.get().send(o,jpg,()->screenTicketValid(ticket));
   }
   public void toggleGroupShare() {
      GroupSession g=group;
      if (!groupActive(g)) return;
      if (ownStream>0 || wantsShare) { stopGroupShare(); return; }
      if (screenOffered) return;
      wantsShare=groupSend("pg_offer_screen",g);
      if (wantsShare) Phone.get().notify("Screen sharing","Only Calculator and Clock are shared. Put phone away to stop.",null,"phone",null);
   }
   private void stopGroupShare() {
      GroupSession g=group;
      boolean was=ownStream>0 || wantsShare;
      ownStream=0; wantsShare=false;
      if (was && g!=null) groupSend("pg_stop_screen",g);
   }

   static boolean allowVideo(boolean screen, boolean offered, boolean consent) {
      return screen == offered && (!screen || consent);
   }

   public boolean screenOffered() { return screenOffered; }
   public boolean viewingScreen() { return viewingScreen; }

   public synchronized void viewScreen(boolean enabled) {
      GroupSession g=group;
      if (g != null) {
         wantsView=enabled && groupActive(g) && screenOffered && offeredStream>0 && offeredOwner!=null;
         viewingScreen=false;
         if (offeredOwner!=null && offeredStream>0) {
            JsonObject o=groupPacket(wantsView ? "pg_view_screen" : "pg_unview_screen",g);
            o.addProperty("owner",offeredOwner); o.addProperty("stream",offeredStream);
            RelayClient.get().sendForSession(g.session,o,null);
         }
      } else viewingScreen = enabled && screenOffered && inCall();
      screenRevision++;
      pendingRemote = null;
      lastRemoteFrame = 0;
      remote.release();
   }
   private boolean peerMuted;
   private ViewCapture.Feed feed;
   private volatile AudioIO audio;
   private final DynImage remote = new DynImage("call_remote", true);
   private final DynImage self = new DynImage("call_self", true);
   private volatile Images.Pixels pendingRemote;
   private volatile Images.Pixels pendingSelf;
   private volatile long lastRemoteFrame;
   private final java.util.concurrent.atomic.AtomicBoolean decoding = new java.util.concurrent.atomic.AtomicBoolean();
   private int ringTicks;
   private SoundInstance ringing;
   private boolean logged;

   public static CallManager get() {
      return INSTANCE;
   }

   private CallManager() {
      RelayClient.get().setMediaSink(this::media);
   }

   public CallManager.State state() {
      return this.state;
   }

   public boolean inCall() {
      return this.state == CallManager.State.ACTIVE;
   }

   public boolean busy() {
      return this.state != CallManager.State.IDLE;
   }

   public String peer() {
      return this.peer;
   }

   public String peerName() {
      return this.peerName;
   }

   public boolean video() {
      return this.video;
   }

   public boolean incoming() {
      return this.incoming;
   }

   public boolean muted() {
      return this.muted;
   }

   public boolean speaker() {
      return this.speaker;
   }

   public boolean camOn() {
      return this.camOn;
   }

   public boolean front() {
      return this.front;
   }

   public boolean peerCam() {
      return (screenOffered ? viewingScreen : this.peerCam) && System.currentTimeMillis() - this.lastRemoteFrame < 3000L;
   }

   public boolean peerMuted() {
      return this.peerMuted;
   }

   public String endText() {
      return this.endText;
   }

   public String micProblem() {
      return this.audio == null ? null : this.audio.micProblem();
   }

   public String suppressionEngine() {
      return this.audio == null ? "Idle" : this.audio.suppressionEngine();
   }

   public String micStatus() {
      return this.audio == null ? "Idle" : this.audio.source();
   }

   public int bufferedMs() {
      return this.audio == null ? -1 : this.audio.bufferedMs();
   }

   public boolean capturing() {
      return this.audio != null && this.audio.capturing();
   }

   public float micLevel() {
      return this.audio == null ? 0 : this.audio.level();
   }

   public void press(boolean down) {
      if (this.audio != null) this.audio.press(down);
   }

   public String durationText() {
      if (this.state != CallManager.State.ACTIVE) {
         return "";
      } else {
         long s = (System.currentTimeMillis() - this.started) / 1000L;
         return String.format("%d:%02d", s / 60L, s % 60L);
      }
   }

   public DynImage remoteVideo() {
      Images.Pixels p = this.pendingRemote;
      if (p != null) {
         this.pendingRemote = null;
         this.remote.set(p.argb(), p.w(), p.h());
      }

      return this.remote.ready() ? this.remote : null;
   }

   public DynImage selfVideo() {
      Images.Pixels p = this.pendingSelf;
      if (p != null) {
         this.pendingSelf = null;
         this.self.set(p.argb(), p.w(), p.h());
      }

      return this.self.ready() && this.camOn ? this.self : null;
   }

   public void call(String uuid, String name, boolean withVideo) {
      if (this.state == CallManager.State.IDLE || this.state == CallManager.State.ENDED) {
         this.reset();
         this.callId = UUID.randomUUID().toString();
         this.session = RelayClient.get().sessionId();
         this.peer = uuid;
         this.peerName = name;
         this.video = withVideo;
         this.incoming = false;
         this.camOn = withVideo;
         this.setState(CallManager.State.OUTGOING);
         JsonObject o = RelayClient.msg("call");
         o.addProperty("to", uuid);
         o.addProperty("callId", this.callId);
         o.addProperty("video", withVideo);
         this.showCallApp(true);
         if (!RelayClient.get().send(o, null)) {
            this.end("No connection", false);
         }
      }
   }

   public void callGroup(List<String> participants) {
      if (state != State.IDLE && state != State.ENDED) return;
      if (!RelayClient.get().secureGroups()) {
         Phone.get().notify("Phone","Group calls require an updated TLS relay",null,"phone",null); return;
      }
      var ids = new LinkedHashSet<>(participants);
      if (ids.size()!=participants.size() || ids.isEmpty() || ids.size()>7 || ids.stream().anyMatch(id -> !GroupCallRoster.validUuid(id)
         || id.equals(RelayClient.get().myUuid()) || !PhoneData.get().contacts.containsKey(id))) {
         Phone.get().notify("Phone","Choose 1–7 mutual contacts",null,"phone",null); return;
      }
      reset(); requestedGroup=Set.copyOf(ids); callId=UUID.randomUUID().toString(); session=RelayClient.get().sessionId();
      peer=ids.iterator().next(); peerName="Secure group call"; video=false; incoming=false; camOn=false; setState(State.OUTGOING);
      JsonObject o=RelayClient.msg("pg_invite"); o.addProperty("callId",callId);
      var list=new com.google.gson.JsonArray(); ids.forEach(list::add); o.add("members",list);
      showCallApp(true);
      if (!RelayClient.get().sendForSession(session,o,null)) end("No connection",false);
   }

   public void answer() {
      if (this.state == CallManager.State.INCOMING) {
         if (group != null) {
            if (!accepted) { accepted=groupSend("pg_accept",group); if (!accepted) end("Call lost",false); else { Sounds.stop(ringing); ringing=null; } }
            return;
         }
         JsonObject o = RelayClient.msg("answer");
         o.addProperty("callId", this.callId);
         if (this.accepted) return;
         this.accepted = RelayClient.get().sessionId() == this.session && RelayClient.get().send(o, null);
         if (!this.accepted) {
            this.end("Call lost", false);
            return;
         }
         this.camOn = this.video;
         this.showCallApp(true);
      }
   }

   public void decline() {
      if (this.state == CallManager.State.INCOMING) {
         if (groupMode()) { hangUp(); return; }
         JsonObject o = RelayClient.msg("decline_call");
         o.addProperty("callId", this.callId);
         RelayClient.get().send(o, null);
         this.log(true, false, 0);
         this.end("Declined", true);
      } else {
         this.hangUp();
      }
   }

   public void hangUp() {
      if (this.state != CallManager.State.IDLE && this.state != CallManager.State.ENDED) {
         if (this.audio != null) this.audio.setMuted(true);
         if (groupMode()) {
            GroupSession g=group;
            if (g!=null) groupSend("pg_leave",g);
            else { JsonObject o=RelayClient.msg("pg_leave"); o.addProperty("callId",callId); o.addProperty("rev",1); RelayClient.get().sendForSession(session,o,null); }
         } else {
            JsonObject o = RelayClient.msg("hangup");
            o.addProperty("callId", this.callId);
            RelayClient.get().sendForSession(session,o,null);
         }
         if (this.state == CallManager.State.ACTIVE) {
            this.log(this.incoming, false, (int)((System.currentTimeMillis() - this.started) / 1000L));
         } else {
            this.log(this.incoming, false, 0);
         }

         this.end(this.state == CallManager.State.ACTIVE ? "Call ended" : "Cancelled", true);
      }
   }

   public void phoneAway() {
      stopGroupShare();
      if (viewingScreen || wantsView) viewScreen(false);
      if ((this.state == CallManager.State.ACTIVE || this.state == CallManager.State.OUTGOING) && this.camOn) {
         this.camOn = false;
         this.updateFeed();
         this.applyCameraView();
         this.sendState();
      }
   }

   public long stateSince() {
      return this.stateSince;
   }

   public void toggleMute() {
      this.muted = !this.muted;
      if (this.audio != null) {
         this.audio.setMuted(this.muted);
      }

      this.sendState();
   }

   public void toggleSpeaker() {
      this.speaker = !this.speaker;
      if (this.audio != null) {
         this.audio.setVolume(this.speaker ? 1.8F : 1.0F);
      }
   }

   public void toggleCamera() {
      if (groupMode()) return;
      this.camOn = !this.camOn;
      if (this.state == CallManager.State.ACTIVE) {
         this.updateFeed();
      }

      this.applyCameraView();
      this.sendState();
   }

   public void flip() {
      if (groupMode()) return;
      this.front = !this.front;
      this.applyCameraView();
   }

   static boolean directMembers(com.google.gson.JsonElement members, String peer) {
      if (!members.isJsonArray() || members.getAsJsonArray().size() != 1 || peer == null) return false;
      var entry = members.getAsJsonArray().get(0);
      if (!entry.isJsonObject()) return false;
      var id = entry.getAsJsonObject().get("uuid");
      return id != null && id.isJsonPrimitive() && peer.equals(id.getAsString());
   }

   public void handle(Frames.Frame f) {
      String id = f.str("callId");
      if (id == null || id.isBlank() || id.length() > 128) return;
      String var3 = f.type();
      if (var3.startsWith("pg_")) { handleGroup(f,id); return; }
      if (groupMode()) return;
      switch (var3) {
         case "ring":
            if (this.state != CallManager.State.IDLE && this.state != CallManager.State.ENDED) {
               return;
            }

            try {
               UUID.fromString(f.str("from"));
            } catch (IllegalArgumentException | NullPointerException invalid) {
               return;
            }
            if (f.str("fromName") == null) return;
            if (f.bool("group")) {
               JsonObject decline = RelayClient.msg("decline_call");
               decline.addProperty("callId", id);
               RelayClient.get().send(decline, null);
               Phone.get().notify("Phone", "Group calls are not supported yet", null, "phone", null);
               return;
            }
            this.reset();
            this.session = RelayClient.get().sessionId();
            this.callId = id;
            this.peer = f.str("from");
            this.peerName = f.str("fromName");
            this.video = f.bool("video");
            this.incoming = true;
            this.setState(CallManager.State.INCOMING);
            Phone p = Phone.get();
            if (p.mode() != Phone.Mode.AWAY) {
               p.open(CallApp.INSTANCE);
            }
         case "ringing":
         default:
            break;
         case "adding":
         case "joined":
            if (id.equals(this.callId) && ("adding".equals(var3) || !java.util.Objects.equals(peer, f.str("uuid")))) {
               hangUp();
               Phone.get().notify("Phone", "Call changed to a group", null, "phone", null);
            }
            break;
         case "answered":
            if (!mayStart(this.state, this.accepted, this.callId, id)
               || !RelayClient.get().connected() || this.session != RelayClient.get().sessionId()) {
               return;
            }

            if (f.json().has("members") && !directMembers(f.json().get("members"), peer)) {
               hangUp();
               return;
            }
            this.setState(CallManager.State.ACTIVE);
            this.started = System.currentTimeMillis();
            this.startMedia();
            break;
         case "call_fail": {
            if (!id.equals(this.callId)) {
               return;
            }

            String r = f.str("reason");
            String var13 = r == null ? "" : r;

            String text = switch (var13) {
               case "offline" -> this.peerName + " is offline";
               case "busy" -> this.peerName + " is on another call";
               case "not_contact" -> "Not in your contacts";
               default -> "Call failed";
            };
            this.log(false, false, 0);
            this.end(text, true);
            break;
         }
         case "hangup":
            if (!id.equals(this.callId)) {
               return;
            }

            if (this.audio != null) this.audio.setMuted(true);
            String r = f.str("reason");
            if (this.state == CallManager.State.INCOMING) {
               this.log(true, true, 0);
            } else if (this.state == CallManager.State.ACTIVE) {
               this.log(this.incoming, false, (int)((System.currentTimeMillis() - this.started) / 1000L));
            } else {
               this.log(this.incoming, false, 0);
            }

            String who = r == null ? "" : r;

            String text = switch (who) {
               case "declined" -> "Declined";
               case "missed" -> this.incoming ? "Missed call" : "No answer";
               case "disconnected" -> "Call lost";
               case "cancelled" -> "Missed call";
               default -> "Call ended";
            };
            if (this.state == CallManager.State.INCOMING && this.incoming) {
               who = this.peerName;
               String from = this.peer;
               Phone.get().notify(who, "Missed " + (this.video ? "FaceTime" : "call"), UUID.fromString(from), "phone", () -> Phone.get().open("phone"));
            }

            this.end(text, false);
            break;
         case "cstate":
            if (!id.equals(this.callId)) {
               return;
            }

            if (f.str("from") != null && !f.str("from").equals(peer)) return;
            if (screenOffered != f.bool("share")) {
               screenOffered = f.bool("share");
               viewScreen(false);
            }
            this.peerCam = f.bool("cam");
            this.peerMuted = f.bool("mute");
      }
   }

   private void handleGroup(Frames.Frame f, String id) {
      if (!RelayClient.get().secureGroups() || !GroupCallRoster.validUuid(id)) return;
      long currentSession=RelayClient.get().sessionId();
      if ("pg_offer".equals(f.type())) {
         if (group!=null && id.equals(callId)) return;
         boolean initiated=requestedGroup!=null && state==State.OUTGOING && id.equals(callId) && session==currentSession;
         long rev;
         try { rev=Long.parseLong(f.str("rev")); } catch (RuntimeException invalid) { return; }
         if (rev!=1) return;
         try {
            if (!initiated && state!=State.IDLE && state!=State.ENDED || !Phone.get().inWorld()) throw new IllegalArgumentException();
            String me=RelayClient.get().myUuid(), inviter=f.str("from");
            if (initiated != java.util.Objects.equals(me,inviter)) throw new IllegalArgumentException();
            var array=f.json().getAsJsonArray("members");
            if (array==null || array.size()<2 || array.size()>8) throw new IllegalArgumentException();
            Map<String,String> names=new LinkedHashMap<>();
            for (var element:array) {
               var member=element.getAsJsonObject(); String uid=member.get("uuid").getAsString();
               var contact=PhoneData.get().contacts.get(uid);
               String name=contact==null ? member.get("name").getAsString() : contact.name;
               if (names.putIfAbsent(uid,GroupCallRoster.safeName(name))!=null) throw new IllegalArgumentException();
            }
            GroupCallRoster roster=new GroupCallRoster(names,me,inviter,initiated?requestedGroup:null,PhoneData.get().contacts.keySet());
            reset(); group=new GroupSession(id,currentSession,rev,roster); callId=id; session=currentSession;
            peer=roster.first(); peerName="Secure group call"; incoming=!initiated; video=false; camOn=false; setState(State.INCOMING);
            if (initiated) showCallApp(true);
            else if (Phone.get().mode()!=Phone.Mode.AWAY) Phone.get().open(CallApp.INSTANCE);
         } catch (RuntimeException invalid) {
            JsonObject o=RelayClient.msg("pg_leave"); o.addProperty("callId",id); o.addProperty("rev",rev);
            RelayClient.get().sendForSession(currentSession,o,null);
            if(initiated) end("Invalid group roster",false);
         }
         return;
      }
      if (!id.equals(callId) || session!=currentSession || !groupMode()) return;
      if ("pg_end".equals(f.type())) {
         String reason=f.str("reason"); end(reason==null||reason.length()>100?"Group call ended":reason,true); return;
      }
      GroupSession g=group;
      if (g==null) return;
      long rev; try { rev=Long.parseLong(f.str("rev")); } catch (RuntimeException invalid) { return; }
      if (rev!=g.rev) return;
      if ("pg_ready".equals(f.type())) {
         if (state!=State.INCOMING || !accepted) return;
         setState(State.ACTIVE); started=System.currentTimeMillis(); startMedia(); return;
      }
      if (!groupActive(g)) return;
      String from=f.str("from");
      if (!g.roster.contains(from)) return;
      boolean own=from.equals(RelayClient.get().myUuid());
      long stream=0;
      if (!"pg_screen_stop".equals(f.type())) {
         try { stream=Long.parseLong(f.str("stream")); } catch (RuntimeException invalid) { return; }
         if (stream<=0) return;
      }
      switch (f.type()) {
         case "pg_screen_offer" -> {
            if (own) {
               if (!wantsShare) { groupSend("pg_stop_screen",g); return; }
               wantsShare=false; ownStream=stream; screenSequence=0;
            } else {
               wantsShare=false;
               if (screenOffered && (!from.equals(offeredOwner)||stream!=offeredStream)) viewScreen(false);
               offeredOwner=from; offeredStream=stream; screenOffered=true;
            }
         }
         case "pg_screen_view" -> {
            if (!own && from.equals(offeredOwner) && stream==offeredStream && wantsView && f.bool("view")) {
               viewingScreen=true; screenRevision++; pendingRemote=null; lastRemoteFrame=0;
            }
         }
         case "pg_screen_stop" -> {
            if (own) { ownStream=0; wantsShare=false; }
            else if (from.equals(offeredOwner)) {
               wantsView=viewingScreen=screenOffered=false; offeredOwner=null; offeredStream=0; screenRevision++;
               pendingRemote=null; lastRemoteFrame=0; remote.release();
            }
         }
         default -> { }
      }
   }

   static boolean mayStart(State state, boolean accepted, String expected, String id) {
      return id != null && id.equals(expected) && (state == State.OUTGOING || state == State.INCOMING && accepted);
   }

   public void relayLost() {
      if (VoiceNotes.recording()) VoiceNotes.cancel();
      if (this.state == CallManager.State.ACTIVE || this.state == CallManager.State.OUTGOING || this.state == CallManager.State.INCOMING) {
         this.end("Call lost", false);
      }
   }

   private void media(Frames.Frame f) {
      if (f.type().startsWith("pg_")) { groupMedia(f); return; }
      if (groupMode() || !RelayClient.get().activeSession(session)) return;
      String id = f.str("callId");
      if (id != null && id.equals(this.callId) && this.state == CallManager.State.ACTIVE) {
         if (f.str("from") != null && !f.str("from").equals(peer)) return;
         if (f.type().equals("a")) {
            AudioIO a = this.audio;
            if (a != null) {
               try {
                  if ("o".equals(f.str("c"))) a.playOpus(Integer.parseInt(f.str("s")), f.data());
                  else a.play(f.data(), f.json().has("r") ? Integer.parseInt(f.str("r")) : 16000);
               } catch (NumberFormatException ignored) {
                  // A malformed media packet must not disconnect the relay.
               }
            }
         } else if (f.type().equals("v") && f.data() != null && f.data().length > 0 && f.data().length <= 2097152) {
            boolean screen = f.json().has("scr");
            long revision = screenRevision;
            if (!allowVideo(screen, screenOffered, viewingScreen) || !RelayClient.get().mediaAllowed(id)) return;
            if (!decoding.compareAndSet(false, true)) return;
            byte[] jpg = f.data();
            Images.WORKER.submit(() -> {
               try {
                  Images.Pixels pixels = Images.pixels(Images.decode(jpg, 1280));
                  synchronized (CallManager.this) {
                     if (revision == screenRevision && inCall() && id.equals(callId)) {
                        pendingRemote = pixels;
                        lastRemoteFrame = System.currentTimeMillis();
                     }
                  }
               } catch (Exception var3x) {
               } finally {
                  decoding.set(false);
               }
            });
         }
      }
   }

   private void groupMedia(Frames.Frame f) {
      GroupSession g=group;
      if (!groupActive(g) || !g.id.equals(f.str("callId"))) return;
      String from=f.str("from");
      if (from == null || !g.roster.peers().contains(from)) return;
      try {
         if (Long.parseLong(f.str("rev"))!=g.rev) return;
         int seq=Integer.parseInt(f.str("seq")); if(seq<0) return;
         if ("pg_audio".equals(f.type())) {
            AudioIO a=audio; if(a!=null) a.playGroupOpus(from,seq,f.data());
         } else if ("pg_screen".equals(f.type()) && viewingScreen && from.equals(offeredOwner)
            && Long.parseLong(f.str("stream"))==offeredStream && f.data().length>0 && f.data().length<=512*1024) {
            long revision=screenRevision;
            if (!decoding.compareAndSet(false,true)) return;
            try {
               Images.WORKER.submit(()->{
                  try {
                     Images.Pixels pixels=Images.pixels(Images.decode(f.data(),1280));
                     synchronized(CallManager.this) {
                        if(groupActive(g) && viewingScreen && revision==screenRevision) { pendingRemote=pixels; lastRemoteFrame=System.currentTimeMillis(); }
                     }
                  } catch(Exception ignored) {} finally { decoding.set(false); }
               });
            } catch(RuntimeException unavailable) { decoding.set(false); }
         }
      } catch(RuntimeException invalid) { }
   }

   public void tick() {
      if (groupMode() && (state==State.INCOMING || state==State.OUTGOING) && System.currentTimeMillis()-stateSince>50_000L) { hangUp(); return; }
      if (this.state == CallManager.State.INCOMING) {
         if (!accepted && this.ringTicks++ % 10 == 0) {
            this.ring(true);
         }
      } else if (this.state == CallManager.State.OUTGOING) {
         if (this.ringTicks++ % 80 == 0) {
            Sounds.stop(this.ringing);
            this.ringing = null;
            this.ring(false);
         }
      } else if (this.state == CallManager.State.ENDED && System.currentTimeMillis() - this.stateSince > 2200L) {
         this.state = CallManager.State.IDLE;
         if (Phone.get().current() == CallApp.INSTANCE) {
            Phone.get().back();
         }
      }

      if (this.camOn && (this.state == CallManager.State.ACTIVE || this.state == CallManager.State.OUTGOING)) {
         Minecraft mc = Minecraft.getInstance();
         if (!mc.options.getCameraType().isFirstPerson()) {
            this.phoneAway();
         }
      }

      SelfieView.call = this.state == CallManager.State.ACTIVE && this.camOn && this.front;
   }

   private void ring(boolean in) {
      if (!Sounds.playing(this.ringing)) {
         this.ringing = in ? Sounds.startRingtone(this.peer) : Sounds.start(Sounds.DIALING, 1.0F, 0.5F);
      }
   }

   private void setState(CallManager.State s) {
      if (s != this.state) {
         Sounds.stop(this.ringing);
         this.ringing = null;
         if (s == CallManager.State.ACTIVE) {
            Sounds.play(Sounds.CONNECT);
         }

         if (s == CallManager.State.ENDED && (this.state == CallManager.State.ACTIVE || this.state == CallManager.State.OUTGOING)) {
            Sounds.play(Sounds.END);
         }
      }

      this.state = s;
      this.stateSince = System.currentTimeMillis();
      this.ringTicks = 0;
   }

   private void showCallApp(boolean focus) {
      Phone p = Phone.get();
      if (focus) {
         p.focus();
      }

      p.open(CallApp.INSTANCE);
   }

   private void startMedia() {
      String id = this.callId;
      long connection = this.session;
      VoiceNotes.cancel();
      GroupSession g=group;
      this.audio = new AudioIO(() -> this.inCall() && id.equals(this.callId) && RelayClient.get().mediaAllowed(id) && RelayClient.get().connected()
         && connection == RelayClient.get().sessionId() && (g==null || groupActive(g)), (seq, opus) -> {
         JsonObject o = g==null ? RelayClient.msg("a") : groupPacket("pg_audio",g);
         o.addProperty("callId", id);
         if(g==null) { o.addProperty("c", "o"); o.addProperty("s", seq); }
         else o.addProperty("seq",seq);
         AudioIO active = this.audio;
         if (active != null && this.inCall() && id.equals(this.callId) && connection == RelayClient.get().sessionId()) {
            BooleanSupplier permission=active.permission();
            if (permission == null) return;
            RelayClient.get().send(o, opus, () -> permission.getAsBoolean() && (g==null || groupActive(g)));
         }
      }, g==null ? null : g.roster.peers());
      this.audio.setMuted(this.muted);
      this.audio.setVolume(this.speaker ? 1.8F : 1.0F);
      this.audio.start();
      this.updateFeed();
      this.applyCameraView();
      this.sendState();
   }

   private void updateFeed() {
      if (this.camOn && this.feed == null) {
         String id = this.callId;
         this.feed = ViewCapture.open(720, 1280, Settings.get().performance ? 10 : 15, px -> {
            if (!inCall() || !camOn || !id.equals(callId) || !RelayClient.get().mediaAllowed(id)) return;
            this.pendingSelf = px;

            try {
               byte[] jpg = Images.jpeg(Images.fromPixels(px.argb(), px.w(), px.h()), 0.85F);
               JsonObject o = RelayClient.msg("v");
               o.addProperty("callId", id);
               RelayClient.get().send(o, jpg, () -> this.inCall() && this.camOn && id.equals(this.callId) && RelayClient.get().mediaAllowed(id));
            } catch (Exception var5) {
            }
         });
      } else if (!this.camOn && this.feed != null) {
         ViewCapture.close(this.feed);
         this.feed = null;
      }
   }

   private void applyCameraView() {
      SelfieView.call = this.state == CallManager.State.ACTIVE && this.camOn && this.front;
   }

   private void sendState() {
      if (groupMode()) return;
      if (this.state == CallManager.State.ACTIVE) {
         JsonObject o = RelayClient.msg("cstate");
         o.addProperty("callId", this.callId);
         o.addProperty("cam", this.camOn);
         o.addProperty("mute", this.muted);
         RelayClient.get().send(o, null);
      }
   }

   private void end(String text, boolean local) {
      clearGroup();
      screenOffered = false;
      viewScreen(false);
      this.accepted = false;
      this.endText = text;
      if (this.audio != null) {
         this.audio.stop();
         this.audio = null;
      }

      ViewCapture.close(this.feed);
      this.feed = null;
      CallManager.State before = this.state;
      this.setState(CallManager.State.ENDED);
      this.applyCameraView();
      Phone ph = Phone.get();
      if ((before == CallManager.State.ACTIVE || before == CallManager.State.OUTGOING) && ph.mode() != Phone.Mode.AWAY && ph.current() != CallApp.INSTANCE) {
         ph.open(CallApp.INSTANCE);
      }

      if (before == CallManager.State.INCOMING && !local && Phone.get().current() != CallApp.INSTANCE) {
         this.state = CallManager.State.IDLE;
      }
   }

   private void clearGroup() {
      ownStream=offeredStream=0; wantsShare=wantsView=false; offeredOwner=null; screenSequence=0;
      group=null; requestedGroup=null;
   }

   private void reset() {
      clearGroup();
      screenOffered = false;
      viewScreen(false);
      this.accepted = false;
      this.muted = this.speaker = this.front = this.peerCam = this.peerMuted = false;
      this.camOn = false;
      this.endText = null;
      this.pendingRemote = this.pendingSelf = null;
      this.lastRemoteFrame = 0L;
      this.remote.release();
      this.self.release();
   }

   private void log(boolean wasIncoming, boolean missed, int seconds) {
      if (this.peer != null && !groupMode()) {
         PhoneData.CallEntry e = new PhoneData.CallEntry();
         e.uuid = this.peer;
         e.name = this.peerName;
         e.ts = System.currentTimeMillis();
         e.incoming = wasIncoming;
         e.video = this.video;
         e.missed = missed;
         e.seconds = seconds;
         PhoneData.get().logCall(e);
         this.logged = true;
      }
   }

   public static enum State {
      IDLE,
      OUTGOING,
      INCOMING,
      ACTIVE,
      ENDED;
   }
}
