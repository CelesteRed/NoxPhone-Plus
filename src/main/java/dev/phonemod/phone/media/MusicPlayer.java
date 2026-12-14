package dev.phonemod.phone.media;

import dev.phonemod.phone.data.Settings;
import dev.phonemod.phone.net.Nearby;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance.Attenuation;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.ChannelAccess.ChannelHandle;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

public final class MusicPlayer {
   public static final List<MusicPlayer.Song> SONGS = List.of(
      new MusicPlayer.Song("13", "13", "C418", 178, -9541032),
      new MusicPlayer.Song("cat", "cat", "C418", 185, -10771663),
      new MusicPlayer.Song("blocks", "blocks", "C418", 345, -3910869),
      new MusicPlayer.Song("chirp", "chirp", "C418", 185, -4905430),
      new MusicPlayer.Song("far", "far", "C418", 174, -8405186),
      new MusicPlayer.Song("mall", "mall", "C418", 197, -9810000),
      new MusicPlayer.Song("mellohi", "mellohi", "C418", 96, -4883006),
      new MusicPlayer.Song("stal", "stal", "C418", 150, -13750730),
      new MusicPlayer.Song("strad", "strad", "C418", 188, -1513248),
      new MusicPlayer.Song("ward", "ward", "C418", 251, -13668806),
      new MusicPlayer.Song("11", "11", "C418", 71, -14013910),
      new MusicPlayer.Song("wait", "wait", "C418", 238, -12944440),
      new MusicPlayer.Song("pigstep", "Pigstep", "Lena Raine", 149, -7456209),
      new MusicPlayer.Song("otherside", "otherside", "Lena Raine", 195, -12607312),
      new MusicPlayer.Song("5", "5", "Samuel Åberg", 178, -11628654),
      new MusicPlayer.Song("relic", "Relic", "Aaron Cherof", 218, -11756888),
      new MusicPlayer.Song("creator", "Creator", "Lena Raine", 176, -2057682),
      new MusicPlayer.Song("creator_music_box", "Creator (Music Box)", "Lena Raine", 73, -2513855),
      new MusicPlayer.Song("precipice", "Precipice", "Aaron Cherof", 299, -7448006),
      new MusicPlayer.Song("tears", "Tears", "Amos Roddy", 175, -8410920),
      new MusicPlayer.Song("lava_chicken", "Lava Chicken", "Hyper Potions", 134, -2070994)
   );
   private static MusicPlayer.Song current;
   private static SoundInstance inst;
   private static boolean paused, focusPaused;
   private static long elapsedMs;
   private static List<MusicPlayer.Song> queue = new ArrayList<>();
   private static List<Song> original = List.of();
   private static List<Song> discs = List.of();
   private static java.lang.ref.WeakReference<Inventory> inventory = new java.lang.ref.WeakReference<>(null);
   private static int revision, checkedTick;
   private static int index;
   private static int historyRevision;
   public static boolean shuffle;
   public static int repeat;

   private MusicPlayer() {
   }

   public static MusicPlayer.Song current() {
      return current;
   }

   public static boolean playing() {
      return current != null && !paused;
   }

   public static boolean paused() {
      return paused;
   }

   public static long elapsedMs() {
      return elapsedMs;
   }

   public static MusicPlayer.Song song(String id) {
      for (MusicPlayer.Song s : SONGS) {
         if (s.id().equals(id)) {
            return s;
         }
      }

      return null;
   }

   public static List<MusicPlayer.Song> owned() {
      LocalPlayer p = Minecraft.getInstance().player;
      if (p == null) return List.of();
      Inventory inv = p.getInventory();
      if (inventory.get() != inv || revision != inv.getTimesChanged() || p.tickCount - checkedTick >= 10) {
         if (inventory.get() != inv) inventory = new java.lang.ref.WeakReference<>(inv);
         checkedTick = p.tickCount;
         revision = inv.getTimesChanged();
         List<Song> out = new ArrayList<>();
         Set<String> have = new HashSet<>();

         for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack st = inv.getItem(i);
            if (!st.isEmpty()) {
               String path = BuiltInRegistries.ITEM.getKey(st.getItem()).getPath();
               if (path.startsWith("music_disc_")) {
                  have.add(path.substring("music_disc_".length()));
               }
            }
         }

         for (MusicPlayer.Song s : SONGS) {
            if (have.contains(s.id)) {
               out.add(s);
            }
         }

         if (!out.equals(discs)) discs = List.copyOf(out);
      }
      return discs;
   }

   public static void play(MusicPlayer.Song s, List<MusicPlayer.Song> list) {
      original = List.copyOf(list);
      reorder(s);
      start(s);
   }

   public static List<Song> queue() {
      return queue;
   }

   public static int historyRevision() {
      return historyRevision;
   }

   /** Case-insensitive match on a disc title or artist used by library search. */
   public static boolean matches(Song song, String query) {
      if (query == null || query.isBlank()) return true;
      String q = query.trim().toLowerCase(java.util.Locale.ROOT);
      return song.title().toLowerCase(java.util.Locale.ROOT).contains(q)
         || song.artist().toLowerCase(java.util.Locale.ROOT).contains(q);
   }

   /** Returns a copy of the queue with one entry moved, or the same list for an invalid request. */
   static List<Song> moved(List<Song> list, int from, int to) {
      if (list == null || from == to || from < 0 || to < 0 || from >= list.size() || to >= list.size()) return list;
      List<Song> next = new ArrayList<>(list);
      next.add(to, next.remove(from));
      return List.copyOf(next);
   }

   public static void move(int from, int to) {
      List<Song> next = moved(queue, from, to);
      if (next == queue) return;
      queue = next;
      if (!shuffle) original = queue;
      if (current != null) index = Math.max(0, queue.indexOf(current));
   }

   private static void remember(Song s) {
      List<String> history = Settings.get().musicHistory;
      if (history == null) {
         history = new ArrayList<>();
         Settings.get().musicHistory = history;
      }

      if (history.isEmpty() || !s.id().equals(history.getFirst())) {
         history.remove(s.id());
         history.add(0, s.id());
         while (history.size() > 20) history.removeLast();
         historyRevision++;
         Settings.get().save();
      }
   }

   public static void toggleShuffle() {
      shuffle = !shuffle;
      if (current != null) reorder(current);
   }

   private static void reorder(Song s) {
      queue = original;
      if (shuffle) {
         queue = new ArrayList<>(original);
         Collections.shuffle(queue);
         queue.remove(s);
         queue.add(0, s);
         queue = List.copyOf(queue);
      }

      index = Math.max(0, queue.indexOf(s));
   }

   public static void select(Song song) {
      int pos = queue.indexOf(song);
      if (pos < 0) return;
      index = pos;
      start(song);
   }

   private static void start(MusicPlayer.Song s) {
      focusPaused = false;
      stopSound();
      current = s;
      paused = false;
      elapsedMs = 0L;
      remember(s);
      float vol = Math.max(0.0F, Math.min(1.0F, Settings.get().volume));
      inst = new SimpleSoundInstance(
         s.sound().location(), SoundSource.RECORDS, 1.0F, 1.0F, RandomSource.create(), false, 0, Attenuation.NONE, 0.0, 0.0, 0.0, true
      ) {
         @Override public boolean canStartSilent() { return true; }

         @Override public float getVolume() {
            return super.getVolume() * Math.clamp(Settings.get().volume, 0F, 1F);
         }
      };
      Minecraft.getInstance().getSoundManager().play(inst);
      Nearby.share(s.sound(), 1.0F, vol, "music");
   }

   public static void focus(boolean competing) {
      if (competing && playing()) {
         toggle();
         focusPaused = true;
      } else if (!competing && focusPaused && paused) {
         toggle();
      }
   }

   public static void toggle() {
      focusPaused = false;
      if (current != null) {
         if (paused) {
            paused = false;
            if (!channel(true)) {
               start(current);
            } else {
               Nearby.share(current.sound(), 1.0F, Settings.get().volume, "music");
            }
         } else {
            paused = true;
            if (!channel(false)) stopSound();
            Nearby.shareStop("music");
         }
      }
   }

   public static void next() {
      if (!queue.isEmpty()) {
         index = (index + 1) % queue.size();
         start(queue.get(index));
      }
   }

   public static void previous() {
      if (current != null) {
         if (elapsedMs <= 3000L && !queue.isEmpty()) {
            index = (index - 1 + queue.size()) % queue.size();
            start(queue.get(index));
         } else {
            start(current);
         }
      }
   }

   public static void stop() {
      focusPaused = false;
      stopSound();
      current = null;
      original = queue = List.of();
      paused = false;
      Nearby.shareStop("music");
   }

   private static void stopSound() {
      if (inst != null) {
         Minecraft.getInstance().getSoundManager().stop(inst);
      }

      inst = null;
   }

   public static void tick() {
      Minecraft mc = Minecraft.getInstance();
      if (current != null) {
         if (mc.level == null) {
            stop();
         } else if (!paused && !mc.isPaused()) {
            elapsedMs += 50L;
            boolean over = elapsedMs > current.seconds * 1000L + 400L || elapsedMs > 2500L && inst != null && !mc.getSoundManager().isActive(inst);
            if (over) {
               if (repeat == 2) {
                  start(current);
               } else if (index + 1 >= queue.size() && repeat == 0) {
                  stop();
               } else {
                  next();
               }
            }
         }
      }
   }

   private static boolean channel(boolean resume) {
      if (inst == null) {
         return false;
      } else {
         try {
            Object engine = null;
            SoundManager sm = Minecraft.getInstance().getSoundManager();

            for (Field f : sm.getClass().getDeclaredFields()) {
               if (f.getType() == SoundEngine.class) {
                  f.setAccessible(true);
                  engine = f.get(sm);
               }
            }

            if (engine == null) {
               return false;
            }

            for (Field fx : engine.getClass().getDeclaredFields()) {
               if (Map.class.isAssignableFrom(fx.getType())) {
                  fx.setAccessible(true);
                  if (((Map)fx.get(engine)).get(inst) instanceof ChannelHandle h) {
                     h.execute(c -> {
                        if (resume) {
                           c.unpause();
                        } else {
                           c.pause();
                        }
                     });
                     return true;
                  }
               }
            }
         } catch (Throwable var9) {
         }

         return false;
      }
   }

   public static String fmt(long ms) {
      long s = Math.max(0L, ms / 1000L);
      long seconds = s % 60L;
      return s / 60L + (seconds < 10 ? ":0" : ":") + seconds;
   }

   public record Song(String id, String title, String artist, int seconds, int color) {
      public Identifier disc() {
         return Identifier.withDefaultNamespace("textures/item/music_disc_" + this.id + ".png");
      }

      public SoundEvent sound() {
         return SoundEvent.createVariableRangeEvent(Identifier.withDefaultNamespace("music_disc." + this.id));
      }
   }
}
