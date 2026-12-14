package dev.phonemod.phone.apps;

import dev.phonemod.phone.Ids;
import dev.phonemod.phone.Sounds;
import dev.phonemod.phone.data.Settings;
import dev.phonemod.phone.media.DynImage;
import dev.phonemod.phone.media.MusicPlayer;
import dev.phonemod.phone.media.NowPlaying;
import dev.phonemod.phone.ui.G;
import dev.phonemod.phone.ui.TextField;
import dev.phonemod.phone.ui.Theme;
import java.util.ArrayList;
import java.util.List;

public final class MusicApp extends BaseApp {
   private static final int PINK = -381624;
   private boolean nowOpen;
   private long nowAt;
   private int filter = 1;
   private List<MusicPlayer.Song> favorites;
   private List<MusicPlayer.Song> recent;
   private int recentRevision = -1;
   private String query = "";
   private List<MusicPlayer.Song> searched;
   private List<MusicPlayer.Song> searchedBase;
   private final TextField search = new TextField("Search discs or artists");
   private boolean showQueue;
   private static final int SPOTIFY = -14829228;
   private boolean pcSeeking;
   private float pcSeekFrac;
   private int pcBarX;
   private int pcBarY;
   private int pcBarW;
   private float artScale = 1.0F;
   private int volX;
   private int volW;

   @Override
   public boolean supportsTablet() { return true; }
   private int volY;
   private boolean volDrag;

   public MusicApp() {
      super("music", "Music");
   }

   @Override
   public String description() {
      return "Your music discs, and what's playing on your computer";
   }

   @Override
   public boolean lightStatusBar() {
      return this.nowShown() > 0.5F || Theme.dark();
   }

   @Override
   public boolean back() {
      if (this.nowOpen) {
         this.nowOpen = false;
         this.nowAt = System.currentTimeMillis();
         return true;
      } else if (this.showQueue) {
         this.showQueue = false;
         this.scroll = this.scrollTarget = 0;
         return true;
      }
      return false;
   }

   private float nowShown() {
      float t = Math.min(1.0F, (float)(System.currentTimeMillis() - this.nowAt) / 320.0F);
      float e = 1.0F - (1.0F - t) * (1.0F - t) * (1.0F - t);
      return this.nowOpen ? e : 1.0F - e;
   }

   private List<MusicPlayer.Song> library() {
      List<MusicPlayer.Song> base = this.baseLibrary();
      String q = this.search.text.trim();
      if (q.isEmpty()) {
         this.query = "";
         this.searched = null;
         this.searchedBase = null;
         return base;
      }

      if (!q.equals(this.query) || this.searched == null || this.searchedBase != base) {
         this.query = q;
         this.searchedBase = base;
         this.searched = base.stream().filter(s -> MusicPlayer.matches(s, q)).toList();
      }

      return this.searched;
   }

   private String filterLabel() {
      return this.filter == 2 ? "Favorites" : this.filter == 3 ? "Recent" : this.filter == 1 ? "My Discs" : "All Songs";
   }

   private List<MusicPlayer.Song> baseLibrary() {
      if (this.filter == 2) {
         if (this.favorites == null) this.favorites = MusicPlayer.SONGS.stream().filter(s -> Settings.get().musicFavorites.contains(s.id())).toList();
         return this.favorites;
      }

      if (this.filter == 3) {
         if (this.recent == null || this.recentRevision != MusicPlayer.historyRevision()) {
            List<MusicPlayer.Song> out = new ArrayList<>();
            for (String id : Settings.get().musicHistory) {
               MusicPlayer.Song song = MusicPlayer.song(id);
               if (song != null && !out.contains(song)) out.add(song);
            }

            this.recent = List.copyOf(out);
            this.recentRevision = MusicPlayer.historyRevision();
         }

         return this.recent;
      }

      return this.filter == 0 ? MusicPlayer.SONGS : MusicPlayer.owned();
   }

   @Override
   public void onClose() {
      if (volDrag) Settings.get().save();
      pcSeeking = volDrag = search.focused = false;
      pcBarW = 0;
      cancelPress();
   }

   @Override
   public boolean typing() {
      return this.search.focused;
   }

   @Override
   protected void press(double x, double y) {
      if (!this.showQueue && !this.nowOpen) this.search.click(x, y);
   }

   @Override
   public boolean keyPressed(int key, int mods) {
      return this.search.key(key, mods);
   }

   @Override
   public boolean charTyped(char c) {
      return this.search.chr(c);
   }

   @Override
   protected void draw(G g, int mx, int my, float pt) {
      float n = this.nowShown();
      if (n >= 1F && MusicPlayer.current() != null) {
         this.pcBarW = 0;
         this.drawNowPlaying(g, n);
         return;
      }
      this.background(g);
      boolean mini = MusicPlayer.current() != null;
      this.viewBottom = G.H - (mini ? 44 : 6);
      if (!mini) this.showQueue = false;
      this.viewTop = this.showQueue ? 68 : 78;
      this.pcBarW = 0;
      if (this.showQueue) this.search.focused = false;
      List<MusicPlayer.Song> lib = this.showQueue ? MusicPlayer.queue() : this.library();
      int y = this.viewTop + 2 - (int)this.scroll;
      g.clip(0, this.viewTop, G.W, this.viewBottom - this.viewTop);
      if (!this.showQueue) {
         NowPlaying.wake();
         y = this.drawComputer(g, y);
      }
      int listTop = y + (int)this.scroll;
      if (lib.isEmpty()) {
         boolean recent = this.filter == 3;
         boolean favorites = this.filter == 2;
         boolean searching = !this.search.text.isBlank();
         g.center(searching ? "No Matches" : favorites ? "No favorites yet" : recent ? "Nothing played yet" : "No music discs", G.W / 2.0F, y + 18, Theme.text(), 0.8F);
         g.center(
            searching ? "Try a disc title or artist." : favorites ? "Tap a heart in your library." : recent ? "Played discs appear here." : "Discs in your inventory show up here.",
            G.W / 2.0F,
            y + 30,
            Theme.sub(),
            0.5F
         );
         if (!favorites && !recent && !searching && this.filter != 0) {
            this.button(g, "Show All Songs", G.W / 2 - 45, y + 42, 90, 16, -381624, -1, () -> {
               this.filter = 0;
               this.scroll = this.scrollTarget = 0.0F;
            });
         }
      }

      MusicPlayer.Song cur = MusicPlayer.current();

      for (int i = 0; i < lib.size(); i++) {
         MusicPlayer.Song s = lib.get(i);
         if (y >= this.viewBottom) break;
         if (this.visible(y, 34)) {
            art(g, s, 12, y + 3, 28);
            boolean on = cur == s;
            g.text(g.ellipsize(s.title(), G.W - 100, 0.75F), 48.0F, y + 8, on ? -381624 : Theme.text(), 0.75F);
            g.text(g.ellipsize(s.artist(), G.W - 100, 0.55F), 48.0F, y + 19, Theme.sub(), 0.55F);
            if (this.showQueue && lib.size() > 1) {
               int at = i;
               g.center("↑", G.W - 42.0F, y + 10, i > 0 ? Theme.text() : Theme.sub(), 0.9F);
               g.center("↓", G.W - 20.0F, y + 10, i < lib.size() - 1 ? Theme.text() : Theme.sub(), 0.9F);
               this.listHit(G.W - 50, y + 5, 18, 24, () -> MusicPlayer.move(at, at - 1));
               this.listHit(G.W - 28, y + 5, 18, 24, () -> MusicPlayer.move(at, at + 1));
            } else if (on && MusicPlayer.playing()) {
               bars(g, G.W - 22, y + 18, -381624);
            } else {
               g.right(MusicPlayer.fmt(s.seconds() * 1000L), G.W - 12, y + 13, Theme.sub(), 0.55F);
            }

            int top = Math.max(y, this.viewTop);
            this.hit(0, top, this.showQueue && lib.size() > 1 ? G.W - 52 : G.W, Math.min(y + 34, this.viewBottom) - top, () -> {
               if (this.showQueue) MusicPlayer.select(s);
               else MusicPlayer.play(s, lib);
            });
            if (!this.showQueue) {
               boolean fav = Settings.get().musicFavorites.contains(s.id());
               g.image(Ids.of(fav ? "textures/ui/heart.png" : "textures/ui/heart_line.png"), G.W - 45.0F, y + 14, 10.0F, 10.0F, 64, 64, fav ? -51361 : Theme.sub());
               this.listHit(G.W - 54, y + 5, 22, 24, () -> {
                  if (!Settings.get().musicFavorites.remove(s.id())) {
                     Settings.get().musicFavorites.add(s.id());
                  }

                  this.favorites = null;
                  Sounds.play(Sounds.TOGGLE);
                  Settings.get().save();
               });
            }

            g.hline(48, y + 33, G.W - 48, Theme.line());
         }

         y += 34;
      }

      this.contentHeight = listTop - this.viewTop + (lib.isEmpty() ? 70 : lib.size() * 34) + 8;
      g.unclip();
      g.fill(0, 0, G.W, this.viewTop, Theme.bg());
      g.text(this.showQueue ? "Queue" : "Library", 12.0F, 24.0F, Theme.text(), 1.6F);
      g.right(this.showQueue ? "Library" : this.filterLabel(), G.W - 12, 28.0F, -381624, 0.65F);
      this.hit(G.W - 76, 18, 76, 20, () -> {
         if (this.showQueue) this.showQueue = false;
         else this.filter = (this.filter + 1) % 4;
         this.scroll = this.scrollTarget = 0.0F;
      });
      if (this.showQueue) {
         g.text(lib.size() + " songs", 12, 50, Theme.sub(), 0.65F);
         if (!lib.isEmpty()) {
            g.right("Stop", G.W - 12, 50, -381624, 0.65F);
            this.hit(G.W - 44, 44, 40, 16, () -> {
               MusicPlayer.stop();
               this.showQueue = false;
            });
         }
      } else {
         this.search.render(g, 10, 38, G.W - 20, 15, 0.6F);
         int by = 57;
         int bw = (G.W - 30) / 2;
         g.round(12, by, bw, 15, 8, Theme.field());
         g.center("▶  Play", 12.0F + bw / 2.0F, by + 4, -381624, 0.62F);
         this.hit(12, by, bw, 15, () -> {
            if (!lib.isEmpty()) {
               MusicPlayer.shuffle = false;
               MusicPlayer.play(lib.get(0), lib);
            }
         });
         g.round(18 + bw, by, bw, 15, 8, Theme.field());
         g.center("⇄  Shuffle", 18 + bw + bw / 2.0F, by + 4, -381624, 0.62F);
         this.hit(18 + bw, by, bw, 15, () -> {
            if (!lib.isEmpty()) {
               MusicPlayer.shuffle = true;
               MusicPlayer.play(lib.get((int)(Math.random() * lib.size())), lib);
            }
         });
      }
      g.hline(0, this.viewTop - 1, G.W, Theme.line());
      if (mini) {
         this.drawMini(g);
      }

      if (n > 0.001F) {
         this.drawNowPlaying(g, n);
      }
   }

   private int drawComputer(G g, int y) {
      NowPlaying.Track t = NowPlaying.track();
      int x = 10;
      int w = G.W - 20;
      if (t == null) {
         String err = NowPlaying.error();
         int h = 34;
         if (this.visible(y + 4, h)) {
            g.round(x, y + 4, w, h, 10, Theme.field());
            g.round(x + 7, y + 11, 20, 20, 5, Theme.dark() ? -12961220 : -3026474);
            playIcon(g, x + 18, y + 21, 4, Theme.sub(), true);
            g.text(err != null ? err : "Nothing playing on your computer", x + 34, y + 11, Theme.text(), 0.6F);
            g.text(err != null ? "" : "Play something in Spotify and it shows up here", x + 34, y + 21, Theme.sub(), 0.45F);
         }

         return y + h + 10;
      } else {
         int h = 98;
         if (this.visible(y + 4, h)) {
            int cy = y + 4;
            int bg = Theme.dark() ? -14803424 : -855305;
            g.round(x, cy, w, h, 12, bg);
            DynImage art = NowPlaying.art();
            int as = 44;
            if (art != null) {
               g.roundCover(art.id, x + 8, cy + 8, as, as, art.width(), art.height(), 6, -1);
            } else {
               g.round(x + 8, cy + 8, as, as, 6, Theme.dark() ? -12961220 : -3026474);
               g.center("♫", x + 8 + as / 2.0F, cy + 8 + as / 2.0F - 5.0F, Theme.sub(), 1.2F);
            }

            boolean spotify = t.appName().equals("Spotify");
            int tx = x + as + 16;
            int tw = w - as - 24;
            g.text(t.appName().toUpperCase(), tx, cy + 10, spotify ? -14829228 : Theme.sub(), 0.45F);
            if (t.playing()) {
               bars(g, x + w - 14, cy + 15, spotify ? -14829228 : -381624);
            }

            g.text(g.ellipsize(t.title(), tw, 0.7F), tx, cy + 19, Theme.text(), 0.7F);
            g.text(g.ellipsize(t.artist(), tw, 0.55F), tx, cy + 30, Theme.sub(), 0.55F);
            this.pcBarX = x + 10;
            this.pcBarW = w - 20;
            this.pcBarY = cy + 63;
            long dur = t.durMs();
            float f = this.pcSeeking ? this.pcSeekFrac : (dur > 0L ? (float)t.position() / (float)dur : 0.0F);
            int track = Theme.dark() ? -12040118 : -3026474;
            int fill = Theme.text();
            int bh = this.pcSeeking ? 4 : 3;
            g.round(this.pcBarX, this.pcBarY - bh / 2, this.pcBarW, bh, 2, track);
            g.round(this.pcBarX, this.pcBarY - bh / 2, Math.max(bh, Math.round(this.pcBarW * f)), bh, 2, fill);
            if (t.canSeek() && dur > 0L) {
               g.circle(Math.round(this.pcBarX + this.pcBarW * f), this.pcBarY, this.pcSeeking ? 4 : 3, fill);
            }

            long shown = this.pcSeeking ? (long)(this.pcSeekFrac * (float)dur) : t.position();
            g.text(MusicPlayer.fmt(shown), this.pcBarX, this.pcBarY + 5, Theme.sub(), 0.42F);
            if (dur > 0L) {
               g.right("-" + MusicPlayer.fmt(Math.max(0L, dur - shown)), this.pcBarX + this.pcBarW, this.pcBarY + 5, Theme.sub(), 0.42F);
            }

            int by = cy + 85;
            int mid = x + w / 2;
            prevIcon(g, mid - 32, by, 4, Theme.text());
            playIcon(g, mid, by, 6, Theme.text(), !t.playing());
            nextIcon(g, mid + 32, by, 4, Theme.text());
            this.listHit(mid - 44, by - 9, 24, 18, NowPlaying::previous);
            this.listHit(mid - 12, by - 9, 24, 18, NowPlaying::toggle);
            this.listHit(mid + 20, by - 9, 24, 18, NowPlaying::next);
         }

         return y + h + 12;
      }
   }

   public static void art(G g, MusicPlayer.Song s, int x, int y, int size) {
      g.round(x, y, size, size, Math.max(2, size / 7), s.color());
      int d = Math.round(size * 0.7F);
      g.image(s.disc(), x + (size - d) / 2.0F, y + (size - d) / 2.0F, d, d, 16, 16);
   }

   public static void bars(G g, int x, int y, int c) {
      long t = System.currentTimeMillis();

      for (int i = 0; i < 3; i++) {
         int h = 2 + (int)Math.round(4.0 * (0.5 + 0.5 * Math.sin(t / (140.0 + i * 37) + i * 1.7)));
         g.fill(x + i * 3, y - h, 2, h, c);
      }
   }

   private void drawMini(G g) {
      MusicPlayer.Song s = MusicPlayer.current();
      int y = G.H - 44;
      g.round(8, y, G.W - 16, 34, 10, Theme.dark() ? -265540562 : -168627465);
      art(g, s, 14, y + 5, 24);
      g.text(g.ellipsize(s.title(), G.W - 110, 0.7F), 44.0F, y + 8, Theme.text(), 0.7F);
      g.text(s.artist(), 44.0F, y + 19, Theme.sub(), 0.5F);
      this.hit(8, y, G.W - 60, 34, () -> {
         this.search.focused = false;
         this.nowOpen = true;
         this.nowAt = System.currentTimeMillis();
      });
      playIcon(g, G.W - 46, y + 17, 6, Theme.text(), !MusicPlayer.playing());
      this.hit(G.W - 56, y, 20, 34, MusicPlayer::toggle);
      nextIcon(g, G.W - 24, y + 17, 5, Theme.text());
      this.hit(G.W - 34, y, 26, 34, MusicPlayer::next);
      float f = Math.min(1.0F, (float)MusicPlayer.elapsedMs() / (s.seconds() * 1000.0F));
      g.fill(18, y + 32, Math.round((G.W - 36) * f), 1, -381624);
   }

   private void drawNowPlaying(G g, float e) {
      MusicPlayer.Song s = MusicPlayer.current();
      if (s == null) {
         this.nowOpen = false;
      } else {
         int top = Math.round((1.0F - e) * G.H);
         this.hits.clear();

         for (int y = 0; y < G.H; y += 4) {
            float t = (float)y / G.H;
            g.fill(0, top + y, G.W, 4, mix(darken(s.color(), 0.75F), -15987698, t));
         }

         g.round(G.W / 2 - 16, top + 18 + 2, 32, 3, 2, -1996488705);
         this.hit(0, top, G.W, 34, () -> {
            this.nowOpen = false;
            this.nowAt = System.currentTimeMillis();
         });
         float sz = MusicPlayer.playing() ? 1.0F : 0.86F;
         this.artScale = this.artScale + (sz - this.artScale) * 0.2F;
         int cover = Math.min(G.W - 40, G.H - 208);
         int size = Math.round(cover * this.artScale);
         int ax = (G.W - size) / 2;
         int ay = top + 18 + 22 + (cover - size) / 2;
         g.round(ax + 2, ay + 4, size, size, 10, 1426063360);
         art(g, s, ax, ay, size);
         int y = top + 18 + 22 + cover + 14;
         g.text(g.ellipsize(s.title(), G.W - 40, 1.0F), 20.0F, y, -1, 1.0F);
         g.text(s.artist(), 20.0F, y + 13, -1140850689, 0.7F);
         int py = y + 32;
         float f = Math.min(1.0F, (float)MusicPlayer.elapsedMs() / (s.seconds() * 1000.0F));
         g.round(20, py, G.W - 40, 3, 2, 1157627903);
         g.round(20, py, Math.max(3, Math.round((G.W - 40) * f)), 3, 2, -570425345);
         g.text(MusicPlayer.fmt(MusicPlayer.elapsedMs()), 20.0F, py + 6, -1711276033, 0.45F);
         g.right("-" + MusicPlayer.fmt(s.seconds() * 1000L - MusicPlayer.elapsedMs()), G.W - 20, py + 6, -1711276033, 0.45F);
         int cy = py + 34;
         prevIcon(g, G.W / 2 - 50, cy, 7, -1);
         this.hit(G.W / 2 - 66, cy - 14, 32, 28, MusicPlayer::previous);
         playIcon(g, G.W / 2, cy, 11, -1, !MusicPlayer.playing());
         this.hit(G.W / 2 - 16, cy - 16, 32, 32, MusicPlayer::toggle);
         nextIcon(g, G.W / 2 + 50, cy, 7, -1);
         this.hit(G.W / 2 + 34, cy - 14, 32, 28, MusicPlayer::next);
         int vy = cy + 30;
         float v = Settings.get().volume;
         g.image(Ids.of("textures/ui/speaker.png"), 14.0F, vy - 5, 9.0F, 9.0F, 64, 64, -1711276033);
         g.round(28, vy - 1, G.W - 56, 3, 2, 1157627903);
         g.round(28, vy - 1, Math.round((G.W - 56) * v), 3, 2, -570425345);
         this.hit(28, vy - 8, G.W - 56, 16, () -> {});
         this.volX = 28;
         this.volW = G.W - 56;
         this.volY = vy;
         int ry = vy + 22;
         g.center("Queue", G.W / 2.0F, ry + 2, -1, 0.65F);
         this.hit(G.W / 2 - 22, ry - 4, 44, 18, () -> {
            this.nowOpen = false;
            this.nowAt = System.currentTimeMillis();
            this.showQueue = true;
            this.scroll = this.scrollTarget = 0;
         });
         g.center("⇄", G.W / 2.0F - 40.0F, ry, MusicPlayer.shuffle ? -381624 : -1711276033, 1.0F);
         this.hit(G.W / 2 - 54, ry - 4, 28, 18, () -> {
            MusicPlayer.toggleShuffle();
            Sounds.play(Sounds.TOGGLE);
         });
         g.center(MusicPlayer.repeat == 2 ? "↻1" : "↻", G.W / 2.0F + 40.0F, ry, MusicPlayer.repeat > 0 ? -381624 : -1711276033, 1.0F);
         this.hit(G.W / 2 + 26, ry - 4, 28, 18, () -> {
            MusicPlayer.repeat = (MusicPlayer.repeat + 1) % 3;
            Sounds.play(Sounds.TOGGLE);
         });
      }
   }

   @Override
   public boolean mouseClicked(double x, double y, int button) {
      NowPlaying.Track t = NowPlaying.track();
      if (!this.nowOpen && !this.showQueue
         && t != null
         && t.canSeek()
         && t.durMs() > 0L
         && this.pcBarW > 0
         && y > this.viewTop && y < this.viewBottom
         && Math.abs(y - this.pcBarY) < 7.0
         && x >= this.pcBarX - 4
         && x <= this.pcBarX + this.pcBarW + 4) {
         this.pcSeeking = true;
         this.pcSeekFrac = (float)Math.max(0.0, Math.min(1.0, (x - this.pcBarX) / this.pcBarW));
         return true;
      } else if (this.nowOpen && this.volW > 0 && Math.abs(y - this.volY) < 8.0 && x >= this.volX - 4 && x <= this.volX + this.volW + 4) {
         this.volDrag = true;
         this.setVol(x);
         return true;
      } else {
         return super.mouseClicked(x, y, button);
      }
   }

   @Override
   public boolean mouseDragged(double x, double y, double dx, double dy) {
      if (this.pcSeeking && this.pcBarW > 0) {
         this.pcSeekFrac = (float)Math.max(0.0, Math.min(1.0, (x - this.pcBarX) / this.pcBarW));
         return true;
      } else if (this.volDrag) {
         this.setVol(x);
         return true;
      } else if (this.nowOpen && dy > 0.0 && y > 58.0 && y < 178.0) {
         if (dy > 6.0) {
            this.nowOpen = false;
            this.nowAt = System.currentTimeMillis();
         }

         return true;
      } else {
         return super.mouseDragged(x, y, dx, dy);
      }
   }

   @Override
   public boolean mouseReleased(double x, double y, int button) {
      if (this.pcSeeking) {
         this.pcSeeking = false;
         NowPlaying.Track t = NowPlaying.track();
         if (t != null) {
            NowPlaying.seek((long)(this.pcSeekFrac * (float)t.durMs()));
         }

         this.cancelPress();
         return true;
      } else if (this.volDrag) {
         this.volDrag = false;
         Settings.get().save();
         this.cancelPress();
         return true;
      } else {
         return super.mouseReleased(x, y, button);
      }
   }

   private void setVol(double x) {
      float volume = (float)Math.clamp((x - this.volX) / this.volW, 0.0, 1.0);
      if (volume == Settings.get().volume) return;
      Settings.get().volume = volume;
      if (MusicPlayer.current() != null) {
         net.minecraft.client.Minecraft.getInstance().getSoundManager().refreshCategoryVolume(net.minecraft.sounds.SoundSource.RECORDS);
      }
   }

   public static void playIcon(G g, int cx, int cy, int r, int c, boolean play) {
      if (play) {
         for (int i = -r; i <= r; i++) {
            int w = Math.round((r - Math.abs(i)) * 1.6F);
            g.fill(cx - r / 2, cy + i, w, 1, c);
         }
      } else {
         int w = Math.max(2, r * 2 / 3);
         g.round(cx - w - 1, cy - r, w, r * 2, 1, c);
         g.round(cx + 1, cy - r, w, r * 2, 1, c);
      }
   }

   public static void nextIcon(G g, int cx, int cy, int r, int c) {
      playIcon(g, cx - r / 2 - 1, cy, r, c, true);
      playIcon(g, cx + r / 2 + 2, cy, r, c, true);
   }

   public static void prevIcon(G g, int cx, int cy, int r, int c) {
      for (int k = 0; k < 2; k++) {
         int ox = cx + (k == 0 ? r / 2 + 1 : -r / 2 - 2);

         for (int i = -r; i <= r; i++) {
            int w = Math.round((r - Math.abs(i)) * 1.6F);
            g.fill(ox + r / 2 - w, cy + i, w, 1, c);
         }
      }
   }

   private static int darken(int c, float k) {
      int r = (int)((c >> 16 & 0xFF) * k);
      int gg = (int)((c >> 8 & 0xFF) * k);
      int b = (int)((c & 0xFF) * k);
      return 0xFF000000 | r << 16 | gg << 8 | b;
   }

   private static int mix(int a, int b, float t) {
      int r = (int)((a >> 16 & 0xFF) * (1.0F - t) + (b >> 16 & 0xFF) * t);
      int gg = (int)((a >> 8 & 0xFF) * (1.0F - t) + (b >> 8 & 0xFF) * t);
      int bl = (int)((a & 0xFF) * (1.0F - t) + (b & 0xFF) * t);
      return 0xFF000000 | r << 16 | gg << 8 | bl;
   }

   public void testNowPlaying() {
      this.filter = 0;
      MusicPlayer.play(MusicPlayer.SONGS.get(1), MusicPlayer.SONGS);
      this.nowOpen = true;
      this.nowAt = System.currentTimeMillis() - 1000L;
   }
}
