package dev.phonemod.phone.apps;

import dev.phonemod.phone.Ids;
import dev.phonemod.phone.call.CallManager;
import dev.phonemod.phone.data.PhoneData;
import dev.phonemod.phone.ui.G;
import dev.phonemod.phone.ui.Theme;
import java.util.List;
import java.util.UUID;

public final class PhoneApp extends BaseApp {
   public static long lastSeenCalls;
   private final boolean facetime;
   private int tab;

   public PhoneApp(boolean facetime) {
      super(facetime ? "facetime" : "phone", facetime ? "FaceTime" : "Phone");
      this.facetime = facetime;
   }

   @Override
   public void onOpen() {
      if (!this.facetime) {
         lastSeenCalls = System.currentTimeMillis();
      }
   }

   @Override
   protected void draw(G g, int mx, int my, float pt) {
      this.background(g);
      PhoneData d = PhoneData.get();
      this.viewTop = 68;
      this.viewBottom = G.H - 40;
      int y = this.viewTop - (int)this.scroll;
      g.clip(0, this.viewTop, G.W, this.viewBottom - this.viewTop);
      if (this.tab == 0) {
         List<PhoneData.CallEntry> calls = d.calls.stream().filter(c -> !this.facetime || c.video).toList();
         if (calls.isEmpty()) {
            g.center("No recent calls", G.W / 2.0F, this.viewTop + 40, Theme.sub(), 0.8F);
         }

         for (PhoneData.CallEntry c : calls) {
            if (this.visible(y, 30)) {
               g.face(UUID.fromString(c.uuid), c.name, 12, y + 5, 20);
               g.text(g.ellipsize(c.name, G.W - 90, 0.8F), 40.0F, y + 6, c.missed ? -50384 : Theme.text(), 0.8F);
               String kind = (c.video ? "FaceTime " : "") + (c.missed ? "Missed" : (c.incoming ? "Incoming" : "Outgoing"));
               if (c.seconds > 0) {
                  kind = kind + "  " + c.seconds / 60 + ":" + String.format("%02d", c.seconds % 60);
               }

               g.text(kind, 40.0F, y + 17, Theme.sub(), 0.5F);
               g.right(ago(c.ts), G.W - 22, y + 11, Theme.sub(), 0.55F);
               g.image(Ids.of("textures/ui/" + (c.video ? "facetime_blue" : "phone_blue") + ".png"), G.W - 18, y + 9, 10.0F, 10.0F, 64, 64);
               String uuid = c.uuid;
               String name = d.nameOf(c.uuid).equals("Unknown") ? c.name : d.nameOf(c.uuid);
               this.hit(0, Math.max(y, this.viewTop), G.W, 30, () -> CallManager.get().call(uuid, name, this.facetime || c.video));
               g.hline(40, y + 30, G.W - 40, Theme.line());
            }

            y += 31;
         }

         this.contentHeight = calls.size() * 31;
      } else {
         List<PhoneData.Person> people = d.sortedContacts();
         if (people.isEmpty()) {
            g.center("Add people in Contacts", G.W / 2.0F, this.viewTop + 40, Theme.sub(), 0.75F);
         }

         for (PhoneData.Person p : people) {
            if (this.visible(y, 30)) {
               g.face(p.id(), p.name, 12, y + 5, 20);
               this.dot(g, 31, y + 24, p.online);
               g.text(g.ellipsize(p.name, 100, 0.8F), 40.0F, y + 7, Theme.text(), 0.8F);
               g.text(p.online ? "Online" : "Offline", 40.0F, y + 18, Theme.sub(), 0.5F);
               g.image(Ids.of("textures/ui/phone_blue.png"), G.W - 42, y + 9, 12.0F, 12.0F, 64, 64);
               g.image(Ids.of("textures/ui/facetime_blue.png"), G.W - 22, y + 9, 12.0F, 12.0F, 64, 64);
               String uuid = p.uuid;
               String name = p.name;
               this.hit(0, Math.max(y, this.viewTop), G.W - 50, 30, () -> CallManager.get().call(uuid, name, this.facetime));
               this.hit(G.W - 48, Math.max(y, this.viewTop), 22, 30, () -> CallManager.get().call(uuid, name, false));
               this.hit(G.W - 26, Math.max(y, this.viewTop), 26, 30, () -> CallManager.get().call(uuid, name, true));
               g.hline(40, y + 30, G.W - 40, Theme.line());
            }

            y += 31;
         }

         this.contentHeight = people.size() * 31;
      }

      g.unclip();
      g.fill(0, 0, G.W, this.viewTop, Theme.bg());
      g.text(this.facetime ? "FaceTime" : (this.tab == 0 ? "Recents" : "Contacts"), 12.0F, 26.0F, Theme.text(), 1.6F);
      if (this.facetime) {
         g.round(12, 48, G.W - 24, 16, 6, -13577896);
         g.center("New FaceTime", G.W / 2.0F, 52.5F, -1, 0.7F);
         this.hit(12, 48, G.W - 24, 16, () -> {
            this.tab = 1;
            this.scroll = this.scrollTarget = 0.0F;
         });
      }

      g.fill(0, G.H - 40, G.W, 40, Theme.dark() ? -15592942 : -526345);
      g.hline(0, G.H - 40, G.W, Theme.line());
      this.tabButton(g, 0, "Recents", G.W / 4);
      this.tabButton(g, 1, "Contacts", G.W * 3 / 4);
   }

   private void tabButton(G g, int i, String label, int cx) {
      int c = this.tab == i ? -16087809 : Theme.sub();
      g.circle(cx, G.H - 30, 5, c);
      g.center(label, cx, G.H - 22, c, 0.55F);
      this.hit(cx - 30, G.H - 40, 60, 26, () -> {
         this.tab = i;
         this.scroll = this.scrollTarget = 0.0F;
      });
   }
}
