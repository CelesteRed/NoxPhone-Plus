package dev.phonemod.phone.apps;

import dev.phonemod.phone.Ids;
import dev.phonemod.phone.Phone;
import dev.phonemod.phone.call.CallManager;
import dev.phonemod.phone.data.Settings;
import dev.phonemod.phone.media.DynImage;
import dev.phonemod.phone.ui.G;
import java.util.UUID;
import net.minecraft.resources.Identifier;

public final class CallApp extends BaseApp {
   public static final CallApp INSTANCE = new CallApp();
   private static final float MIN_V = 0.2F;
   private static final float MAX_V = 3.0F;
   private boolean volumeOpen;
   private boolean dragging;
   private long volumeAt;
   private int sliderX;
   private int sliderW;
   private int sliderY;
   private int sliderH;

   private CallApp() {
      super("call", "Call");
   }

   @Override
   public Identifier icon() {
      return Ids.of("textures/app/phone.png");
   }

   @Override
   public boolean fullscreen() {
      CallManager cm = CallManager.get();
      return cm.state() == CallManager.State.ACTIVE && cm.peerCam();
   }

   @Override
   public boolean lightStatusBar() {
      return true;
   }

   @Override
   public void onClose() {
      if (CallManager.get().viewingScreen() || CallManager.get().requestingView()) CallManager.get().viewScreen(false);
   }

   @Override
   protected void draw(G g, int mx, int my, float pt) {
      CallManager cm = CallManager.get();
      if (cm.peer() == null) {
         g.fill(0, 0, G.W, G.H, -15724526);
      } else {
         UUID peer = UUID.fromString(cm.peer());
         DynImage remote = cm.state() == CallManager.State.ACTIVE && cm.peerCam() ? cm.remoteVideo() : null;
         if (remote != null) {
            if (cm.viewingScreen()) {
               g.fill(0, 0, G.W, G.H, 0xff000000);
               float scale = Math.min((float)G.W / remote.width(), (float)G.H / remote.height());
               float w = remote.width() * scale, h = remote.height() * scale;
               g.image(remote.id, (G.W - w) / 2, (G.H - h) / 2, w, h, remote.width(), remote.height());
            } else g.cover(remote.id, 0, 0, G.W, G.H, remote.width(), remote.height());
            g.fill(0, 0, G.W, 60, 1426063360);
         } else {
            for (int y = 0; y < G.H; y += 4) {
               float t = (float)y / G.H;
               g.fill(0, y, G.W, 4, lerp(-14012873, -15395044, t));
            }

            float pulse = cm.state() != CallManager.State.INCOMING && cm.state() != CallManager.State.OUTGOING
               ? 1.0F
               : 1.0F + 0.025F * (float)Math.sin(System.currentTimeMillis() / 260.0);
            int sz = Math.round(76.0F * pulse);
            if (cm.state() == CallManager.State.ENDED) {
               float a = Math.min(1.0F, (float)(System.currentTimeMillis() - cm.stateSince()) / 1800.0F);
               sz = Math.round(76.0F * (1.0F - 0.06F * a));
            }

            if (cm.groupMode()) {
               int row=90;
               for (String n:cm.groupNames()) {
                  g.center(g.ellipsize(n,G.W-24,0.7F),G.W/2f,row,-1,0.7F); row+=14;
               }
            } else g.faceSquare(peer, cm.peerName(), G.W / 2 - sz / 2, 96 + (76 - sz) / 2, sz);
         }

         g.center(g.ellipsize(cm.peerName(), G.W - 40, 1.25F), G.W / 2.0F, 34.0F, -1, 1.25F);
         g.center(this.statusText(cm), G.W / 2.0F, 52.0F, -570425345, 0.7F);
         if (cm.peerMuted() && cm.state() == CallManager.State.ACTIVE) {
            g.center("muted", G.W / 2.0F, 80.0F, -24822, 0.6F);
         }

         String mic = cm.micProblem();
         if (mic != null && cm.state() == CallManager.State.ACTIVE) {
            g.center(mic, G.W / 2.0F, 64.0F, -38037, 0.55F);
            g.round(G.W / 2 - 18, 74, 36, 2, 1, 0x44FFFFFF);
            int level = Math.round(cm.micLevel() * 36);
            if (level > 0) g.round(G.W / 2 - 18, 74, level, 2, 1, -13318311);
         }

         DynImage self = cm.state() != CallManager.State.ACTIVE && cm.state() != CallManager.State.OUTGOING ? null : cm.selfVideo();
         if (self != null) {
            g.round(G.W - 50, 22, 42, 74, 6, -16777216);
            g.cover(self.id, G.W - 49, 23, 40, 72, self.width(), self.height());
         }

         if (cm.state() == CallManager.State.INCOMING) {
            if (cm.groupMode()) g.center(cm.groupAccepted() ? "Waiting for everyone" : "Accept this exact audience",G.W/2f,G.H-110,-1,0.6F);
            this.circleButton(g, 42, G.H - 58, 23, -50384, "decline", "Decline", cm::decline);
            if (!cm.groupAccepted()) this.circleButton(g, G.W - 42, G.H - 58, 23, -13577896, cm.video() ? "camera" : "accept", "Accept", cm::answer);
         } else if (cm.state() != CallManager.State.ENDED) {
            int y = G.H - 118;
            if (cm.inCall() && cm.screenOffered()) {
               boolean viewing=cm.viewingScreen() || cm.requestingView();
               if (cm.groupMode()) g.center(cm.screenOwnerName()+" offers screen",G.W/2f,y-56,-1,0.55F);
               this.button(g, viewing ? "Stop viewing" : "View screen", G.W / 2 - 43, y - 42, 86, 18,
                  0xff1676ef, -1, () -> cm.viewScreen(!viewing));
            }
            if (cm.groupMode() && cm.inCall() && !cm.screenOffered()) {
               boolean sharing=cm.sharingScreen() || cm.requestingShare();
               this.button(g, sharing ? "Stop sharing" : "Share phone screen", G.W/2-52,y-36,104,18,
                  sharing ? 0xffcc4444 : 0xff1676ef,-1,cm::toggleGroupShare);
            }
            int gap = (G.W - 44) / 4;
            this.toggle(g, 22, y, "mute", "mute", cm.muted(), cm::toggleMute);
            this.toggle(g, 22 + 1 * gap, y, "speaker", "speaker", cm.speaker(), cm::toggleSpeaker);
            if (!cm.groupMode()) {
               this.toggle(g, 22 + 2 * gap, y, "camera", "camera", cm.camOn(), cm::toggleCamera);
               this.toggle(g, 22 + 3 * gap, y, "flip", "flip", cm.front(), cm::flip);
            }
            if (!cm.groupMode()) this.toggle(g, 22 + 4 * gap, y, "message", "message", false, () -> {
               String p = cm.peer();
               Phone.get().open("messages");
               MessagesApp.INSTANCE.openThread(p);
            });
            this.circleButton(g, G.W / 2, G.H - 52, 18, -50384, "end", "end", cm::hangUp);
            int vx = G.W / 2 + 40;
            int vy = G.H - 52;
            long now = System.currentTimeMillis();
            float t = Math.min(1.0F, (float)(now - this.volumeAt) / 240.0F);
            float ve = this.volumeOpen ? 1.0F - (1.0F - t) * (1.0F - t) * (1.0F - t) : 1.0F - t * t;
            if (!this.volumeOpen && t >= 1.0F) {
               ve = 0.0F;
            }

            if (ve > 0.01F) {
               int pw = 20;
               int full = 96;
               int ph = Math.round(20.0F + (full - 20) * ve);
               int px = vx - pw / 2;
               int py = vy + 10 - ph;
               g.round(px - 1, py - 1, pw + 2, ph + 2, 11, 1728053247);
               g.round(px, py, pw, ph, 10, -265540562);
               float v = Settings.get().callVolume;
               float f = (v - 0.2F) / 2.8F;
               int fh = Math.round((ph - 4) * f);
               if (fh > 0) {
                  g.round(px + 2, py + ph - 2 - fh, pw - 4, fh, 8, Math.round(255.0F * ve) << 24 | 16777215);
               }

               if (ve > 0.8F) {
                  g.center(Math.round(v * 100.0F) + "%", vx, py - 9, -570425345, 0.5F);
               }

               this.sliderX = px;
               this.sliderW = pw;
               this.sliderY = py + 2;
               this.sliderH = ph - 4;
               if (this.volumeOpen) {
                  this.hit(px, py, pw, ph, () -> {});
               }
            } else {
               this.sliderH = 0;
            }

            g.circle(vx, vy, 10, this.volumeOpen ? -1 : 1442840575);
            g.image(Ids.of("textures/ui/speaker.png"), vx - 6, vy - 6, 12.0F, 12.0F, 64, 64, this.volumeOpen ? -16777216 : -1);
            this.hit(vx - 12, vy - 12, 24, 24, () -> {
               this.volumeOpen = !this.volumeOpen;
               this.volumeAt = System.currentTimeMillis();
            });
         }
      }
   }

   private void setVolumeAt(double y) {
      if (this.sliderH > 0) {
         float f = (float)Math.max(0.0, Math.min(1.0, (this.sliderY + this.sliderH - y) / this.sliderH));
         Settings.get().callVolume = Math.round((0.2F + f * 2.8F) * 20.0F) / 20.0F;
      }
   }

   @Override
   public boolean mouseClicked(double x, double y, int button) {
      if (this.volumeOpen
         && this.sliderH > 0
         && x > this.sliderX - 6
         && x < this.sliderX + this.sliderW + 6
         && y > this.sliderY - 6
         && y < this.sliderY + this.sliderH + 6) {
         this.dragging = true;
         this.setVolumeAt(y);
         return true;
      } else {
         if (this.volumeOpen) {
            int vx = G.W / 2 + 40;
            int vy = G.H - 52;
            if (Math.abs(x - vx) > 12.0 || Math.abs(y - vy) > 12.0) {
               this.volumeOpen = false;
               this.volumeAt = System.currentTimeMillis();
            }
         }

         return super.mouseClicked(x, y, button);
      }
   }

   @Override
   public boolean mouseDragged(double x, double y, double dx, double dy) {
      if (this.dragging) {
         this.setVolumeAt(y);
         return true;
      } else {
         return super.mouseDragged(x, y, dx, dy);
      }
   }

   @Override
   public boolean mouseReleased(double x, double y, int button) {
      if (this.dragging) {
         this.dragging = false;
         Settings.get().save();
         return true;
      } else {
         return super.mouseReleased(x, y, button);
      }
   }

   private String statusText(CallManager cm) {
      return switch (cm.state()) {
         case OUTGOING -> cm.video() ? "FaceTime Video..." : "calling...";
         case INCOMING -> cm.video() ? "FaceTime Video" : "Phone Call";
         case ACTIVE -> cm.durationText();
         case ENDED -> cm.endText() != null && !cm.endText().equals("Call ended") ? cm.endText() : "Call Ended";
         default -> "";
      };
   }

   private void toggle(G g, int cx, int cy, String icon, String label, boolean on, Runnable r) {
      g.circle(cx, cy, 13, on ? -1 : 1308622847);
      g.image(Ids.of("textures/ui/" + icon + ".png"), cx - 7, cy - 7, 14.0F, 14.0F, 64, 64, on ? -14935010 : -1);
      g.center(label, cx, cy + 16, -570425345, 0.5F);
      this.hit(cx - 14, cy - 14, 28, 34, r);
   }

   private void circleButton(G g, int cx, int cy, int r, int color, String icon, String label, Runnable run) {
      g.circle(cx, cy, r, color);
      g.image(Ids.of("textures/ui/" + icon + ".png"), cx - r * 0.6F, cy - r * 0.6F, r * 1.2F, r * 1.2F, 64, 64);
      g.center(label, cx, cy + r + 3, -570425345, 0.55F);
      this.hit(cx - r, cy - r, r * 2, r * 2 + 10, run);
   }

   private static int lerp(int a, int b, float t) {
      int ar = a >> 16 & 0xFF;
      int ag = a >> 8 & 0xFF;
      int ab = a & 0xFF;
      int br = b >> 16 & 0xFF;
      int bg = b >> 8 & 0xFF;
      int bb = b & 0xFF;
      return 0xFF000000 | (int)(ar + (br - ar) * t) << 16 | (int)(ag + (bg - ag) * t) << 8 | (int)(ab + (bb - ab) * t);
   }

   @Override
   public boolean back() {
      return false;
   }
}
