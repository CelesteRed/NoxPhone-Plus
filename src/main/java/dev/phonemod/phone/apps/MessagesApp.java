package dev.phonemod.phone.apps;

import dev.phonemod.phone.Ids;
import dev.phonemod.phone.Phone;
import dev.phonemod.phone.Sounds;
import dev.phonemod.phone.call.CallManager;
import dev.phonemod.phone.data.PhoneData;
import dev.phonemod.phone.data.Settings;
import dev.phonemod.phone.media.DynImage;
import dev.phonemod.phone.media.Images;
import dev.phonemod.phone.media.Photos;
import dev.phonemod.phone.media.Video;
import dev.phonemod.phone.media.VoiceNotes;
import dev.phonemod.phone.net.MediaClient;
import dev.phonemod.phone.net.Net;
import dev.phonemod.phone.net.RelayClient;
import dev.phonemod.phone.ui.Emoji;
import dev.phonemod.phone.ui.G;
import dev.phonemod.phone.ui.PhoneScreen;
import dev.phonemod.phone.ui.TextField;
import dev.phonemod.phone.ui.Theme;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import org.joml.Matrix3x2fStack;

public final class MessagesApp extends BaseApp {
   @Override
   public boolean takesAudioFocus() {
      return videoPlayer != null && videoPlayer.playing() && !videoPlayer.muted() && videoPlayer.hasSound();
   }

   public static MessagesApp INSTANCE;
   private MessagesApp.View view = MessagesApp.View.LIST;
   private String thread;
   private boolean draftDirty;
   private long draftSaveAt;
   private Path viewing;
   private final TextField input = new TextField("iMessage");
   private final TextField search = new TextField("Search");
   private int lastCount = -1;
   private boolean emojiOpen;
   private float emojiAnim;
   private long emojiStep;
   private float emojiScroll;
   private String emojiJump;
   private final TextField emojiSearch = new TextField("Search Emoji");
   private static final int EMOJI_H = 172;
   private float pickerScroll;
   private boolean scrollToEndNext;
   private boolean wasTyping;
   private String lastTyped = "";
   private final Map<String, Long> seen = new HashMap<>();
   private boolean seenAll;
   private static final String[] TAPBACKS = new String[]{"❤️", "\ud83d\udc4d", "\ud83d\udc4e", "\ud83d\ude02", "‼️", "❓"};
   private PhoneData.Message menuMsg;
   private long menuAt;
   private float[] menuRect;
   private PhoneData.Message replyTo;
   private long holdAt;
   private double holdX;
   private double holdY;
   private boolean swallowRelease;
   private final List<Object[]> bubbleRects = new ArrayList<>();
   private boolean groupMode;
   private final LinkedHashSet<String> picked = new LinkedHashSet<>();
   private final TextField groupName = new TextField("Group name (optional)");
   private String viewingVideo;
   private Video.Player videoPlayer;

   public MessagesApp() {
      super("messages", "Messages");
      INSTANCE = this;
      this.input.onSubmit = text -> {
         if (this.thread != null) {
            if (this.replyTo != null) {
               Net.sendReply(this.thread, text, this.replyTo.id);
               this.replyTo = null;
            } else {
               Net.sendText(this.thread, text);
            }

            Sounds.play(Sounds.SEND);
            this.input.text = "";
            this.persistDraft();
            this.scrollToEndNext = true;
         }
      };
   }

   public boolean isReading(String uuid) {
      return Phone.get().mode() != Phone.Mode.AWAY
         && Phone.get().current() == this
         && (this.view == MessagesApp.View.THREAD || this.view == MessagesApp.View.PICKER)
         && uuid.equals(this.thread);
   }

   public void openEmoji() {
      this.emojiOpen = true;
      this.emojiScroll = 0.0F;
   }

   private static float backOut(float t) {
      t = Math.min(1.0F, t);
      float c1 = 1.5F;
      float c3 = c1 + 1.0F;
      float u = t - 1.0F;
      return 1.0F + c3 * u * u * u + c1 * u * u;
   }

   private final java.util.LinkedHashMap<String, Integer> imageHeights = new java.util.LinkedHashMap<>();

   private record Bubble(List<String> lines, int width) {}
   private final java.util.LinkedHashMap<String, Bubble> bubbles = new java.util.LinkedHashMap<>();

   private int measuredWidth;

   private Bubble measure(G g, String text) {
      if (measuredWidth != G.W) {
         bubbles.clear();
         measuredWidth = G.W;
      }
      Bubble hit = bubbles.get(text);
      if (hit != null) return hit;
      List<String> lines = g.wrap(text, G.W >= 260 ? 174 : 106, 0.75F);
      int width = 0;
      for (String line : lines) width = Math.max(width, (int)Math.ceil(g.textWidth(line) * 0.75F));
      Bubble result = new Bubble(lines, width + 13);
      if (text.length() <= 1024) {
         bubbles.put(text, result);
         if (bubbles.size() > 256) bubbles.pollFirstEntry();
      }
      return result;
   }

   public void openThread(String uuid) {
      if (!uuid.equals(this.thread)) {
         bubbles.clear();
         imageHeights.clear();
      }
      if (VoiceNotes.recording() && !uuid.equals(this.thread)) VoiceNotes.cancel();
      this.persistDraft();
      this.thread = uuid;
      this.view = MessagesApp.View.THREAD;
      PhoneData.Thread t = PhoneData.get().thread(uuid, null);
      if (t.draft == null) t.draft = "";
      this.input.text = t.draft;
      this.draftDirty = false;
      t.unread = 0;
      PhoneData.get().save();
      this.scroll = this.scrollTarget = 0.0F;
      this.scrollToEndNext = true;
      this.lastCount = -1;
      this.seen.clear();
      this.seenAll = false;
      this.lastTyped = this.input.text;
      this.menuMsg = null;
      this.replyTo = null;
      this.groupMode = false;
      this.picked.clear();
      this.input.focused = true;
   }

   @Override
   public void onOpen() {
      if (this.view == MessagesApp.View.THREAD && this.thread != null) {
         PhoneData.get().thread(this.thread, null).unread = 0;
         this.scrollToEndNext = true;
      }
   }

   @Override
   public boolean typing() {
      return this.input.focused || this.search.focused || this.emojiSearch.focused || this.groupName.focused;
   }

   @Override
   protected int pageDepth() {
      return switch (this.view) {
         case LIST -> 0;
         case THREAD, NEW -> 1;
         default -> 2;
      };
   }

   @Override
   protected Object pageKey() {
      return this.view + ":" + this.thread;
   }

   @Override
   public void onClose() {
      bubbles.clear();
      imageHeights.clear();
      this.persistDraft();
      if (VoiceNotes.recording()) VoiceNotes.cancel();
      if (this.videoPlayer != null) {
         this.videoPlayer.close();
         this.videoPlayer = null;
      }
   }

   @Override
   public boolean back() {
      if (this.viewingVideo != null) {
         this.closeVideo();
         return true;
      } else if (this.menuMsg != null) {
         this.menuMsg = null;
         return true;
      } else if (this.replyTo != null && this.view == MessagesApp.View.THREAD) {
         this.replyTo = null;
         return true;
      } else if (this.groupMode && this.view == MessagesApp.View.NEW) {
         this.groupMode = false;
         this.picked.clear();
         return true;
      } else if (VoiceNotes.recording()) {
         VoiceNotes.cancel();
         return true;
      } else if (this.emojiOpen) {
         this.emojiOpen = false;
         this.emojiSearch.focused = false;
         return true;
      } else {
         this.input.focused = false;
         if (this.thread != null && this.view == MessagesApp.View.THREAD) {
            this.persistDraft();
            Net.typing(this.thread, false);
            this.lastTyped = "";
            this.input.text = "";
         }

         this.search.focused = false;
         switch (this.view) {
            case THREAD:
            case NEW:
               this.view = MessagesApp.View.LIST;
               this.scroll = this.scrollTarget = 0.0F;
               return true;
            case PICKER:
            case IMAGE:
               this.view = MessagesApp.View.THREAD;
               return true;
            default:
               return false;
         }
      }
   }

   @Override
   public void tick() {
      if (!this.threadView() || this.thread == null) return;
      PhoneData.Thread t = PhoneData.get().thread(this.thread, null);
      String draft = this.input.text;
      if (!draft.equals(t.draft)) {
         t.draft = draft;
         this.draftDirty = true;
         this.draftSaveAt = System.nanoTime() + 500_000_000L;
      }
      if (this.draftDirty && System.nanoTime() >= this.draftSaveAt) {
         PhoneData.get().save();
         this.draftDirty = false;
      }
   }

   private boolean threadView() {
      return this.view == MessagesApp.View.THREAD || this.view == MessagesApp.View.PICKER || this.view == MessagesApp.View.IMAGE;
   }

   private void persistDraft() {
      if (!this.threadView() || this.thread == null) return;
      PhoneData data = PhoneData.get();
      PhoneData.Thread t = data.thread(this.thread, null);
      String draft = this.input.text;
      if (draft.equals(t.draft) && !this.draftDirty) return;
      t.draft = draft;
      this.draftDirty = false;
      data.save();
   }

   @Override
   protected void press(double x, double y) {
      if (this.view == MessagesApp.View.THREAD) {
         boolean wasSearch = this.emojiSearch.focused;
         if (this.emojiOpen) {
            this.emojiSearch.click(x, y);
         }

         if (!this.emojiSearch.focused) {
            this.input.click(x, y);
         }

         if (this.emojiSearch.focused) {
            this.input.focused = false;
         }

         if (wasSearch && !this.emojiSearch.focused && !this.input.focused && y > G.H - 172) {
            this.emojiSearch.focused = false;
         }
      }

      if (this.view == MessagesApp.View.LIST) {
         this.search.click(x, y);
      }

      if (this.view == MessagesApp.View.NEW && this.groupMode) {
         this.groupName.click(x, y);
      }
   }

   @Override
   public boolean keyPressed(int key, int mods) {
      if (this.groupName.key(key, mods)) {
         return true;
      } else if (this.emojiSearch.key(key, mods)) {
         return true;
      } else {
         return this.input.key(key, mods) ? true : this.search.key(key, mods);
      }
   }

   @Override
   public boolean charTyped(char c) {
      if (this.groupName.chr(c)) {
         return true;
      } else if (this.emojiSearch.chr(c)) {
         this.emojiScroll = 0.0F;
         return true;
      } else {
         return this.input.chr(c) ? true : this.search.chr(c);
      }
   }

   @Override
   protected void draw(G g, int mx, int my, float pt) {
      this.background(g);
      switch (this.view) {
         case LIST:
            this.drawList(g);
            break;
         case THREAD:
            this.drawThread(g, mx, my);
            break;
         case NEW:
            this.drawNew(g);
            break;
         case PICKER:
            this.drawThread(g, mx, my);
            this.drawPicker(g);
            break;
         case IMAGE:
            this.drawImage(g);
      }
   }

   private void drawList(G g) {
      this.viewTop = 76;
      this.viewBottom = G.H - 10;
      PhoneData d = PhoneData.get();
      String q = this.search.text.trim().toLowerCase();
      List<PhoneData.Thread> threads = d.sortedThreads().stream().filter(tx -> q.isEmpty() || tx.name != null && tx.name.toLowerCase().contains(q)).toList();
      int y = this.viewTop - (int)this.scroll;
      g.clip(0, this.viewTop, G.W, this.viewBottom - this.viewTop);
      if (threads.isEmpty()) {
         g.center(q.isEmpty() ? "No messages yet" : "No results", G.W / 2.0F, this.viewTop + 40, Theme.sub(), 0.8F);
         if (q.isEmpty()) {
            g.center("Tap the pencil to text a contact", G.W / 2.0F, this.viewTop + 54, Theme.sub(), 0.6F);
         }
      }

      for (PhoneData.Thread t : threads) {
         if (this.visible(y, 40)) {
            PhoneData.Person p = d.contacts.get(t.uuid);
            if (t.unread > 0) {
               g.circle(6, y + 18, 3, -16087809);
            }

            this.avatar(g, t, 12, y + 6, 26);
            if (p != null && p.online) {
               g.circle(36, y + 30, 3, -13577896);
            }

            String label = g.ellipsize(t.name == null ? "?" : t.name, G.W - 90, 0.8F);
            g.text(label, 44.0F, y + 7, Theme.text(), 0.8F);
            dev.phonemod.phone.net.Roles.draw(g, t.uuid, 44 + g.width(label, 0.8F), y + 7, 0.8F, G.W - 46);
            PhoneData.Message last = t.last();
            g.right(last == null ? "" : ago(last.ts) + " >", G.W - 8, y + 8, Theme.sub(), 0.6F);
            String preview = t.draft != null && !t.draft.isBlank()
               ? "Draft: " + t.draft
               : last == null ? "" : last.voice != null ? "Voice message" : (last.image == null || last.text != null && !last.text.isEmpty() ? last.text : "Photo");
            if (last != null && last.mine && (t.draft == null || t.draft.isBlank())) {
               preview = (last.state == 2 ? "Not delivered: " : "You: ") + preview;
            }

            g.text(g.ellipsize(preview == null ? "" : preview, G.W - 86, 0.65F), 44.0F, y + 20, Theme.sub(), 0.65F);
            g.hline(44, y + 39, G.W - 44, Theme.line());
            String id = t.uuid;
            this.listHit(0, y, G.W, 40, () -> this.openThread(id));
            g.right(t.pinned ? "PINNED" : "PIN", G.W - 8, y + 20, t.pinned ? -16087809 : Theme.sub(), 0.45F);
            this.listHit(G.W - 44, y + 14, 36, 22, () -> {
               t.pinned = !t.pinned;
               d.save();
            });
         }

         y += 40;
      }

      g.unclip();
      this.contentHeight = threads.size() * 40;
      g.fill(0, 0, G.W, this.viewTop, Theme.bg());
      g.text("Messages", 12.0F, 30.0F, Theme.text(), 1.6F);
      g.round(G.W - 26, 28, 16, 16, 4, -16087809);
      g.center("+", G.W - 18, 32.0F, -1, 1.0F);
      this.hit(G.W - 30, 24, 26, 24, () -> {
         this.view = MessagesApp.View.NEW;
         this.scroll = this.scrollTarget = 0.0F;
      });
      this.search.render(g, 10, 54, G.W - 20, 16, 0.7F);
      if (!RelayClient.get().connected()) {
         g.center(RelayClient.get().stateText(), G.W / 2.0F, G.H - 20, -50384, 0.6F);
      }
   }

   private void drawNew(G g) {
      this.bar(g, this.groupMode ? "New Group" : "New Message", this.groupMode ? "Cancel" : "Back", () -> {
         if (this.groupMode) {
            this.groupMode = false;
            this.picked.clear();
         } else {
            this.view = MessagesApp.View.LIST;
         }
      });
      this.viewTop = 42;
      int y = this.viewTop + 6 - (int)this.scroll;
      List<PhoneData.Person> people = PhoneData.get().sortedContacts();
      if (this.groupMode) {
         this.groupName.render(g, 10, y, G.W - 20, 16, 0.7F);
         y += 22;
         g.text("Pick at least two people", 10.0F, y, Theme.sub(), 0.55F);
         y += 10;
      } else {
         g.text("To:", 10.0F, y + 2, Theme.sub(), 0.75F);
         y += 16;
         if (people.size() >= 2) {
            g.circle(23, y + 15, 11, -16087809);
            g.center("+", 23.0F, y + 10, -1, 1.0F);
            g.text("New Group", 42.0F, y + 10, -16087809, 0.8F);
            this.hit(0, y, G.W, 30, () -> {
               this.groupMode = true;
               this.picked.clear();
               this.groupName.text = "";
            });
            g.hline(42, y + 30, G.W - 42, Theme.line());
            y += 31;
         }
      }

      if (people.isEmpty()) {
         g.center("No contacts yet", G.W / 2.0F, y + 20, Theme.sub(), 0.8F);
         this.button(g, "Add contacts", G.W / 2 - 45, y + 38, 90, 18, -16087809, -1, () -> Phone.get().open("contacts"));
      }

      for (PhoneData.Person p : people) {
         g.face(p.id(), p.name, 12, y + 4, 22);
         this.dot(g, 32, y + 24, p.online);
         g.text(p.name, 42.0F, y + 10, Theme.text(), 0.8F);
         String id = p.uuid;
         if (this.groupMode) {
            boolean on = this.picked.contains(id);
            g.circle(G.W - 20, y + 15, 7, on ? -16087809 : Theme.line());
            if (!on) {
               g.circle(G.W - 20, y + 15, 6, Theme.bg());
            } else {
               g.center("✓", G.W - 20, y + 11, -1, 0.7F);
            }

            this.hit(0, y, G.W, 30, () -> {
               if (!this.picked.remove(id)) {
                  if (this.picked.size() < 31) this.picked.add(id);
                  else Phone.get().notify("Messages", "Groups support up to 32 people", null, "messages", null);
               }
            });
         } else {
            this.hit(0, y, G.W, 30, () -> this.openThread(id));
         }

         g.hline(42, y + 30, G.W - 42, Theme.line());
         y += 31;
      }

      this.contentHeight = y + (int)this.scroll - this.viewTop + 40;
      if (this.groupMode && this.picked.size() >= 2) {
         this.button(g, "Create Group (" + (this.picked.size() + 1) + ")", 20, G.H - 34, G.W - 40, 20, -16087809, -1, () -> {
            String idx = Net.newGroup(this.groupName.text.trim(), new ArrayList<>(this.picked));
            this.groupName.focused = false;
            this.openThread(idx);
         });
      }
   }

   @Override
   public boolean mouseClicked(double x, double y, int button) {
      if (this.menuMsg != null) {
         this.swallowRelease = false;
         return super.mouseClicked(x, y, button);
      } else {
         if (this.view == MessagesApp.View.THREAD) {
            this.holdAt = System.currentTimeMillis();
            this.holdX = x;
            this.holdY = y;
         }

         return super.mouseClicked(x, y, button);
      }
   }

   @Override
   public boolean mouseReleased(double x, double y, int button) {
      this.holdAt = 0L;
      if (this.swallowRelease) {
         this.swallowRelease = false;
         this.cancelPress();
         return true;
      } else {
         return super.mouseReleased(x, y, button);
      }
   }

   public void testMenu() {
      if (!this.bubbleRects.isEmpty()) {
         Object[] br = this.bubbleRects.get(this.bubbleRects.size() - 1);
         this.menuMsg = (PhoneData.Message)br[0];
         this.menuRect = (float[])br[1];
         this.menuAt = System.currentTimeMillis() - 1000L;
      }
   }

   public void testReply(PhoneData.Message m) {
      this.replyTo = m;
   }

   private void avatar(G g, PhoneData.Thread t, int x, int y, int size) {
      if (t != null && t.group()) {
         g.circle(x + size / 2, y + size / 2, size / 2, Theme.dark() ? -12961220 : -3026474);
         int s2 = Math.round(size * 0.55F);
         List<String> mem = t.members;
         if (mem.size() > 0) {
            faceOf(g, mem.get(0), x + 1, y + 2, s2);
         }

         if (mem.size() > 1) {
            faceOf(g, mem.get(1), x + size - s2 - 1, y + size - s2 - 2, s2);
         }
      } else {
         String id = t == null ? this.thread : t.uuid;

         try {
            g.face(UUID.fromString(id), t == null ? "?" : t.name, x, y, size);
         } catch (Exception var8) {
            g.circle(x + size / 2, y + size / 2, size / 2, -7434605);
         }
      }
   }

   private static void faceOf(G g, String uuid, int x, int y, int size) {
      String n = PhoneData.get().contacts.containsKey(uuid) ? PhoneData.get().nameOf(uuid) : Net.memberNames.getOrDefault(uuid, "?");

      try {
         g.face(UUID.fromString(uuid), n, x, y, size);
      } catch (Exception var7) {
      }
   }

   private static String previewOf(PhoneData.Message m) {
      if (m.voice != null) {
         return "Voice message";
      } else if (m.image == null || m.text != null && !m.text.isEmpty()) {
         return m.text == null ? "" : m.text;
      } else {
         return "Photo";
      }
   }

   private PhoneData.Message find(PhoneData.Thread t, String id) {
      if (id == null) {
         return null;
      } else {
         for (int i = t.messages.size() - 1; i >= 0; i--) {
            if (id.equals(t.messages.get(i).id)) {
               return t.messages.get(i);
            }
         }

         return null;
      }
   }

   private void drawMenu(G g, PhoneData.Thread t) {
      float a = Math.min(1.0F, (float)(System.currentTimeMillis() - this.menuAt) / 180.0F);
      float e = 1.0F - (1.0F - a) * (1.0F - a);
      g.fill(0, 0, G.W, G.H, (int)(e * 150.0F) << 24 | 0);
      this.hit(0, 0, G.W, G.H, () -> this.menuMsg = null);
      float[] r = this.menuRect;
      PhoneData.Message m = this.menuMsg;
      boolean mine = m.mine;
      int bw = 128;
      int bh = 24;
      int bx = Math.round(Math.max(6.0F, Math.min((float)(G.W - 6 - bw), mine ? r[0] + r[2] - bw : r[0])));
      int byy = Math.round(Math.max(22.0F, r[1] - bh - 6.0F));
      Matrix3x2fStack pose = g.g.pose();
      pose.pushMatrix();
      float sc = 0.6F + 0.4F * e;
      pose.translate(bx + (mine ? bw : 0), byy + bh);
      pose.scale(sc, sc);
      pose.translate(-(bx + (mine ? bw : 0)), -(byy + bh));
      g.round(bx, byy, bw, bh, 12, Theme.dark() ? -13882322 : -1);
      String mineR = m.reactions == null ? null : m.reactions.get("me");

      for (int i = 0; i < TAPBACKS.length; i++) {
         int cx = bx + 4 + i * 20 + 10;
         if (TAPBACKS[i].equals(mineR)) {
            g.circle(cx, byy + bh / 2, 10, -16087809);
         }

         g.center(TAPBACKS[i], cx, byy + 7, -1, 0.9F);
         String em = TAPBACKS[i];
         this.hit(cx - 10, byy, 20, bh, () -> {
            Net.react(this.thread, m, em);
            Sounds.play(Sounds.TAP, 1.4F, 0.5F);
            this.menuMsg = null;
         });
      }

      pose.popMatrix();
      g.round(Math.round(r[0]) - 1, Math.round(r[1]) - 1, Math.round(r[2]) + 2, Math.round(r[3]) + 2, 9, 587202559);
      int mw = 96;
      int mh = m.text != null && !m.text.isEmpty() ? 44 : 22;
      int mx = Math.round(Math.max(6.0F, Math.min((float)(G.W - 6 - mw), mine ? r[0] + r[2] - mw : r[0])));
      int my = Math.round(Math.min((float)(G.H - mh - 40), r[1] + r[3] + 6.0F));
      g.round(mx, my, mw, mh, 10, Theme.dark() ? -265540562 : -117440513);
      g.text("Reply", mx + 10, my + 7, Theme.text(), 0.7F);
      g.right("↩", mx + mw - 10, my + 6, Theme.text(), 0.8F);
      this.hit(mx, my, mw, 22, () -> {
         this.replyTo = m;
         this.menuMsg = null;
         this.input.focused = true;
      });
      if (mh > 22) {
         g.hline(mx, my + 22, mw, Theme.line());
         g.text("Copy", mx + 10, my + 29, Theme.text(), 0.7F);
         this.hit(mx, my + 22, mw, 22, () -> {
            Minecraft.getInstance().keyboardHandler.setClipboard(m.text);
            this.menuMsg = null;
         });
      }
   }

   private void drawThread(G g, int mx, int my) {
      PhoneData d = PhoneData.get();
      PhoneData.Thread t = d.thread(this.thread, null);
      if (t.unread > 0 && Phone.get().mode() != Phone.Mode.AWAY) {
         t.unread = 0;
         d.save();
      }

      PhoneData.Person person = d.contacts.get(this.thread);
      int top = 60;
      long kn = System.nanoTime();
      float kdt = this.emojiStep == 0L ? 1.0F : Math.min(4.0F, (float)(kn - this.emojiStep) / 1.6666666E7F);
      this.emojiStep = kn;
      this.emojiAnim = this.emojiAnim + ((this.emojiOpen ? 1.0F : 0.0F) - this.emojiAnim) * (1.0F - (float)Math.pow(0.72, kdt));
      if (Math.abs((this.emojiOpen ? 1.0F : 0.0F) - this.emojiAnim) < 0.01F) {
         this.emojiAnim = this.emojiOpen ? 1.0F : 0.0F;
      }

      int bottom = G.H - 34 - Math.round(this.emojiAnim * 162.0F);
      this.viewTop = top;
      this.viewBottom = bottom;
      List<PhoneData.Message> msgs = t.messages;
      int from = Math.max(0, msgs.size() - 200);
      ArrayList<MessagesApp.Laid> laid = new ArrayList<>(msgs.size() - from);
      int heightChange = 0;
      int y = 6;
      long prevTs = 0L;

      for (int i = from; i < msgs.size(); i++) {
         PhoneData.Message m = msgs.get(i);
         boolean stamp = m.ts - prevTs > 3600000L;
         prevTs = m.ts;
         if (stamp) {
            y += 14;
         }

         int h = 0;
         int bw = 0;
         int iw = 0;
         int ih = 0;
         List<String> lines = List.of();
         DynImage img = null;
         int pre = 0;
         String sender = null;
         String quote = null;
         if (t.group() && !m.mine) {
            PhoneData.Message prev = i > from ? msgs.get(i - 1) : null;
            if (prev == null || prev.mine || prev.from == null || !prev.from.equals(m.from) || stamp) {
               sender = m.fromName != null ? m.fromName : "?";
               pre += 9;
            }
         }

         if (m.replyTo != null) {
            PhoneData.Message orig = this.find(t, m.replyTo);
            quote = orig == null ? "Reply" : previewOf(orig);
            pre += 15;
         }

         if (m.reactions != null && !m.reactions.isEmpty()) {
            pre += 7;
         }

         h += pre;
         if (m.image != null) {
            iw = 90;
            Integer known = imageHeights.get(m.image);
            ih = known == null ? 90 : known;
            int screenY = top + y + pre - (int)scroll;
            if (screenY + ih > top - 90 && screenY < bottom + 90) {
               img = Images.file(Photos.mediaDir().resolve(m.image), 480);
               if (img != null && known == null) {
                  ih = Math.clamp(Math.round(90.0F * img.height() / img.width()), 1, 140);
                  imageHeights.put(m.image, ih);
                  if (imageHeights.size() > 256) imageHeights.pollFirstEntry();
                  if (screenY + 90 <= top) heightChange += ih - 90;
               }
            }
            h += ih + 2;
         }

         if (m.voice != null) {
            bw = 118;
            h += 24;
         }

         if (m.text != null && !m.text.isEmpty()) {
            Bubble bubble = measure(g, m.text);
            lines = bubble.lines;
            bw = bubble.width;
            h += lines.size() * 9 + 8;
         }

         laid.add(new MessagesApp.Laid(m, y, h, lines, bw, iw, ih, img, stamp, pre, sender, quote));
         y += h + 3;
      }

      PhoneData.Message lastMine = null;

      for (int i = msgs.size() - 1; i >= 0; i--) {
         if (msgs.get(i).mine) {
            lastMine = msgs.get(i);
            break;
         }
      }

      if (lastMine != null) {
         y += 10;
      }

      boolean typing = t.typingUntil > System.currentTimeMillis();
      int typingY = y;
      if (typing) {
         y += 22;
      }

      if (typing != this.wasTyping) {
         if (typing && this.scrollTarget >= this.contentHeight - (bottom - top) - 60) {
            this.scrollToEndNext = true;
         }

         this.wasTyping = typing;
      }

      if (Phone.get().mode() != Phone.Mode.AWAY) {
         for (int ix = msgs.size() - 1; ix >= 0; ix--) {
            if (!msgs.get(ix).mine) {
               Net.read(this.thread, msgs.get(ix).ts);
               break;
            }
         }
      }

      String typed = this.input.text;
      if (!typed.equals(this.lastTyped)) {
         Net.typing(this.thread, !typed.isBlank());
         this.lastTyped = typed;
      }

      if (this.contentHeight > bottom - top && this.scroll >= this.contentHeight - (bottom - top) - 1
         && this.scrollTarget >= this.scroll && y + 4 != this.contentHeight) this.scrollToEndNext = true;
      else if (heightChange != 0) {
         scroll += heightChange;
         scrollTarget += heightChange;
      }
      this.contentHeight = y + 4;
      if (this.scrollToEndNext || this.lastCount >= 0 && msgs.size() != this.lastCount && this.scrollTarget >= this.contentHeight - (bottom - top) - 120) {
         this.scrollToEnd();
         this.scroll = this.scrollTarget;
         this.scrollToEndNext = false;
      }

      this.lastCount = msgs.size();
      g.clip(0, top, G.W, bottom - top);
      this.bubbleRects.clear();
      int base = top - (int)this.scroll;
      long nowMs = System.currentTimeMillis();

      for (MessagesApp.Laid l : laid) {
         int by = base + l.y;
         if (l.stamp && by >= top && by - 11 < bottom) {
            g.center(dayStamp(l.m.ts), G.W / 2.0F, by - 11, Theme.sub(), 0.55F);
         }

         Long born = this.seen.get(l.m.id);
         if (born == null) {
            born = this.seenAll ? nowMs : 0L;
            this.seen.put(l.m.id, born);
         }

         float age = (float)(nowMs - born) / 380.0F;
         if (this.visible(by, l.h)) {
            boolean mine = l.m.mine;
            if (l.sender != null) {
               g.text(l.sender, 14.0F, by, Theme.sub(), 0.5F);
            }

            if (l.quote != null) {
               int qy = by + (l.sender != null ? 9 : 0);
               String q = g.ellipsize(l.quote, 100, 0.55F);
               int qw = Math.round(g.width(q, 0.55F, false)) + 12;
               int qx = mine ? G.W - 8 - qw : 8;
               g.round(qx, qy, qw, 12, 6, Theme.dark() ? -13882322 : -1447445);
               g.text(q, qx + 6, qy + 3, Theme.sub(), 0.55F);
               g.fill(mine ? G.W - 14 : 14, qy + 12, 1, 3, Theme.line());
            }

            Matrix3x2fStack pz = g.g.pose();
            pz.pushMatrix();
            if (age < 1.0F) {
               float e = backOut(Math.max(0.0F, age));
               float ax = mine ? G.W - 8 : 8.0F;
               float ay = by + l.h;
               pz.translate(0.0F, (1.0F - Math.min(1.0F, age * 1.6F)) * 14.0F);
               pz.translate(ax, ay);
               float sc = 0.55F + 0.45F * e;
               pz.scale(sc, sc);
               pz.translate(-ax, -ay);
            }

            int cy = by + l.pre;
            int bwid = Math.max(l.bw, l.imgW);
            int bhgt = l.h - l.pre;
            int bx0 = mine ? G.W - 8 - bwid : 8;
            this.bubbleRects.add(new Object[]{l.m, new float[]{bx0, cy, bwid, bhgt}});
            if (l.m.image != null) {
               bwid = mine ? G.W - 8 - l.imgW : 8;
               if (l.img != null) {
                  g.round(bwid - 1, cy - 1, l.imgW + 2, l.imgH + 2, 6, Theme.line());
                  g.image(l.img.id, bwid, cy, l.imgW, l.imgH, l.img.width(), l.img.height());
                  Path file = Photos.mediaDir().resolve(l.m.image);
                  if (l.m.video == null && l.m.videoMs <= 0L) {
                     this.listHit(bwid, cy, l.imgW, l.imgH, () -> {
                        this.viewing = file;
                        this.view = MessagesApp.View.IMAGE;
                     });
                  } else {
                     g.circle(bwid + l.imgW / 2, cy + l.imgH / 2, 11, -2013265920);
                     MusicApp.playIcon(g, bwid + l.imgW / 2 + 1, cy + l.imgH / 2, 5, -1, true);
                     String len = l.m.videoMs / 60000L + ":" + String.format("%02d", l.m.videoMs / 1000L % 60L);
                     g.right(len, bwid + l.imgW - 4, cy + l.imgH - 9, -1, 0.5F);
                     if (l.m.video == null) {
                        g.text("Sending...", bwid + 4, cy + l.imgH - 9, -1, 0.5F);
                     }

                     PhoneData.Message vm = l.m;
                     this.listHit(bwid, cy, l.imgW, l.imgH, () -> {
                        if (vm.video != null) {
                           this.viewingVideo = vm.video;
                           this.viewing = null;
                           this.view = MessagesApp.View.IMAGE;
                        }
                     });
                  }
               } else {
                  g.round(bwid, cy, l.imgW, l.imgH, 6, Theme.bg2());
                  g.center("...", bwid + l.imgW / 2.0F, cy + l.imgH / 2.0F - 3.0F, Theme.sub(), 0.8F);
               }

               cy += l.imgH + 2;
            }

            if (l.m.voice != null) {
               bwid = mine ? G.W - 8 - l.bw : 8;
               bhgt = 22;
               bx0 = mine ? (l.m.state == 2 ? -7685904 : -16087809) : Theme.bubbleOther();
               int fg = mine ? -1 : Theme.bubbleOtherText();
               int dim = fg & 16777215 | 1711276032;
               g.round(bwid, cy, l.bw, bhgt, 11, bx0);
               Path file = Photos.mediaDir().resolve(l.m.voice);
               boolean on = VoiceNotes.playing(l.m.id);
               g.image(Ids.of(on ? "textures/ui/msg_pause.png" : "textures/ui/msg_play.png"), bwid + 6, cy + 6, 10.0F, 10.0F, 64, 64, fg);
               float[] wave = VoiceNotes.wave(l.m.id, file, 26);
               float prog = VoiceNotes.progress(l.m.id);

               for (int ixx = 0; ixx < wave.length; ixx++) {
                  int bar = Math.max(2, Math.round(wave[ixx] * 12.0F));
                  boolean played = on && ixx < prog * wave.length;
                  g.round(bwid + 21 + ixx * 3, cy + 11 - bar / 2, 2, bar, 1, on && !played ? dim : fg);
               }

               int secs = Math.max(1, Math.round((on ? l.m.voiceMs * (1.0F - prog) : l.m.voiceMs) / 1000.0F));
               g.right(secs / 60 + ":" + String.format("%02d", secs % 60), bwid + l.bw - 7, cy + 7, fg, 0.6F);
               String vid = l.m.id;
               this.hit(bwid, Math.max(cy, top), l.bw, bhgt, () -> VoiceNotes.toggle(vid, file));
               cy += bhgt + 2;
            }

            if (!l.lines.isEmpty()) {
               bwid = l.lines.size() * 9 + 6;
               bhgt = mine ? G.W - 8 - l.bw : 8;
               bx0 = mine ? (l.m.state == 2 ? -7685904 : -16087809) : Theme.bubbleOther();
               int fg = mine ? -1 : Theme.bubbleOtherText();
               g.round(bhgt, cy, l.bw, bwid, Math.min(8, bwid / 2), bx0);
               int ly = cy + 4;

               for (String s : l.lines) {
                  g.text(s, bhgt + 6, ly, fg, 0.75F);
                  ly += 9;
               }
            }

            if (l.m == lastMine) {
               String st = switch (lastMine.state) {
                  case 0 -> "Sending...";
                  case 2 -> lastMine.error != null ? lastMine.error : "Not delivered";
                  default -> t.readUpTo >= lastMine.ts ? "Read " + clock(t.readAt) : "Delivered";
               };
               bhgt = by + l.h + 2;
               g.right(g.ellipsize(st, 150, 0.55F), G.W - 9, bhgt, lastMine.state == 2 ? -50384 : Theme.sub(), 0.55F);
               if (lastMine.state == 2) {
                  PhoneData.Message lm = lastMine;
                  this.hit(40, bhgt - 2, G.W - 40, 10, () -> Net.resend(this.thread, lm));
               }
            }

            if (l.m.reactions != null && !l.m.reactions.isEmpty()) {
               bwid = Math.max(l.bw, l.imgW);
               LinkedHashSet<String> ems = new LinkedHashSet<>(l.m.reactions.values());
               bx0 = 8 + ems.size() * 10;
               int left = mine ? G.W - 8 - bwid : 8;
               int right = left + bwid;
               int rx = mine ? left + 14 - bx0 : right - 14;
               rx = Math.max(2, Math.min(G.W - 2 - bx0, rx));
               int ry = by + l.pre - 8;
               g.round(rx - 1, ry - 1, bx0 + 2, 14, 7, Theme.bg());
               g.round(rx, ry, bx0, 12, 6, l.m.reactions.containsKey("me") ? -16087809 : (Theme.dark() ? -12961220 : -1447445));
               int ex = rx + 4;

               for (String em : ems) {
                  g.text(em, ex, ry + 2, -1, 0.6F);
                  ex += 10;
               }
            }

            pz.popMatrix();
         }
      }

      this.seenAll = true;
      if (typing) {
         int byx = base + typingY;
         g.round(8, byx, 34, 17, 8, Theme.bubbleOther());
         g.circle(8, byx + 16, 3, Theme.bubbleOther());
         g.circle(5, byx + 19, 1, Theme.bubbleOther());
         long now = System.currentTimeMillis();

         for (int ixx = 0; ixx < 3; ixx++) {
            float ph = (float)Math.sin(now / 1000.0 * 2.0 * Math.PI * 1.2 - ixx * 0.9);
            int a = (int)(110.0F + 90.0F * Math.max(0.0F, ph));
            int c = Theme.dark() ? a << 24 | 16777215 : a << 24 | 3947587;
            g.circle(17 + ixx * 8, byx + 8 - (ph > 0.0F ? Math.round(ph * 1.5F) : 0), 2, c);
         }
      }

      g.unclip();
      g.fill(0, 0, G.W, top, Theme.dark() ? -233828336 : -134744073);
      g.hline(0, top, G.W, Theme.line());
      this.backButton(g, "", 26, () -> this.back());
      this.avatar(g, t, G.W / 2 - 10, 19, 20);
      if (person != null && person.online) {
         g.circle(G.W / 2 + 7, 36, 3, Theme.dark() ? -15724528 : -526345);
         g.circle(G.W / 2 + 7, 36, 2, -13577896);
      }

      String name = t.name == null ? "?" : t.name;
      g.center(g.ellipsize(name, 100, 0.6F) + " >", G.W / 2.0F, 41.0F, Theme.text(), 0.6F);
      if (person != null && person.status != null && person.online) {
         g.center(g.ellipsize(person.status, 120, 0.45F), G.W / 2.0F, 49.0F, Theme.sub(), 0.45F);
      }

      if (t.group()) {
         g.center(t.members.size() + 1 + " people", G.W / 2.0F, 49.0F, Theme.sub(), 0.45F);
         g.image(Ids.of("textures/ui/phone_blue.png"), G.W-22,24.0F,14.0F,14.0F,64,64);
         this.hit(G.W-24,20,18,22,()->CallManager.get().callGroup(t.members));
      }

      if (!t.group()) {
         g.image(Ids.of("textures/ui/facetime_blue.png"), G.W - 42, 24.0F, 14.0F, 14.0F, 64, 64);
         g.image(Ids.of("textures/ui/phone_blue.png"), G.W - 22, 24.0F, 14.0F, 14.0F, 64, 64);
         String tid = this.thread;
         this.hit(G.W - 44, 20, 18, 22, () -> CallManager.get().call(tid, name, true));
         this.hit(G.W - 24, 20, 18, 22, () -> CallManager.get().call(tid, name, false));
         this.hit(G.W / 2 - 40, 18, 80, 36, () -> {
            Phone.get().open("contacts");
            ContactsApp.INSTANCE.showPerson(tid);
         });
      }

      if (this.holdAt > 0L && this.menuMsg == null && PhoneScreen.mouseDown && System.currentTimeMillis() - this.holdAt > 420L) {
         this.holdAt = 0L;

         for (Object[] br : this.bubbleRects) {
            float[] r = (float[])br[1];
            if (G.in(this.holdX, this.holdY, (int)r[0], (int)r[1], (int)r[2], (int)r[3]) && this.holdY > top && this.holdY < bottom) {
               this.menuMsg = (PhoneData.Message)br[0];
               this.menuRect = r;
               this.menuAt = System.currentTimeMillis();
               this.swallowRelease = true;
               Sounds.play(Sounds.TAP, 0.8F, 0.5F);
               break;
            }
         }
      }

      if (this.replyTo != null) {
         g.fill(0, bottom - 16, G.W, 16, Theme.dark() ? -233433576 : -135073033);
         g.fill(8, bottom - 13, 2, 10, -16087809);
         String who = this.replyTo.mine ? "yourself" : (this.replyTo.fromName != null ? this.replyTo.fromName : t.name);
         g.text(g.ellipsize("Replying to " + who + ": " + previewOf(this.replyTo), G.W - 40, 0.55F), 14.0F, bottom - 11, Theme.sub(), 0.55F);
         g.center("×", G.W - 12, bottom - 13, Theme.sub(), 0.9F);
         this.hit(G.W - 22, bottom - 16, 22, 16, () -> this.replyTo = null);
      }

      g.fill(0, bottom, G.W, G.H - bottom, Theme.bg());
      boolean rec = VoiceNotes.recording();
      if (rec) {
         this.drawRecording(g, bottom);
      } else {
         g.image(Ids.of("textures/ui/msg_emoji.png"), 7.0F, bottom + 6, 15.0F, 15.0F, 64, 64, this.emojiOpen ? -16087809 : Theme.sub());
         this.hit(4, bottom + 3, 22, 22, () -> {
            this.emojiOpen = !this.emojiOpen;
            this.emojiScroll = 0.0F;
            if (this.emojiOpen) {
               this.input.focused = true;
            }
         });
         this.input.placeholder = "Text Message";
         this.input.rightPad = 26;
         this.input.render(g, 27, bottom + 4, G.W - 33, 19, 0.75F);
         int fx = G.W - 6;
         g.image(Ids.of("textures/ui/msg_image.png"), fx - 31, bottom + 8, 11.0F, 11.0F, 64, 64, Theme.sub());
         this.hit(fx - 34, bottom + 4, 16, 19, () -> {
            this.view = MessagesApp.View.PICKER;
            this.pickerScroll = 0.0F;
            this.input.focused = false;
            this.emojiOpen = false;
         });
         boolean canSend = !this.input.text.isBlank();
         if (canSend) {
            g.circle(fx - 9, bottom + 13, 7, -16087809);
            g.center("↑", fx - 9, bottom + 9.0F, -1, 0.9F);
            this.hit(fx - 17, bottom + 4, 17, 19, () -> this.input.onSubmit.accept(this.input.text.trim()));
         } else {
            g.image(Ids.of("textures/ui/msg_mic.png"), fx - 15, bottom + 7, 12.0F, 12.0F, 64, 64, Theme.sub());
            this.hit(fx - 17, bottom + 4, 17, 19, () -> {
               VoiceNotes.start();
               this.emojiOpen = false;
               this.input.focused = false;
               if (VoiceNotes.recording()) Net.typing(this.thread, true);
            });
         }

         String err = VoiceNotes.error();
         if (err != null) {
            g.center(err, G.W / 2.0F, bottom - 8, -50384, 0.55F);
         }
      }

      if (this.emojiAnim > 0.01F) {
         this.drawEmoji(g, bottom + 26);
      }

      if (this.menuMsg != null) {
         this.drawMenu(g, t);
      }
   }

   private void drawRecording(G g, int bottom) {
      int cy = bottom + 13;
      g.circle(15, cy, 9, Theme.field());
      g.center("×", 15.0F, cy - 4.5F, Theme.sub(), 0.95F);
      this.hit(5, bottom + 3, 20, 20, () -> {
         VoiceNotes.cancel();
         Net.typing(this.thread, false);
      });
      int px = 28;
      int pw = G.W - 34;
      long ms0 = VoiceNotes.recordedMs();
      float grow = Math.min(1.0F, (float)ms0 / 280.0F);
      grow = 1.0F - (1.0F - grow) * (1.0F - grow) * (1.0F - grow);
      if (grow < 1.0F) {
         int w = Math.round(19.0F + (pw - 19) * grow);
         g.round(px + pw - w, bottom + 4, w, 19, 9, -9767);
         g.circle(px + pw - 10, cy, 7, -50384);
         g.round(px + pw - 13, cy - 3, 6, 6, 1, -1);
      } else {
         g.round(px, bottom + 4, pw, 19, 9, -9767);
         List<Float> lv;
         synchronized (VoiceNotes.LEVELS) {
            lv = new ArrayList<>(VoiceNotes.LEVELS);
         }

         int right = px + pw - 46;
         int bars = (right - px - 8) / 3;

         for (int i = 0; i < bars; i++) {
            int idx = lv.size() - bars + i;
            float v = idx >= 0 ? lv.get(idx) : 0.0F;
            int h = idx >= 0 ? Math.max(1, Math.round(Math.min(1.0F, v * 1.6F) * 12.0F)) : 1;
            g.round(px + 8 + i * 3, cy - h / 2, 2, h, 1, idx >= 0 ? -50384 : 1728002864);
         }

         long ms = VoiceNotes.recordedMs();
         int secs = (int)(ms / 1000L);
         g.right(secs / 60 + ":" + String.format("%02d", secs % 60), px + pw - 22, cy - 3, -50384, 0.65F);
         g.circle(px + pw - 10, cy, 7, -50384);
         g.round(px + pw - 13, cy - 3, 6, 6, 1, -1);
         this.hit(px + pw - 20, bottom + 3, 20, 20, () -> {
            byte[] data = VoiceNotes.stop();
            if (data != null) {
               Net.sendVoice(this.thread, data);
               this.scrollToEndNext = true;
            }

            Net.typing(this.thread, false);
         });
      }
   }

   private void drawEmoji(G g, int top) {
      int h = G.H - top;
      g.fill(0, top, G.W, h, Theme.dark() ? -14935010 : -855306);
      g.hline(0, top, G.W, Theme.line());
      this.emojiSearch.render(g, 8, top + 5, G.W - 16, 15, 0.7F);
      int gridX = 24;
      int gridTop = top + 25;
      int gridBottom = G.H - 12;
      int cols = 8;
      float cell = (float)(G.W - gridX - 6) / cols;
      int[] railIcons = new int[]{128338, 128512, 128075, 10084, 128059, 127828, 9917};

      for (int i = 0; i < Emoji.CATEGORIES.size(); i++) {
         int ry = gridTop + 2 + i * 17;
         Emoji.Entry e = Emoji.get(railIcons[i]);
         String cat = Emoji.CATEGORIES.get(i);
         if (e != null) {
            Emoji.draw(g, e, 6.0F, ry, 12.0F);
         } else {
            g.center("◷", 12.0F, ry + 2, Theme.sub(), 1.0F);
         }

         this.hit(2, ry - 2, 20, 16, () -> {
            this.emojiJump = cat;
            this.emojiSearch.text = "";
         });
      }

      List<Object> items = new ArrayList<>();
      String q = this.emojiSearch.text.trim();
      if (!q.isEmpty()) {
         items.add("RESULTS");
         items.addAll(Emoji.search(q));
      } else {
         List<Emoji.Entry> recent = new ArrayList<>();

         for (int cp : Settings.get().recentEmoji) {
            Emoji.Entry e = Emoji.get(cp);
            if (e != null) {
               recent.add(e);
            }
         }

         if (recent.isEmpty()) {
            for (int cpx : new int[]{
               128557, 128514, 128525, 10084, 128128, 128293, 128591, 128077, 10024, 128064, 128175, 127881, 129315, 129402, 128526, 129300
            }) {
               Emoji.Entry e = Emoji.get(cpx);
               if (e != null) {
                  recent.add(e);
               }
            }
         }

         items.add("recent");
         items.addAll(recent);

         for (String c : Emoji.CATEGORIES) {
            if (!c.equals("recent")) {
               items.add(c);
               items.addAll(Emoji.category(c));
            }
         }
      }

      float y = 0.0F;
      int col = 0;
      Map<String, Float> sectionY = new HashMap<>();
      List<float[]> pos = new ArrayList<>();

      for (Object o : items) {
         if (o instanceof String sec) {
            if (col != 0) {
               y += cell;
               col = 0;
            }

            sectionY.put(sec, y);
            pos.add(new float[]{0.0F, y});
            y += 12.0F;
         } else {
            pos.add(new float[]{col * cell, y});
            if (++col == cols) {
               col = 0;
               y += cell;
            }
         }
      }

      float total = y + (col != 0 ? cell : 0.0F);
      float maxScroll = Math.max(0.0F, total - (gridBottom - gridTop));
      if (this.emojiJump != null) {
         Float sy = sectionY.get(this.emojiJump);
         if (sy != null) {
            this.emojiScroll = sy;
         }

         this.emojiJump = null;
      }

      this.emojiScroll = Math.max(0.0F, Math.min(maxScroll, this.emojiScroll));
      g.clip(gridX, gridTop, G.W - gridX, gridBottom - gridTop);

      for (int i = 0; i < items.size(); i++) {
         float[] p = pos.get(i);
         float ey = gridTop + p[1] - this.emojiScroll;
         if (!(ey > gridBottom) && !(ey + cell < gridTop)) {
            Object ox = items.get(i);
            if (ox instanceof String sec) {
               g.text(Emoji.TITLES.getOrDefault(sec, sec), gridX + 2, ey + 2.0F, Theme.sub(), 0.55F);
            } else {
               Emoji.Entry e = (Emoji.Entry)ox;
               float ex = gridX + p[0];
               Emoji.draw(g, e, ex + 2.0F, ey + 2.0F, cell - 4.0F);
               if (ey >= gridTop - 2) {
                  this.hit((int)ex, (int)ey, (int)cell, (int)cell, () -> this.useEmoji(e));
               }
            }
         }
      }

      g.unclip();
   }

   private void useEmoji(Emoji.Entry e) {
      this.input.focused = true;
      this.input.insert(e.text());
      List<Integer> r = Settings.get().recentEmoji;
      r.remove(Integer.valueOf(e.codepoint()));
      r.add(0, e.codepoint());

      while (r.size() > 24) {
         r.remove(r.size() - 1);
      }

      Settings.get().save();
   }

   private static String dayStamp(long ts) {
      LocalDate d = Instant.ofEpochMilli(ts).atZone(ZoneId.systemDefault()).toLocalDate();
      String day = d.equals(LocalDate.now()) ? "Today" : ago(ts);
      return day + " " + clock(ts);
   }

   private void drawPicker(G g) {
      int top = G.H / 2 - 20;
      g.fill(0, 0, G.W, top, 1711276032);
      this.hits.clear();
      this.hit(0, 0, G.W, top, () -> this.view = MessagesApp.View.THREAD);
      g.round(0, top, G.W, G.H - top + 20, 14, Theme.bg2());
      g.text("Send a photo or video", 12.0F, top + 10, Theme.text(), 0.85F);
      g.text("Take them with the Camera app", 12.0F, top + 21, Theme.sub(), 0.55F);
      List<Path> photos = Photos.list();
      int cell = (G.W - 8) / 4;
      int gy = top + 34;
      int maxScroll = Math.max(0, (photos.size() + 3) / 4 * cell - (G.H - gy - 10));
      this.pickerScroll = Math.max(0.0F, Math.min((float)maxScroll, this.pickerScroll));
      g.clip(0, gy, G.W, G.H - gy - 10);
      if (photos.isEmpty()) {
         g.center("No photos yet", G.W / 2.0F, gy + 30, Theme.sub(), 0.75F);
      }

      for (int i = 0; i < photos.size(); i++) {
         int x = 4 + i % 4 * cell;
         int y = gy + i / 4 * cell - (int)this.pickerScroll;
         if (y + cell >= gy && y <= G.H) {
            DynImage img = Images.file(photos.get(i), 256);
            if (img != null) {
               g.cover(img.id, x + 1, y + 1, cell - 2, cell - 2, img.width(), img.height());
            } else {
               g.fill(x + 1, y + 1, cell - 2, cell - 2, Theme.line());
            }

            Path p = photos.get(i);
            boolean vid = Video.isVideo(p);
            if (vid) {
               long vms = Video.durationMs(p);
               g.fill(x + 1, y + cell - 11, cell - 2, 10, 1426063360);
               g.right(vms / 60000L + ":" + String.format("%02d", vms / 1000L % 60L), x + cell - 3, y + cell - 9, -1, 0.45F);
            }

            this.hit(x, Math.max(y, gy), cell, cell, () -> {
               if (vid) {
                  Net.sendVideo(this.thread, p);
               } else {
                  Net.sendPhoto(this.thread, p);
               }

               Sounds.play(Sounds.SEND);
               this.view = MessagesApp.View.THREAD;
               this.scrollToEndNext = true;
            });
         }
      }

      g.unclip();
   }

   @Override
   public boolean mouseDragged(double x, double y, double dx, double dy) {
      if (Math.abs(x - this.holdX) + Math.abs(y - this.holdY) > 4.0) {
         this.holdAt = 0L;
      }

      if (this.emojiOpen && y > G.H - 172) {
         this.emojiScroll -= (float)dy;
         super.mouseDragged(x, y, 0.0, 0.0);
         return true;
      } else {
         return super.mouseDragged(x, y, dx, dy);
      }
   }

   @Override
   public boolean mouseScrolled(double x, double y, double amount) {
      if (this.view == MessagesApp.View.PICKER) {
         this.pickerScroll -= (float)amount * 20.0F;
         return true;
      } else if (this.emojiOpen && y > G.H - 172) {
         this.emojiScroll -= (float)amount * 22.0F;
         return true;
      } else {
         return super.mouseScrolled(x, y, amount);
      }
   }

   private void drawVideo(G g) {
      g.fill(0, 0, G.W, G.H, -16777216);
      Path file = MediaClient.get(this.viewingVideo);
      if (file == null) {
         if (MediaClient.gone(this.viewingVideo)) {
            g.center("This video is no longer available", G.W / 2.0F, G.H / 2.0F, -5592406, 0.6F);
         } else {
            float f = MediaClient.progress(this.viewingVideo);
            g.center("Loading video... " + Math.round(f * 100.0F) + "%", G.W / 2.0F, G.H / 2.0F, -1, 0.65F);
            g.round(G.W / 2 - 40, G.H / 2 + 12, 80, 3, 2, 1157627903);
            g.round(G.W / 2 - 40, G.H / 2 + 12, Math.max(3, Math.round(80.0F * f)), 3, 2, -1);
         }
      } else {
         if (this.videoPlayer == null || !this.videoPlayer.path.equals(file)) {
            if (this.videoPlayer != null) {
               this.videoPlayer.close();
            }

            this.videoPlayer = new Video.Player(file);
         }

         this.videoPlayer.update();
         this.videoPlayer.draw(g, 0.0F, 38.0F, G.W, G.H - 18 - 70, false);
         if (this.videoPlayer.ready) {
            float f = this.videoPlayer.durationMs() == 0L ? 0.0F : (float)this.videoPlayer.position() / (float)this.videoPlayer.durationMs();
            g.round(14, G.H - 40, G.W - 28, 3, 2, 1442840575);
            g.round(14, G.H - 40, Math.max(3, Math.round((G.W - 28) * f)), 3, 2, -1);
            if (!this.videoPlayer.playing()) {
               g.circle(G.W / 2, G.H / 2, 18, -2013265920);
               MusicApp.playIcon(g, G.W / 2 + 2, G.H / 2, 9, -1, true);
            }
         }
      }

      g.text("< Done", 10.0F, 22.0F, -1, 0.8F);
      this.hit(0, 0, G.W, G.H, () -> {
         if (this.videoPlayer != null) {
            this.videoPlayer.toggle();
         }
      });
      this.hit(0, 18, 70, 18, this::closeVideo);
      if (file != null) {
         this.button(g, "Save to Photos", G.W / 2 - 45, G.H - 36, 90, 16, 1157627903, -1, () -> {
            try {
               String base = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss"));
               Files.copy(file, Photos.dir().resolve(base + ".pvid"));
               Photos.refresh();
               Phone.get().notify("Photos", "Video saved", null, "photos", null);
            } catch (Exception var2x) {
            }
         });
      }
   }

   private void closeVideo() {
      if (this.videoPlayer != null) {
         this.videoPlayer.close();
         this.videoPlayer = null;
      }

      this.viewingVideo = null;
      this.view = MessagesApp.View.THREAD;
   }

   private void drawImage(G g) {
      if (this.viewingVideo != null) {
         this.drawVideo(g);
      } else {
         g.fill(0, 0, G.W, G.H, -16777216);
         DynImage img = this.viewing == null ? null : Images.file(this.viewing, 1080);
         if (img != null) {
            float s = Math.min((float)G.W / img.width(), (float)(G.H - 60) / img.height());
            int w = Math.round(img.width() * s);
            int h = Math.round(img.height() * s);
            g.image(img.id, (G.W - w) / 2.0F, (G.H - h) / 2.0F, w, h, img.width(), img.height());
         }

         g.text("< Done", 10.0F, 22.0F, -1, 0.8F);
         this.hit(0, 0, G.W, G.H, () -> this.view = MessagesApp.View.THREAD);
         this.button(g, "Save to Photos", G.W / 2 - 45, G.H - 36, 90, 16, 1157627903, -1, () -> {
            Path src = this.viewing;
            Images.WORKER.submit(() -> {
               try {
                  Photos.save(Images.pixels(Images.decode(Files.readAllBytes(src))));
                  Minecraft.getInstance().execute(() -> Phone.get().notify("Photos", "Saved to your library", null, "photos", null));
               } catch (Exception var2x) {
               }
            });
         });
      }
   }

   @Override
   public boolean lightStatusBar() {
      return this.view == MessagesApp.View.IMAGE || Theme.dark();
   }

   private record Laid(
      PhoneData.Message m, int y, int h, List<String> lines, int bw, int imgW, int imgH, DynImage img, boolean stamp, int pre, String sender, String quote
   ) {
   }

   private static enum View {
      LIST,
      THREAD,
      NEW,
      PICKER,
      IMAGE;
   }
}
