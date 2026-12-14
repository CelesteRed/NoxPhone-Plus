package dev.phonemod.phone.apps;

import dev.phonemod.phone.Ids;
import dev.phonemod.phone.mixin.StatsAccessor;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import dev.phonemod.phone.ui.G;
import dev.phonemod.phone.ui.Theme;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.stats.Stats;
import net.minecraft.stats.StatsCounter;

public final class StatsApp extends BaseApp {
   private static final String[] LABELS = {"Play time", "Deaths", "Time since death", "Damage taken", "Beds slept", "Mob kills", "Player kills", "Damage dealt", "Walk + sprint", "Jumps", "Swam", "Elytra flight", "Blocks mined", "Items crafted", "Trades", "Enchantments", "Chests opened", "Fish caught", "Animals bred", "Raids won"};
   private static final String[] SECTIONS = {"Survival", "Combat", "Movement", "World"};
   private static final int[] GROUPS = {5, 3, 4, 8};
   private java.lang.ref.WeakReference<StatsCounter> requested = new java.lang.ref.WeakReference<>(null);
   private long requestTime;
   private String[] snapshot;
   private int ticks;
   private static java.lang.ref.WeakReference<StatsCounter> session = new java.lang.ref.WeakReference<>(null);
   private static long sessionAt;
   private static int sessionDeaths, sessionWalk, sessionSprint;
   private static long sessionMined, sessionCrafted;
   private static int sessionKills;
   private static boolean baselineReady;
   private String sessionLine;

   /** Captures world totals so Statistics can show this session's gains. Called when the phone joins a world. */
   public static void beginSession(StatsCounter stats) {
      if (stats == null || session.get() == stats) return;
      reset(stats);
   }

   /** Forces a fresh baseline on a reconnect, where the same counter instance can be reused. */
   public static void resetSession(StatsCounter stats) {
      if (stats != null) reset(stats);
   }

   private static void reset(StatsCounter stats) {
      session = new java.lang.ref.WeakReference<>(stats);
      sessionAt = System.currentTimeMillis();
      var data = ((StatsAccessor)stats).phone$stats();
      baselineReady = !data.isEmpty();
      sessionCrafted = 0;
      sessionKills = v(data.get(Stats.CUSTOM.get(Stats.MOB_KILLS)));
      sessionDeaths = v(data.get(Stats.CUSTOM.get(Stats.DEATHS)));
      sessionWalk = v(data.get(Stats.CUSTOM.get(Stats.WALK_ONE_CM)));
      sessionSprint = v(data.get(Stats.CUSTOM.get(Stats.SPRINT_ONE_CM)));
      sessionMined = 0;
      for (var entry : data.object2IntEntrySet()) {
         if (entry.getKey().getType() == Stats.BLOCK_MINED) sessionMined += entry.getIntValue();
         else if (entry.getKey().getType() == Stats.ITEM_CRAFTED) sessionCrafted += entry.getIntValue();
      }
   }

   private static int v(Integer n) {
      return n == null ? 0 : n;
   }

   @Override
   public boolean supportsLandscape() {
      return true;
   }

   @Override
   public boolean supportsTablet() {
      return true;
   }

   public StatsApp() {
      super("stats", "Stats");
   }

   @Override
   public Identifier icon() {
      return Ids.of("textures/app/stats.png");
   }

   @Override
   public String description() {
      return "View Minecraft statistics reported by this world or server.";
   }

   @Override
   public String developer() {
      return "NoxPhone+";
   }

   @Override
   public String category() {
      return "Utilities";
   }

   @Override
   public List<String> permissions() {
      return List.of("Request vanilla statistics while open");
   }

   @Override
   public void onOpen() {
      ticks = 0;
      refresh();
   }

   private void requestIfDue() {
      Minecraft mc = Minecraft.getInstance();
      long now = System.nanoTime();
      if (mc.player != null && mc.getConnection() != null &&
         (requested.get() != mc.player.getStats() || now - requestTime >= 5_000_000_000L)) {
         requested = new java.lang.ref.WeakReference<>(mc.player.getStats());
         requestTime = now;
         mc.getConnection().send(new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.REQUEST_STATS));
      }
   }

   @Override
   public void tick() {
      if (++this.ticks >= 10) {
         this.ticks = 0;
         this.refresh();
         dev.phonemod.phone.Phone.get().dirty();
      }
   }

   private void refresh() {
      Minecraft mc = Minecraft.getInstance();
      if (mc.player == null) {
         snapshot = null;
         return;
      }
      beginSession(mc.player.getStats());
      requestIfDue();
      var data = ((StatsAccessor)mc.player.getStats()).phone$stats();
      if (!baselineReady && !data.isEmpty()) {
         long joined = sessionAt;
         reset(mc.player.getStats());
         sessionAt = joined;
      }
      long mined = -1, crafted = -1;
      for (var entry : data.object2IntEntrySet()) {
         var type = entry.getKey().getType();
         if (type == Stats.BLOCK_MINED) mined = Math.max(0, mined) + entry.getIntValue();
         if (type == Stats.ITEM_CRAFTED) crafted = Math.max(0, crafted) + entry.getIntValue();
      }
      var walk = data.get(Stats.CUSTOM.get(Stats.WALK_ONE_CM));
      var sprint = data.get(Stats.CUSTOM.get(Stats.SPRINT_ONE_CM));
      snapshot = new String[]{
         time(data.get(Stats.CUSTOM.get(Stats.PLAY_TIME))),
         count(data.get(Stats.CUSTOM.get(Stats.DEATHS))),
         time(data.get(Stats.CUSTOM.get(Stats.TIME_SINCE_DEATH))),
         hearts(data.get(Stats.CUSTOM.get(Stats.DAMAGE_TAKEN))),
         count(data.get(Stats.CUSTOM.get(Stats.SLEEP_IN_BED))),
         count(data.get(Stats.CUSTOM.get(Stats.MOB_KILLS))),
         count(data.get(Stats.CUSTOM.get(Stats.PLAYER_KILLS))),
         hearts(data.get(Stats.CUSTOM.get(Stats.DAMAGE_DEALT))),
         walk == null && sprint == null ? "—" : distance((walk == null ? 0L : walk.longValue()) + (sprint == null ? 0 : sprint)),
         count(data.get(Stats.CUSTOM.get(Stats.JUMP))),
         travel(data.get(Stats.CUSTOM.get(Stats.SWIM_ONE_CM))),
         travel(data.get(Stats.CUSTOM.get(Stats.AVIATE_ONE_CM))),
         count(mined), count(crafted),
         count(data.get(Stats.CUSTOM.get(Stats.TRADED_WITH_VILLAGER))),
         count(data.get(Stats.CUSTOM.get(Stats.ENCHANT_ITEM))),
         count(data.get(Stats.CUSTOM.get(Stats.OPEN_CHEST))),
         count(data.get(Stats.CUSTOM.get(Stats.FISH_CAUGHT))), count(data.get(Stats.CUSTOM.get(Stats.ANIMALS_BRED))),
         count(data.get(Stats.CUSTOM.get(Stats.RAID_WIN)))
      };
      sessionLine = null;
      if (baselineReady && session.get() == mc.player.getStats() && sessionAt > 0L) {
         long time = Math.max(0L, System.currentTimeMillis() - sessionAt);
         long walked = Math.max(0L, (long)v(walk) + v(sprint) - sessionWalk - sessionSprint);
         long deaths = Math.max(0L, (long)v(data.get(Stats.CUSTOM.get(Stats.DEATHS))) - sessionDeaths);
         StringBuilder line = new StringBuilder("This session ")
            .append(duration((int)Math.min(Integer.MAX_VALUE, time / 50L)));
         if (walk != null || sprint != null) line.append(" · ").append(distance(walked));
         if (mined >= 0) line.append(" · ").append(Math.max(0L, mined - sessionMined)).append(" mined");
         if (crafted >= 0) line.append(" · ").append(Math.max(0L, crafted - sessionCrafted)).append(" crafted");
         long kills = (long)v(data.get(Stats.CUSTOM.get(Stats.MOB_KILLS))) - sessionKills;
         if (kills > 0) line.append(" · ").append(kills).append(" kills");
         if (deaths > 0) line.append(" · ").append(deaths).append(" deaths");
         sessionLine = line.toString();
      }
   }

   static String count(Number n) {
      return n == null || n.longValue() < 0 ? "—" : n.toString();
   }

   private static String time(Integer ticks) {
      return ticks == null ? "—" : duration(ticks);
   }

   static String duration(int ticks) {
      long minutes = Math.max(0, ticks) / 1200L;
      long hours = minutes / 60L;
      if (hours >= 24) return hours / 24 + "d " + hours % 24 + "h";
      if (hours > 0) return hours + "h " + minutes % 60 + "m";
      return minutes + "m";
   }

   private static String travel(Integer centimeters) {
      return centimeters == null ? "—" : distance(centimeters.longValue());
   }

   static String hearts(Integer tenths) {
      return tenths == null ? "—" : String.format(java.util.Locale.ROOT, "%.1f hp", tenths / 10.0);
   }

   static String distance(long centimeters) {
      long meters = Math.max(0, centimeters) / 100L;
      if (meters < 1000) return meters + " m";
      long tenths = meters / 100L;
      return tenths / 10 + "." + tenths % 10 + " km";
   }

   @Override
   public boolean animates() {
      return moving(System.nanoTime());
   }

   @Override
   protected void draw(G g, int mx, int my, float pt) {
      this.background(g);
      g.text("Minecraft Stats", 12.0F, 25.0F, Theme.text(), 1.3F);
      this.viewTop = 48;
      if (this.sessionLine != null) {
         int y = 43;
         for (String line : g.wrap(sessionLine, G.W - 24, 0.55F)) {
            g.text(line, 12, y, Theme.sub(), 0.55F);
            y += 8;
         }
         this.viewTop = y + 6;
      }
      this.viewBottom = G.H - 30;
      if (this.snapshot == null) {
         g.center("Join a world to view stats", G.W / 2.0F, 112.0F, Theme.sub(), 0.75F);
      } else {
         g.clip(0, this.viewTop, G.W, this.viewBottom - this.viewTop);
         int columns = G.W >= 260 ? 2 : 1;
         int width = (G.W - 12) / columns;
         int rowH = columns == 1 ? 29 : 38;
         int cardH = columns == 1 ? 27 : 34;
         int y = this.viewTop - (int)this.scroll;
         int index = 0;
         for (int s = 0; s < GROUPS.length; s++) {
            g.text(SECTIONS[s], 12.0F, y, Theme.sub(), 0.55F);
            int top = y + 14;
            for (int i = 0; i < GROUPS[s]; i++, index++) {
               int cy = top + i / columns * rowH;
               int x = 10 + i % columns * width;
               if (cy + cardH <= this.viewTop || cy >= this.viewBottom) continue;
               g.round(x, cy, width - 8, cardH, 8, Theme.bg2());
               g.text(LABELS[index], x + 8, cy + (columns == 1 ? 11 : 7), Theme.sub(), 0.65F);
               g.right(this.snapshot[index], x + width - 16, cy + (columns == 1 ? 9 : 21), Theme.text(), 0.8F);
            }

            y = top + Math.ceilDiv(GROUPS[s], columns) * rowH;
         }
         g.unclip();
         this.contentHeight = y + (int)this.scroll - this.viewTop + 8;
      }
      g.center(Minecraft.getInstance().hasSingleplayerServer() ? "Single-player totals · current world" : "Server totals · current world", G.W / 2.0F, G.H - 19.0F, Theme.sub(), 0.55F);
   }
}
