package dev.phonemod.phone.apps;

import dev.phonemod.phone.Phone;
import dev.phonemod.phone.Sounds;
import dev.phonemod.phone.call.CallManager;
import dev.phonemod.phone.data.PhoneData;
import dev.phonemod.phone.data.Settings;
import dev.phonemod.phone.media.*;
import dev.phonemod.phone.net.MediaClient;
import dev.phonemod.phone.net.RelayClient;
import dev.phonemod.phone.net.SnapClient;
import dev.phonemod.phone.render.BackView;
import dev.phonemod.phone.render.SelfieCam;
import dev.phonemod.phone.render.SelfieView;
import dev.phonemod.phone.ui.G;
import dev.phonemod.phone.ui.TextField;
import dev.phonemod.phone.ui.Theme;
import net.minecraft.client.Minecraft;
import java.nio.file.Path;
import java.util.*;

/** Snapchat-inspired camera, contact inbox, stories and local memories using shared Plus media. */
public final class SnapApp extends BaseApp {
   private enum Page { CAMERA, CHAT, STORIES, MEMORIES, COMPOSE, VIEWER }
   private static final int YELLOW = 0xffffeb00, BLACK = 0xff18191b, WHITE = 0xffffffff;
   private static final String[] FILTERS = {"Original", "Vivid", "Warm", "Cool", "Mono", "Noir"};
   private Page page = Page.CAMERA, returnPage = Page.CHAT;
   private final DynImage finder = new DynImage("snap_finder", true);
   private final TextField caption = new TextField("Add a caption");
   private final Set<String> selected = new LinkedHashSet<>();
   private ViewCapture.Feed feed;
   private volatile Images.Pixels pending;
   private volatile boolean recording;
   private volatile int filter;
   private boolean front, taking, story;
   private volatile boolean active;
   private volatile long generation;
   private long viewedAt, requestedAt, viewerSession = -1;
   private long observedSession = -1;
   private int seconds = 5;
   private Path chosen, viewingFile;
   private SnapClient.Snap viewing;
   private Video.Player player;
   private boolean loadFailed;
   private String notice = "";

   public SnapApp() { super("snap", "SnapCraft"); caption.maxLength = 80; }
   @Override public String description() { return "Camera, friends, snaps, stories and memories"; }
   @Override public int splashColor() { return YELLOW; }
   @Override public boolean fullscreen() { return true; }
   @Override public boolean lightStatusBar() { return page == Page.CAMERA || page == Page.VIEWER; }
   @Override public boolean takesAudioFocus() { return page == Page.CAMERA || page == Page.VIEWER && viewing != null && viewing.video(); }
   @Override public boolean typing() { return page == Page.COMPOSE && caption.focused; }
   @Override public boolean animates() { return page == Page.CAMERA || page == Page.VIEWER || typing() || moving(System.nanoTime()); }
   @Override public void onOpen() {
      active = true;
      SnapClient.refresh();
      if (page == Page.CAMERA) cameraStart();
   }
   @Override public void onClose() {
      active = false; generation++;
      cameraStop(); closeViewer();
      caption.focused = false;
      if (page == Page.VIEWER) page = returnPage;
      taking = false;
   }
   @Override public void tick() {
      RelayClient relay = RelayClient.get();
      if (relay.connected() && observedSession != relay.sessionId()) { observedSession = relay.sessionId(); SnapClient.refresh(); }
      if (page == Page.CAMERA) {
         if (CallManager.get().busy()) { cameraStop(); return; }
         if (feed == null && !taking) cameraStart();
         if (recording && Video.recordedMs() >= 15_000L) stopVideo(true);
      }
      if (page == Page.VIEWER && viewing != null) {
         if (!RelayClient.get().activeSession(viewerSession)) { go(returnPage); return; }
         if (viewedAt != 0 && !viewing.video() && System.nanoTime()-viewedAt >= viewing.seconds()*1_000_000_000L) go(returnPage);
         else if (viewedAt != 0 && player != null && player.ready && !player.playing() && player.position() >= player.durationMs()) go(returnPage);
      }
   }
   private void cameraStart() {
      if (!active || feed != null || CallManager.get().busy()) return;
      final long g = generation;
      SelfieView.camera = front;
      BackView.wanted = !front && SelfieCam.usable();
      BackView.fov = Minecraft.getInstance().options.fov().get().intValue();
      feed = ViewCapture.open(540, 960, 20, px -> {
         if (!active || generation != g) return;
         int f = filter;
         Images.Pixels filtered = CameraApp.process(px, f, false, false);
         if (!active || generation != g) return;
         pending = filtered;
         if (recording) Video.frame(() -> filtered);
      });
   }
   private void cameraStop() {
      if (feed == null && !recording && !taking) return;
      generation++;
      ViewCapture.cancelPhoto();
      if (recording) stopVideo(false);
      ViewCapture.close(feed); feed = null;
      SelfieView.camera = false; BackView.wanted = false;
      pending = null; finder.release(); taking = false;
   }
   private void go(Page p) {
      if (page == p) return;
      if (page == Page.CAMERA) cameraStop();
      if (page == Page.VIEWER) closeViewer();
      page = p; scroll = scrollTarget = 0; contentHeight = 0; caption.focused = false;
      if (p == Page.CAMERA) cameraStart();
      if (p == Page.CHAT || p == Page.STORIES) SnapClient.refresh();
      Phone.get().dirty();
   }
   private void compose(Path path) {
      chosen = path; selected.clear(); story = false; caption.text = ""; notice = "";
      go(Page.COMPOSE);
   }
   private void capture() {
      if (taking || recording || feed == null || CallManager.get().busy()) return;
      taking = true; long g = generation; int f = filter;
      if (Settings.get().cameraSounds) Sounds.play(Sounds.SHUTTER);
      ViewCapture.takePhoto(0.5625F, 1.0F, px -> {
         Path result = null;
         try { result = Photos.save(CameraApp.process(px, f, false, false)); } catch (Exception ignored) {}
         Path path = result;
         Minecraft.getInstance().execute(() -> {
            if (!active || g != generation) return;
            taking = false;
            if (path == null) notice = "Could not save photo"; else compose(path);
         });
      }, () -> Minecraft.getInstance().execute(() -> { if (g == generation) { taking = false; notice = "Camera unavailable"; } }));
   }
   private void toggleVideo() {
      if (recording) { stopVideo(true); return; }
      if (taking || feed == null || Video.recording() || CallManager.get().busy()) return;
      Video.start(); recording = Video.recording();
   }
   private void stopVideo(boolean preview) {
      if (!recording) return;
      recording = false; taking = preview; long g = generation;
      Video.stop(path -> {
         if (!active || g != generation) return;
         taking = false;
         if (path == null) notice = "Could not save video"; else if (preview) compose(path);
      });
   }
   private void chat(String id) {
      Phone.get().open("messages"); MessagesApp.INSTANCE.openThread(id);
   }
   private void openSnap(SnapClient.Snap s) {
      if (!RelayClient.get().connected()) { notice = "Connect to open snaps"; return; }
      returnPage = page;
      go(Page.VIEWER); viewing = s; viewerSession = RelayClient.get().sessionId(); requestedAt = System.nanoTime(); viewedAt = 0; loadFailed = false;
   }
   private void closeViewer() {
      if (player != null) { player.close(); player = null; }
      if (viewingFile != null) Images.forget(viewingFile);
      viewingFile = null; viewing = null; viewerSession = -1; viewedAt = requestedAt = 0; loadFailed = false;
   }
   private void send() {
      if (chosen == null || SnapClient.sending()) return;
      Path file = chosen; long g = generation;
      notice = "Sending...";
      SnapClient.send(file, Video.isVideo(file), caption.text, seconds, List.copyOf(selected), story, error -> {
         if (!active || generation != g || page != Page.COMPOSE || !Objects.equals(chosen, file)) {
            Phone.get().notify("SnapCraft", error == null ? "Snap sent" : error, null, "snap", null); return;
         }
         notice = error == null ? "Sent" : error;
         if (error == null) { chosen = null; go(Page.CHAT); }
         Phone.get().dirty();
      });
   }
   @Override protected void draw(G g, int mx, int my, float pt) {
      switch (page) {
         case CAMERA -> drawCamera(g);
         case CHAT -> drawChat(g);
         case STORIES -> drawStories(g);
         case MEMORIES -> drawMemories(g);
         case COMPOSE -> drawCompose(g);
         case VIEWER -> drawViewer(g);
      }
   }
   private void tabs(G g) {
      int y = G.H - 38, w = G.W / 4;
      boolean dark = page == Page.CAMERA;
      g.fill(0,y,G.W,38,dark ? BLACK : Theme.bg());
      Page[] ps = {Page.CHAT, Page.CAMERA, Page.STORIES, Page.MEMORIES};
      String[] labels = {"Chat", "Camera", "Stories", "Memories"};
      for (int i=0;i<ps.length;i++) {
         Page p=ps[i]; int x=i*w;
         if (page == p) g.round(x+2,y+3,w-4,24,9,YELLOW);
         g.center(labels[i],x+w/2f,y+11,page==p?BLACK:dark?WHITE:Theme.text(),0.63f);
         hit(x,y,w,28,()->go(p));
      }
   }
   private void drawCamera(G g) {
      g.fill(0,0,G.W,G.H,BLACK);
      contentHeight=0;
      Images.Pixels px = pending;
      if (px != null) { pending = null; finder.set(px.argb(),px.w(),px.h()); }
      int bottom=G.H-76;
      if (finder.ready() && feed != null) g.cover(finder.id,0,18,G.W,bottom-18,finder.width(),finder.height());
      else g.center(CallManager.get().busy()?"Camera busy in call":"Waiting for camera",G.W/2f,G.H/2f,WHITE,0.7f);
      g.round(8,23,66,18,8,YELLOW); g.center("SnapCraft",41,29,BLACK,0.8f);
      button(g,"Flip",G.W-44,23,36,18,BLACK,WHITE,()-> { if (!recording && !taking) { cameraStop(); front=!front; cameraStart(); } });
      button(g,FILTERS[filter],8,bottom-23,66,19,BLACK,WHITE,()->filter=(filter+1)%FILTERS.length);
      if (!notice.isBlank()) g.center(g.ellipsize(notice,G.W-16,0.64f),G.W/2f,bottom-38,WHITE,0.64f);
      if (recording) g.center("REC  "+(Video.recordedMs()/1000)+"s / 15s",G.W/2f,bottom-55,0xffff6666,0.8f);
      int cy=G.H-58; g.circle(G.W/2,cy,17,WHITE); g.circle(G.W/2,cy,13,recording?0xffff4444:YELLOW);
      hit(G.W/2-20,cy-20,40,40,()-> { if (recording) stopVideo(true); else capture(); });
      button(g,recording?"Stop":"Video",G.W-53,cy-9,45,18,BLACK,WHITE,this::toggleVideo);
      g.center(taking?"Saving...":"Local save",G.W/4f,cy-4,WHITE,0.5f);
      tabs(g);
   }
   private void header(G g,String title) {
      background(g); g.fill(0,18,G.W,33,YELLOW);
      g.bold(title,9,29,BLACK,1.2f);
      button(g,"Refresh",G.W-55,25,48,19,BLACK,WHITE,SnapClient::refresh);
      if (!RelayClient.get().connected()) g.center("Offline - local camera and memories",G.W/2f,54,Theme.sub(),0.55f);
      else if ((page == Page.CHAT || page == Page.STORIES) && !SnapClient.loaded()) g.center("Waiting for compatible relay",G.W/2f,54,Theme.sub(),0.62f);
      else if (!notice.isBlank()) g.center(g.ellipsize(notice,G.W-12,0.62f),G.W/2f,54,Theme.sub(),0.62f);
      viewTop=66; viewBottom=G.H-39;
   }
   private static boolean validContact(PhoneData.Person p) {
      if (p == null || p.name == null || p.name.isBlank() || p.uuid == null || p.uuid.length()!=36) return false;
      try { return p.id().toString().equalsIgnoreCase(p.uuid); } catch (IllegalArgumentException e) { return false; }
   }
   private List<PhoneData.Person> contacts() {
      return PhoneData.get().contacts.values().stream().filter(p->validContact(p))
          .sorted(Comparator.comparing(p->p.name,String.CASE_INSENSITIVE_ORDER)).toList();
   }
   private void drawChat(G g) {
      header(g,"Chat");
      button(g,"+ Add friends",8,65,G.W-16,21,Theme.card(),Theme.text(),()->Phone.get().open("contacts"));
      viewTop=91; int y=viewTop-(int)scroll; g.clip(0,viewTop,G.W,viewBottom-viewTop);
      for (var p:contacts()) {
         if (visible(y,42)) {
            var s=SnapClient.inbox().stream().filter(x->p.uuid.equals(x.owner())).findFirst().orElse(null);
            var sent=SnapClient.sent(p.uuid); int streak=SnapClient.streak(p.uuid);
            g.face(p.id(),p.name,8,y+7,27); g.bold(g.ellipsize(p.name,G.W-90,0.8f),42,y+7,Theme.text(),0.8f);
            String sub=s!=null?"New "+(s.video()?"video":"snap"):sent==null?"Chat":sent.opened()?"Opened":"Delivered";
            if (streak>=3) sub+="  "+streak+"d"+(SnapClient.expiring(p.uuid)?" !":"");
            g.text(g.ellipsize(sub,G.W-92,0.65f),42,y+21,s!=null?Theme.RED:Theme.sub(),0.65f);
            listHit(0,y,G.W-48,42,()-> { if(s!=null)openSnap(s);else chat(p.uuid); });
            g.round(G.W-43,y+10,35,20,8,YELLOW); g.center("Chat",G.W-25.5f,y+16,BLACK,0.7f);
            listHit(G.W-43,y+10,35,20,()->chat(p.uuid));
            g.hline(42,y+41,G.W-50,Theme.line());
         }
         y+=42;
      }
      g.unclip(); contentHeight=y+ (int)scroll-viewTop;
      if (contacts().isEmpty()) g.center("Add a friend to send snaps",G.W/2f,viewTop+20,Theme.sub(),0.75f);
      tabs(g);
   }
   private void drawStories(G g) {
      header(g,"Stories");
      button(g,"+ My Story",8,65,G.W-16,21,YELLOW,BLACK,()->go(Page.MEMORIES));
      viewTop=91; int y=viewTop-(int)scroll;
      g.clip(0,viewTop,G.W,viewBottom-viewTop);
      for (var s:SnapClient.stories()) {
         if (visible(y,44)) {
            g.round(6,y+3,G.W-12,39,10,Theme.card());
            g.circle(24,y+22,15,SnapClient.seen(s)?Theme.line():0xffac69ff);
            try {g.face(UUID.fromString(s.owner()),s.name(),12,y+10,24);}catch(IllegalArgumentException ignored){}
            g.bold(g.ellipsize(s.name(),G.W-60,0.85f),45,y+9,Theme.text(),0.85f);
            g.text((s.video()?"Video":"Photo")+"  "+ago(s.ts()),45,y+24,Theme.sub(),0.65f);
            listHit(6,y+3,G.W-12,39,()->openSnap(s));
         }
         y+=44;
      }
      g.unclip(); contentHeight=y+(int)scroll-viewTop;
      if(SnapClient.stories().isEmpty()) g.center("No recent stories",G.W/2f,viewTop+25,Theme.sub(),0.8f);
      tabs(g);
   }
   private void drawMemories(G g) {
      header(g,"Memories"); viewTop=66;
      List<Path> all=Photos.list(); int cols=Math.max(2,G.W/65), side=(G.W-8)/cols, y=viewTop-(int)scroll;
      g.clip(0,viewTop,G.W,viewBottom-viewTop);
      for (int i=0;i<all.size();i++) {
         int rowY=y+i/cols*side;
         if (!visible(rowY,side)) continue;
         Path path=all.get(i); int x=4+i%cols*side;
         g.round(x,rowY+2,side-3,side-3,5,Theme.card());
         DynImage image=Images.file(path,160);
         if (image!=null) g.cover(image.id,x,rowY+2,side-3,side-3,image.width(),image.height());
         if (Video.isVideo(path)) g.text("Video",x+4,rowY+side-13,WHITE,0.62f);
         listHit(x,rowY+2,side-3,side-3,()->compose(path));
      }
      g.unclip(); contentHeight=((all.size()+cols-1)/cols)*side;
      if(all.isEmpty())g.center("Take a photo or video first",G.W/2f,viewTop+25,Theme.sub(),0.75f);
      tabs(g);
   }
   private void drawCompose(G g) {
      background(g); g.fill(0,18,G.W,32,YELLOW); g.bold("Send to",9,29,BLACK,1.1f);
      button(g,"Back",G.W-43,25,35,18,BLACK,WHITE,()->go(Page.MEMORIES));
      if (chosen==null) { g.center("Choose a memory",G.W/2f,70,Theme.sub(),0.8f); return; }
      DynImage image=Images.file(chosen,320);
      int previewH=90, previewW=Math.min(72,G.W/2);
      g.round(8,55,previewW,previewH,6,Theme.card());
      if (image!=null)g.cover(image.id,8,55,previewW,previewH,image.width(),image.height());
      int x=previewW+14,w=G.W-x-8;
      g.text("Saved locally",x,59,Theme.sub(),0.65f);
      button(g,seconds+" sec",x,77,w,20,Theme.card(),Theme.text(),()->seconds=seconds==5?10:seconds==10?30:5);
      button(g,story?"Story selected":"+ My Story",x,103,w,23,story?YELLOW:Theme.card(),story?BLACK:Theme.text(),()->story=!story);
      caption.render(g,8,151,G.W-16,23,0.75f);
      g.center("Recipients or the relay may retain media",G.W/2f,177,Theme.sub(),0.46f);
      viewTop=190; viewBottom=G.H-52; int y=viewTop-(int)scroll;
      g.clip(0,viewTop,G.W,viewBottom-viewTop);
      for (var p:contacts()) {
         if(visible(y,30)) {
            g.face(p.id(),p.name,9,y+4,23); g.text(g.ellipsize(p.name,G.W-68,0.8f),39,y+10,Theme.text(),0.8f);
            boolean sel=selected.contains(p.uuid); g.circle(G.W-19,y+15,9,sel?YELLOW:Theme.line());
            if(sel)g.center("+",G.W-19,y+11,BLACK,0.8f);
            listHit(0,y,G.W,30,()-> {if(!selected.remove(p.uuid)&&selected.size()<32)selected.add(p.uuid);});
         }
         y+=30;
      }
      g.unclip(); contentHeight=y+(int)scroll-viewTop;
      g.center(g.ellipsize(notice,G.W-14,0.64f),G.W/2f,G.H-49,Theme.sub(),0.64f);
      button(g,SnapClient.sending()?"Sending...":"Send ("+selected.size()+(story?" + story":"")+")",8,G.H-33,G.W-16,24,YELLOW,BLACK,this::send);
   }
   private void drawViewer(G g) {
      g.fill(0,0,G.W,G.H,BLACK); contentHeight=0;
      SnapClient.Snap s=viewing;
      if(s==null || !RelayClient.get().activeSession(viewerSession))return;
      if (viewingFile==null && !loadFailed) viewingFile=MediaClient.get(s.media());
      boolean ready=false;
      if(viewingFile!=null) {
         if(s.video()) {
            if(player==null) player=new Video.Player(viewingFile,true,false);
            player.update();
            if(player.failed)loadFailed=true;
            if(player.ready && player.image()!=null){ ready=true; }
         } else {
            DynImage d=Images.rawFile(viewingFile,960);
            if(d!=null){ready=true;}
         }
      }
      if (viewedAt==0 && (MediaClient.gone(s.media()) || System.nanoTime()-requestedAt>120_000_000_000L)) loadFailed=true;
      if(ready && viewedAt==0 && SnapClient.viewed(s)) {viewedAt=System.nanoTime(); if(player!=null)player.play();}
      if (ready && viewedAt!=0) {
         if (player!=null) player.draw(g,0,20,G.W,G.H-50,true);
         else { DynImage d=Images.rawFile(viewingFile,960); if(d!=null)g.cover(d.id,0,20,G.W,G.H-50,d.width(),d.height()); }
      }
      if(!ready || viewedAt==0) {
         g.center(loadFailed?"Media unavailable":ready?"Waiting for relay":"Loading snap...",G.W/2f,G.H/2f,WHITE,0.8f);
         if(loadFailed)button(g,"Retry",G.W/2-32,G.H/2+20,64,20,YELLOW,BLACK,()-> { if(player!=null){player.close();player=null;} if(viewingFile!=null)Images.forget(viewingFile); MediaClient.retry(s.media(),true); viewingFile=null; loadFailed=false; requestedAt=System.nanoTime(); });
      }
      g.round(6,22,G.W-12,24,8,0xc018191b); g.text(g.ellipsize(s.name(),G.W-62,0.85f),13,30,WHITE,0.85f);
      button(g,"Close",G.W-48,25,37,18,YELLOW,BLACK,()->go(returnPage));
      if(!s.caption().isBlank()) {g.fill(0,G.H-65,G.W,30,0xb0000000);g.center(g.ellipsize(s.caption(),G.W-12,0.85f),G.W/2f,G.H-53,WHITE,0.85f);}
      if(viewedAt!=0 && !s.video()) {float fraction=Math.clamp(1f-(System.nanoTime()-viewedAt)/(s.seconds()*1_000_000_000f),0f,1f);g.fill(8,19,(int)((G.W-16)*fraction),2,YELLOW);}
   }
   @Override public boolean mouseClicked(double x,double y,int button) {if(page==Page.COMPOSE && caption.click(x,y))return true;return super.mouseClicked(x,y,button);}
   @Override public boolean keyPressed(int key,int mods) {return page==Page.COMPOSE && caption.key(key,mods) || super.keyPressed(key,mods);}
   @Override public boolean charTyped(char c) {return page==Page.COMPOSE && caption.chr(c) || super.charTyped(c);}
   @Override public boolean back() {
      if(page==Page.VIEWER){go(returnPage);return true;}
      if(page==Page.COMPOSE){go(Page.MEMORIES);return true;}
      if(page!=Page.CAMERA){go(Page.CAMERA);return true;}
      return false;
   }
}
