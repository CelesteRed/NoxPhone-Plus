package dev.phonemod.phone.apps;

import dev.phonemod.phone.Ids;
import dev.phonemod.phone.Phone;
import dev.phonemod.phone.Sounds;
import dev.phonemod.phone.call.CallManager;
import dev.phonemod.phone.data.PhoneData;
import dev.phonemod.phone.data.Settings;
import dev.phonemod.phone.media.Avatars;
import dev.phonemod.phone.media.CustomTones;
import dev.phonemod.phone.media.DynImage;
import dev.phonemod.phone.media.Images;
import dev.phonemod.phone.media.Photos;
import dev.phonemod.phone.net.Net;
import dev.phonemod.phone.net.RelayClient;
import dev.phonemod.phone.ui.G;
import dev.phonemod.phone.ui.TextField;
import dev.phonemod.phone.ui.Theme;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;

public final class ContactsApp extends BaseApp {
   public static ContactsApp INSTANCE;
   private ContactsApp.View view = ContactsApp.View.LIST;
   private String person;
   private boolean confirmRemove;
   private final TextField addField = new TextField("Minecraft username");
   private long savedAt;
   private SoundInstance tonePreview;

   public ContactsApp() {
      super("contacts", "Contacts");
      INSTANCE = this;
      this.addField.maxLength = 16;
      this.addField.onSubmit = name -> {
         Net.addContact(name);
         this.addField.text = "";
      };
   }

   public void testTone(String uuid) {
      this.person = uuid;
      this.view = ContactsApp.View.TONE;
   }

   public void showPerson(String uuid) {
      this.person = uuid;
      this.view = ContactsApp.View.PERSON;
      this.confirmRemove = false;
   }

   @Override
   public boolean typing() {
      return this.addField.focused;
   }

   @Override
   protected int pageDepth() {
      return this.view == ContactsApp.View.LIST ? 0 : (this.view == ContactsApp.View.TONE ? 2 : 1);
   }

   @Override
   protected Object pageKey() {
      return this.view;
   }

   @Override
   public boolean back() {
      this.addField.focused = false;
      if (this.view == ContactsApp.View.TONE) {
         Sounds.stop(this.tonePreview);
         this.tonePreview = null;
         this.view = ContactsApp.View.PERSON;
         return true;
      } else if (this.view != ContactsApp.View.LIST) {
         this.view = ContactsApp.View.LIST;
         return true;
      } else {
         return false;
      }
   }

   @Override
   protected void press(double x, double y) {
      if (this.view == ContactsApp.View.ADD) {
         this.addField.click(x, y);
      }
   }

   @Override
   public boolean keyPressed(int key, int mods) {
      return this.addField.key(key, mods);
   }

   @Override
   public boolean charTyped(char c) {
      return this.addField.chr(c);
   }

   @Override
   protected void draw(G g, int mx, int my, float pt) {
      this.background(g);
      switch (this.view) {
         case LIST:
            this.drawList(g);
            break;
         case ADD:
            this.drawAdd(g);
            break;
         case PERSON:
            this.drawPerson(g);
            break;
         case ME:
            this.drawMe(g);
            break;
         case TONE:
            this.drawTone(g);
      }
   }

   private void drawMe(G g) {
      this.bar(g, "My Card", "Contacts", null);
      UUID me = Minecraft.getInstance().getUser().getProfileId();
      String myName = Minecraft.getInstance().getUser().getName();
      int y = 52;
      g.face(me, myName, G.W / 2 - 32, y, 64);
      g.center(myName, G.W / 2.0F, y + 70, Theme.text(), 1.1F);
      g.center("This is the picture your contacts see.", G.W / 2.0F, y + 84, Theme.sub(), 0.5F);
      if (System.currentTimeMillis() - this.savedAt < 2500L) {
         g.center("Picture updated", G.W / 2.0F, y + 93, -13577896, 0.55F);
      }

      int by = y + 104;
      this.button(g, "Use Minecraft skin", 14, by, G.W - 28, 17, Theme.field(), -16087809, () -> {
         Avatars.setMine(null);
         this.savedAt = System.currentTimeMillis();
      });
      g.text("CHOOSE FROM PHOTOS", 14.0F, by + 26, Theme.sub(), 0.55F);
      List<Path> photos = Photos.images();
      int top = by + 36;
      this.viewTop = top;
      this.viewBottom = G.H - 8;
      if (photos.isEmpty()) {
         g.center("No photos yet. Take one with the Camera.", G.W / 2.0F, top + 10, Theme.sub(), 0.55F);
      } else {
         int cell = (G.W - 28 - 6) / 3;
         g.clip(0, top, G.W, this.viewBottom - top);
         int yy = top - (int)this.scroll;

         for (int i = 0; i < photos.size(); i++) {
            int cx = 14 + i % 3 * (cell + 3);
            int cy = yy + i / 3 * (cell + 3);
            if (cy + cell >= top && cy <= this.viewBottom) {
               Path ph = photos.get(i);
               DynImage img = Images.file(ph, 320);
               if (img != null) {
                  g.cover(img.id, cx, cy, cell, cell, img.width(), img.height());
               } else {
                  g.fill(cx, cy, cell, cell, Theme.field());
               }

               this.hit(cx, Math.max(cy, top), cell, cell, () -> {
                  Avatars.setMine(ph);
                  this.savedAt = System.currentTimeMillis();
                  this.scroll = this.scrollTarget = 0.0F;
               });
            }
         }

         g.unclip();
         this.contentHeight = (photos.size() + 2) / 3 * (cell + 3);
      }
   }

   private void drawList(G g) {
      PhoneData d = PhoneData.get();
      this.viewTop = 52;
      this.viewBottom = G.H - 10;
      int y = this.viewTop + 4 - (int)this.scroll;
      g.clip(0, this.viewTop, G.W, this.viewBottom - this.viewTop);
      UUID me = Minecraft.getInstance().getUser().getProfileId();
      String myName = Minecraft.getInstance().getUser().getName();
      g.face(me, myName, 12, y + 2, 30);
      g.text(myName, 50.0F, y + 6, Theme.text(), 0.9F);
      g.text("My Card", 50.0F, y + 18, Theme.sub(), 0.6F);
      this.hit(0, Math.max(y, this.viewTop), G.W, 36, () -> {
         this.view = ContactsApp.View.ME;
         this.scroll = this.scrollTarget = 0.0F;
      });
      y += 40;
      g.hline(12, y - 4, G.W - 12, Theme.line());
      if (!d.requests.isEmpty()) {
         g.text("CONTACT REQUESTS", 12.0F, y + 2, Theme.sub(), 0.55F);
         y += 12;

         for (PhoneData.Person p : List.copyOf(d.requests.values())) {
            g.face(p.id(), p.name, 12, y + 4, 22);
            g.text(g.ellipsize(p.name, 60, 0.75F), 40.0F, y + 6, Theme.text(), 0.75F);
            g.text("wants to add you", 40.0F, y + 16, Theme.sub(), 0.5F);
            String id = p.uuid;
            this.button(g, "Accept", G.W - 92, y + 7, 42, 15, -16087809, -1, () -> Net.accept(id));
            this.button(g, "Decline", G.W - 46, y + 7, 40, 15, Theme.field(), Theme.text(), () -> Net.decline(id));
            y += 30;
         }

         y += 4;
      }

      if (!d.outgoing.isEmpty()) {
         g.text("WAITING FOR THEM TO ACCEPT", 12.0F, y + 2, Theme.sub(), 0.55F);
         y += 12;

         for (PhoneData.Person p : List.copyOf(d.outgoing.values())) {
            g.face(p.id(), p.name, 12, y + 4, 18);
            g.text(g.ellipsize(p.name, G.W - 90, 0.7F), 36.0F, y + 9, Theme.sub(), 0.7F);
            String id = p.uuid;
            this.button(g, "Cancel", G.W - 46, y + 6, 40, 14, Theme.field(), -50384, () -> Net.cancel(id));
            y += 26;
         }

         y += 4;
      }

      List<PhoneData.Person> people = d.sortedContacts();
      if (people.isEmpty()) {
         g.center("No contacts yet", G.W / 2.0F, y + 20, Theme.sub(), 0.8F);
         g.center("Tap + to add someone by their username.", G.W / 2.0F, y + 34, Theme.sub(), 0.55F);
         g.center("They need the phone mod too.", G.W / 2.0F, y + 42, Theme.sub(), 0.55F);
      }

      char letter = 0;

      for (PhoneData.Person p : people) {
         String name = p.name == null || p.name.isBlank() ? "?" : p.name;
         char first = p.online ? 42 : Character.toUpperCase(name.charAt(0));
         if (first != letter) {
            letter = first;
            g.fill(0, y, G.W, 11, Theme.bg2());
            g.text(first == '*' ? "ONLINE" : String.valueOf(first), 12.0F, y + 2, Theme.sub(), 0.6F);
            y += 11;
         }

         g.face(p.id(), name, 12, y + 4, 20);
         this.dot(g, 31, y + 23, p.online);
         String label = g.ellipsize(name, G.W - 50, 0.8F);
         g.text(label, 40.0F, y + 6, Theme.text(), 0.8F);
         dev.phonemod.phone.net.Roles.draw(g, p.uuid, 40 + g.width(label, 0.8F), y + 6, 0.8F, G.W - 8);
         String sub = p.online ? (p.status == null ? "Online" : p.status) : "Offline";
         g.text(g.ellipsize(sub, G.W - 50, 0.5F), 40.0F, y + 17, Theme.sub(), 0.5F);
         String id = p.uuid;
         this.hit(0, Math.max(y, this.viewTop), G.W, 28, () -> this.showPerson(id));
         g.hline(40, y + 28, G.W - 40, Theme.line());
         y += 29;
      }

      this.contentHeight = y + (int)this.scroll - this.viewTop + 10;
      g.unclip();
      g.fill(0, 0, G.W, this.viewTop, Theme.bg());
      g.text("Contacts", 12.0F, 26.0F, Theme.text(), 1.6F);
      g.text("+", G.W - 20, 24.0F, -16087809, 1.8F);
      this.hit(G.W - 30, 18, 30, 30, () -> {
         this.view = ContactsApp.View.ADD;
         this.addField.focused = true;
         Net.addResult = null;
      });
      if (!RelayClient.get().connected()) {
         g.center(RelayClient.get().stateText(), G.W / 2.0F, G.H - 20, -50384, 0.6F);
      }
   }

   private void drawAdd(G g) {
      this.bar(g, "Add Contact", "Contacts", null);
      int y = 58;
      g.text("Their Minecraft username", 14.0F, y, Theme.sub(), 0.6F);
      this.addField.render(g, 12, y + 10, G.W - 24, 18, 0.8F);
      this.button(g, "Send request", 12, y + 36, G.W - 24, 18, -16087809, -1, () -> {
         if (!this.addField.text.isBlank()) {
            Net.addContact(this.addField.text.trim());
            this.addField.text = "";
         }
      });
      if (Net.addResult != null) {
         int ty = y + 62;

         for (String l : g.wrap(Net.addResult, G.W - 28, 0.65F)) {
            g.text(l, 14.0F, ty, Net.addResultOk ? -13577896 : -50384, 0.65F);
            ty += 9;
         }
      }

      int ty = y + 100;

      for (String l : g.wrap(
         "They'll get a notification and have to accept before you can text or call each other. Works across servers: you just both need the phone mod and the same relay.",
         G.W - 28,
         0.55F
      )) {
         g.text(l, 14.0F, ty, Theme.sub(), 0.55F);
         ty += 8;
      }
   }

   private void drawTone(G g) {
      PhoneData.Person p = PhoneData.get().contacts.get(this.person);
      if (p == null) {
         this.view = ContactsApp.View.LIST;
      } else {
         this.viewTop = 42;
         this.viewBottom = G.H - 6;
         List<String[]> opts = new ArrayList<>();
         opts.add(new String[]{null, "Default (" + Sounds.ringtoneName(Settings.get().ringtone) + ")"});

         for (Path f : CustomTones.list()) {
            String id = CustomTones.id(f);
            opts.add(new String[]{id, CustomTones.name(id)});
         }

         for (String[] r : Sounds.RINGTONES) {
            opts.add(r);
         }

         String cur = Settings.get().contactRingtones.get(p.uuid);
         int y = this.viewTop + 6 - (int)this.scroll;
         g.clip(0, this.viewTop, G.W, this.viewBottom - this.viewTop);
         g.round(10, y, G.W - 20, opts.size() * 20, 10, Theme.card());

         for (int i = 0; i < opts.size(); i++) {
            int ry = y + i * 20;
            String id = opts.get(i)[0];
            boolean on = Objects.equals(id, cur);
            if (on) {
               g.text("✓", 18.0F, ry + 6, -16087809, 0.75F);
            }

            g.text(g.ellipsize(opts.get(i)[1], G.W - 50, 0.68F), 30.0F, ry + 6, Theme.text(), 0.68F);
            if (i < opts.size() - 1) {
               g.hline(30, ry + 19, G.W - 40, Theme.line());
            }

            this.hit(10, Math.max(ry, this.viewTop), G.W - 20, 20, () -> {
               if (id == null) {
                  Settings.get().contactRingtones.remove(p.uuid);
               } else {
                  Settings.get().contactRingtones.put(p.uuid, id);
               }

               Settings.get().save();
               Sounds.stop(this.tonePreview);
               String play = id == null ? Settings.get().ringtone : id;
               this.tonePreview = CustomTones.isCustom(play) ? Sounds.startCustom(play, 0.8F) : Sounds.start(Sounds.ringtone(play), 1.0F, 0.8F);
            });
         }

         g.unclip();
         this.contentHeight = opts.size() * 20 + 16;
         g.fill(0, 0, G.W, this.viewTop, Theme.bg2());
         this.backButton(g, p.name, 22, () -> {
            Sounds.stop(this.tonePreview);
            this.tonePreview = null;
            this.view = ContactsApp.View.PERSON;
         });
         g.center("Ringtone", G.W / 2.0F, 24.0F, Theme.text(), 0.75F);
      }
   }

   private void drawPerson(G g) {
      PhoneData.Person p = PhoneData.get().contacts.get(this.person);
      if (p == null) {
         this.view = ContactsApp.View.LIST;
      } else {
         g.fill(0, 0, G.W, 150, Theme.bg2());
         this.backButton(g, "Contacts", 22, () -> this.view = ContactsApp.View.LIST);
         g.face(p.id(), p.name, G.W / 2 - 30, 40, 60);
         g.center(p.name, G.W / 2.0F, 106.0F, Theme.text(), 1.2F);
         g.center(p.online ? (p.status == null ? "Online" : p.status) : "Offline", G.W / 2.0F, 121.0F, p.online ? -13577896 : Theme.sub(), 0.6F);
         int by = 140;
         String[] labels = new String[]{"message", "call", "video"};
         String[] icons = new String[]{"message_blue", "phone_blue", "facetime_blue"};
         int bw = 48;

         for (int i = 0; i < 3; i++) {
            int bx = 12 + i * (bw + 6);
            g.round(bx, by, bw, 32, 7, Theme.card());
            g.image(Ids.of("textures/ui/" + icons[i] + ".png"), bx + bw / 2.0F - 6.0F, by + 5, 12.0F, 12.0F, 64, 64);
            g.center(labels[i], bx + bw / 2.0F, by + 21, -16087809, 0.55F);
            int k = i;
            this.hit(bx, by, bw, 32, () -> {
               switch (k) {
                  case 0:
                     Phone.get().open("messages");
                     MessagesApp.INSTANCE.openThread(p.uuid);
                     break;
                  case 1:
                     CallManager.get().call(p.uuid, p.name, false);
                     break;
                  default:
                     CallManager.get().call(p.uuid, p.name, true);
               }
            });
         }

         int y = by + 44;
         g.round(10, y, G.W - 20, 60, 8, Theme.card());
         g.text("Username", 18.0F, y + 7, Theme.sub(), 0.55F);
         g.text(p.name, 18.0F, y + 16, Theme.text(), 0.75F);
         g.hline(18, y + 29, G.W - 36, Theme.line());
         g.text("UUID", 18.0F, y + 34, Theme.sub(), 0.55F);
         g.text(g.ellipsize(p.uuid, G.W - 40, 0.5F), 18.0F, y + 44, Theme.text(), 0.5F);
         y += 66;
         String tone = Settings.get().contactRingtones.get(p.uuid);
         g.round(10, y, G.W - 20, 20, 8, Theme.card());
         g.text("Ringtone", 18.0F, y + 6, Theme.text(), 0.68F);
         g.right((tone == null ? "Default" : Sounds.ringtoneName(tone)) + "  >", G.W - 18, y + 6, Theme.sub(), 0.6F);
         this.hit(10, y, G.W - 20, 20, () -> {
            this.view = ContactsApp.View.TONE;
            this.scroll = this.scrollTarget = 0.0F;
         });
         y += 28;
         if (!this.confirmRemove) {
            this.button(g, "Remove Contact", 10, y, G.W - 20, 20, Theme.card(), -50384, () -> this.confirmRemove = true);
         } else {
            g.center("Remove " + p.name + "?", G.W / 2.0F, y, Theme.text(), 0.7F);
            this.button(g, "Remove", 10, y + 12, (G.W - 26) / 2, 18, -50384, -1, () -> {
               Net.remove(p.uuid);
               this.view = ContactsApp.View.LIST;
            });
            this.button(g, "Keep", 16 + (G.W - 26) / 2, y + 12, (G.W - 26) / 2, 18, Theme.card(), Theme.text(), () -> this.confirmRemove = false);
         }
      }
   }

   private static enum View {
      LIST,
      ADD,
      PERSON,
      ME,
      TONE;
   }
}
