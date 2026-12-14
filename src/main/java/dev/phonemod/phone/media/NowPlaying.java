package dev.phonemod.phone.media;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.phonemod.phone.data.Json;
import dev.phonemod.phone.data.Settings;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.lang.ProcessBuilder.Redirect;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

public final class NowPlaying {
   private static volatile NowPlaying.Track track;
   private static final DynImage ART = new DynImage("nowplaying", true);
   private static volatile boolean hasArt;
   private static volatile String artKey = "";
   private static volatile Images.Pixels pendingArt;
   private static volatile String error;
   private static volatile boolean started;
   private static volatile long lastRequest;
   private static volatile long seekHoldUntil;
   private static volatile long seekTo = -1L;
   private static final ExecutorService WORK = Executors.newSingleThreadExecutor(r -> {
      Thread t = new Thread(r, "phone-now-playing");
      t.setDaemon(true);
      return t;
   });
   private static NowPlaying.Backend backend;
   private static final List<String> queue = new ArrayList<>();
   private static volatile boolean fake;

   private NowPlaying() {
   }

   public static NowPlaying.Track track() {
      long now = System.nanoTime();
      if (now - lastRequest >= 1_000_000_000L || lastRequest == 0) {
         synchronized (queue) {
            lastRequest = now;
            queue.notifyAll();
         }
      }
      return track;
   }

   public static DynImage art() {
      Images.Pixels a = pendingArt;
      if (a != null) {
         pendingArt = null;
         ART.set(a.argb(), a.w(), a.h());
         hasArt = true;
      }

      return track != null && hasArt ? ART : null;
   }

   private static void artFrom(byte[] bytes) {
      try {
         pendingArt = Images.pixels(Images.fit(Images.decode(bytes, 300), 300));
      } catch (Throwable var2) {
         System.err.println("[phone] album art couldn't be read: " + var2);
      }
   }

   public static String error() {
      return error;
   }

   public static void wake() {
      if (!started) {
         started = true;
         WORK.submit(NowPlaying::loop);
      }
   }

   public static void toggle() {
      NowPlaying.Track t = track;
      if (t != null) {
         track = new NowPlaying.Track(t.app, t.title, t.artist, t.album, t.position(), t.durMs, System.currentTimeMillis(), !t.playing, t.canSeek);
      }

      command("toggle");
   }

   public static void next() {
      command("next");
   }

   public static void previous() {
      command("prev");
   }

   public static void seek(long ms) {
      NowPlaying.Track t = track;
      if (t != null && t.canSeek) {
         track = new NowPlaying.Track(t.app, t.title, t.artist, t.album, ms, t.durMs, System.currentTimeMillis(), t.playing, t.canSeek);
         seekHoldUntil = System.currentTimeMillis() + 1500L;
         synchronized (queue) {
            seekTo = ms;
            queue.notifyAll();
         }
      }
   }

   private static void command(String c) {
      synchronized (queue) {
         queue.add(c);
         queue.notifyAll();
      }
   }

   private static void loop() {
      try {
         backend = NowPlaying.Backend.forThisComputer();
      } catch (Throwable var15) {
         error = "Can't read music on this computer";
         return;
      }

      if (backend == null) {
         error = "Can't read music on this computer";
      } else {
         long lastPoll = 0L;

         while (true) {
            try {
               if (fake) {
                  Thread.sleep(500L);
               } else {
                  List<String> todo;
                  synchronized (queue) {
                     while (queue.isEmpty() && seekTo < 0 && (lastRequest == 0 || System.nanoTime() - lastRequest > 3_000_000_000L)) {
                        queue.wait();
                     }
                     long remaining = 1000L - (System.currentTimeMillis() - lastPoll);
                     if (queue.isEmpty() && seekTo < 0 && remaining > 0) {
                        queue.wait(Math.min(1000L, remaining));
                        continue;
                     }
                     todo = new ArrayList<>(queue);
                     queue.clear();
                     if (seekTo >= 0) {
                        todo.add("seek " + seekTo);
                        seekTo = -1L;
                     }
                  }

                  for (String c : todo) {
                     backend.command(c);
                  }

                  boolean acted = !todo.isEmpty();
                  long now = System.currentTimeMillis();
                  if (acted || now - lastPoll >= 1000L) {
                     if (acted) {
                        Thread.sleep(250L);
                     }

                     NowPlaying.Backend.Result r = backend.poll();
                     lastPoll = System.currentTimeMillis();
                     error = null;
                     if (r != null && r.track != null) {
                        NowPlaying.Track t = r.track;
                        if (System.currentTimeMillis() < seekHoldUntil && track != null) {
                           t = new NowPlaying.Track(
                              t.app, t.title, t.artist, t.album, track.position(), t.durMs, System.currentTimeMillis(), t.playing, t.canSeek
                           );
                        }

                        track = t;
                        String key = t.app + "|" + t.title + "|" + t.artist;
                        if (!key.equals(artKey)) {
                           artKey = key;
                           hasArt = false;
                           byte[] a = r.art != null ? r.art : backend.artFor(r);
                           if (a != null) {
                              artFrom(a);
                           }
                        } else if (r.art != null && !hasArt) {
                           artFrom(r.art);
                        }
                     } else {
                        track = null;
                     }
                  }

               }
            } catch (InterruptedException var16) {
               return;
            } catch (IOException var17) {
               error = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("linux")
                  ? "Install playerctl to see what's playing"
                  : "Can't read music on this computer";
               track = null;

               try {
                  Thread.sleep(10000L);
               } catch (InterruptedException var13) {
                  return;
               }
            } catch (Throwable var18) {
               error = var18.getMessage();

               try {
                  Thread.sleep(3000L);
               } catch (InterruptedException var12) {
                  return;
               }
            }
         }
      }
   }

   public static void testFake() {
      fake = true;
      started = true;
      track = new NowPlaying.Track("Spotify.exe", "Blinding Lights", "The Weeknd", "After Hours", 83000L, 200000L, System.currentTimeMillis(), true, true);
      BufferedImage img = new BufferedImage(64, 64, 1);
      Graphics2D gr = img.createGraphics();
      gr.setPaint(new GradientPaint(0.0F, 0.0F, new Color(14689374), 64.0F, 64.0F, new Color(1710656)));
      gr.fillRect(0, 0, 64, 64);
      gr.dispose();
      pendingArt = Images.pixels(img);
   }

   private static String s(JsonObject o, String k) {
      return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : "";
   }

   private static double num(String s) {
      try {
         return Double.parseDouble(s.trim().replace(',', '.'));
      } catch (Exception var2) {
         return 0.0;
      }
   }

   private abstract static class Backend {
      abstract NowPlaying.Backend.Result poll() throws Exception;

      abstract void command(String var1) throws Exception;

      byte[] artFor(NowPlaying.Backend.Result r) {
         if (r.artUrl != null && !r.artUrl.isBlank()) {
            try {
               if (r.artUrl.startsWith("file://")) {
                  return MediaLimits.file(Path.of(URI.create(r.artUrl)), 4_000_000);
               } else {
                  if (Settings.get().offlineMode) return null;
                  return Settings.internet().get(URI.create(r.artUrl), 4_000_000);
               }
            } catch (Exception var5) {
               return null;
            }
         } else {
            return null;
         }
      }

      static NowPlaying.Backend forThisComputer() throws Exception {
         String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
         if (os.contains("win")) {
            return new NowPlaying.Windows();
         } else {
            return (NowPlaying.Backend)(os.contains("mac") ? new NowPlaying.Mac() : new NowPlaying.Linux());
         }
      }

      static String run(long timeoutMs, String... cmd) throws Exception {
         Process p = new ProcessBuilder(cmd).redirectError(Redirect.DISCARD).start();
         if (!p.waitFor(timeoutMs, TimeUnit.MILLISECONDS)) {
            p.destroyForcibly();
            return null;
         } else {
            byte[] out = p.getInputStream().readAllBytes();
            return p.exitValue() == 0 ? new String(out, StandardCharsets.UTF_8).trim() : null;
         }
      }

      static final class Result {
         NowPlaying.Track track;
         byte[] art;
         String artUrl;
      }
   }

   private static final class Linux extends NowPlaying.Backend {
      private static final String[] PLAYERS = new String[]{"-p", "spotify,%any"};

      @Override
      NowPlaying.Backend.Result poll() throws Exception {
         String r = run(
            3000L,
            "playerctl",
            PLAYERS[0],
            PLAYERS[1],
            "metadata",
            "--format",
            "{{playerName}}\t{{title}}\t{{artist}}\t{{album}}\t{{mpris:length}}\t{{position}}\t{{status}}\t{{mpris:artUrl}}"
         );
         if (r != null && !r.isBlank()) {
            String[] p = r.split("\t", -1);
            if (p.length >= 7 && !p[1].isBlank()) {
               NowPlaying.Backend.Result res = new NowPlaying.Backend.Result();
               res.track = new NowPlaying.Track(
                  p[0],
                  p[1],
                  p[2],
                  p[3],
                  (long)(NowPlaying.num(p[5]) / 1000.0),
                  (long)(NowPlaying.num(p[4]) / 1000.0),
                  System.currentTimeMillis(),
                  p[6].equalsIgnoreCase("Playing"),
                  true
               );
               if (p.length > 7) {
                  res.artUrl = p[7];
               }

               return res;
            } else {
               return null;
            }
         } else {
            return null;
         }
      }

      @Override
      void command(String c) throws Exception {
         String[] p = c.split(" ");
         String var3 = p[0];
         switch (var3) {
            case "toggle":
               run(3000L, "playerctl", PLAYERS[0], PLAYERS[1], "play-pause");
               break;
            case "next":
               run(3000L, "playerctl", PLAYERS[0], PLAYERS[1], "next");
               break;
            case "prev":
               run(3000L, "playerctl", PLAYERS[0], PLAYERS[1], "previous");
               break;
            case "seek":
               run(3000L, "playerctl", PLAYERS[0], PLAYERS[1], "position", String.valueOf(Long.parseLong(p[1]) / 1000.0));
         }
      }
   }

   private static final class Mac extends NowPlaying.Backend {
      private String app = "Spotify";

      private static boolean running(String app) throws Exception {
         String r = run(3000L, "osascript", "-e", "application \"" + app + "\" is running");
         return "true".equals(r);
      }

      @Override
      NowPlaying.Backend.Result poll() throws Exception {
         this.app = running("Spotify") ? "Spotify" : (running("Music") ? "Music" : null);
         if (this.app == null) {
            return null;
         } else {
            boolean spotify = this.app.equals("Spotify");
            String script = "tell application \""
               + this.app
               + "\"\nif player state is stopped then return \"\"\nset t to current track\nset d to duration of t\nreturn (name of t) & \"\\t\" & (artist of t) & \"\\t\" & (album of t) & \"\\t\" & d & \"\\t\" & (player position) & \"\\t\" & (player state as string)"
               + (spotify ? " & \"\\t\" & (artwork url of t)" : "")
               + "\nend tell";
            String r = run(4000L, "osascript", "-e", script);
            if (r != null && !r.isBlank()) {
               String[] p = r.split("\t", -1);
               if (p.length < 6) {
                  return null;
               } else {
                  double dur = NowPlaying.num(p[3]);
                  long durMs = spotify ? (long)dur : (long)(dur * 1000.0);
                  NowPlaying.Backend.Result res = new NowPlaying.Backend.Result();
                  res.track = new NowPlaying.Track(
                     this.app,
                     p[0],
                     p[1],
                     p[2],
                     (long)(NowPlaying.num(p[4]) * 1000.0),
                     durMs,
                     System.currentTimeMillis(),
                     p[5].equalsIgnoreCase("playing"),
                     true
                  );
                  if (p.length > 6) {
                     res.artUrl = p[6];
                  }

                  return res;
               }
            } else {
               return null;
            }
         }
      }

      @Override
      void command(String c) throws Exception {
         String var3 = c.split(" ")[0];

         String what = switch (var3) {
            case "toggle" -> "playpause";
            case "next" -> "next track";
            case "prev" -> "previous track";
            case "seek" -> "set player position to " + Long.parseLong(c.split(" ")[1]) / 1000.0;
            default -> null;
         };
         if (what != null) {
            run(3000L, "osascript", "-e", "tell application \"" + this.app + "\" to " + what);
         }
      }
   }

   public record Track(String app, String title, String artist, String album, long posMs, long durMs, long readAt, boolean playing, boolean canSeek) {
      public long position() {
         long p = this.playing ? this.posMs + (System.currentTimeMillis() - this.readAt) : this.posMs;
         return this.durMs > 0L ? Math.max(0L, Math.min(this.durMs, p)) : Math.max(0L, p);
      }

      public String appName() {
         String a = this.app == null ? "" : this.app.toLowerCase(Locale.ROOT);
         if (a.contains("spotify")) {
            return "Spotify";
         } else if (a.contains("music")) {
            return "Music";
         } else if (a.contains("chrome")) {
            return "Chrome";
         } else if (a.contains("firefox")) {
            return "Firefox";
         } else if (a.contains("edge")) {
            return "Edge";
         } else {
            return this.app != null && !this.app.isBlank() ? this.app.replaceAll("\\.exe$", "") : "Your computer";
         }
      }
   }

   private static final class Windows extends NowPlaying.Backend {
      private Process proc;
      private boolean loggedArt;
      private Writer in;
      private BufferedReader out;

      private void ensure() throws Exception {
         if (this.proc == null || !this.proc.isAlive()) {
            Path script = Json.dir("cache").resolve("nowplaying.ps1");

            try (InputStream s = NowPlaying.class.getResourceAsStream("/assets/phone/nowplaying.ps1")) {
               if (s == null) {
                  throw new IllegalStateException("missing script");
               }

               Files.write(script, s.readAllBytes());
            }

            this.proc = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-File", script.toString())
               .redirectError(Redirect.DISCARD)
               .start();
            this.in = new OutputStreamWriter(this.proc.getOutputStream(), StandardCharsets.UTF_8);
            this.out = new BufferedReader(new InputStreamReader(this.proc.getInputStream(), StandardCharsets.UTF_8));
         }
      }

      private String ask(String c) throws Exception {
         this.ensure();
         this.in.write(c + "\n");
         this.in.flush();
         String line = this.out.readLine();
         if (line == null) {
            this.proc.destroy();
            this.proc = null;
            throw new IllegalStateException("helper stopped");
         } else {
            while (line != null && !line.startsWith("{")) {
               line = this.out.readLine();
            }

            return line;
         }
      }

      @Override
      NowPlaying.Backend.Result poll() throws Exception {
         String line = this.ask("poll");
         if (line == null) {
            return null;
         } else {
            JsonObject o = JsonParser.parseString(line).getAsJsonObject();
            if (o.has("err")) {
               throw new IllegalStateException(o.get("err").getAsString());
            } else if (!o.has("none") && o.has("title") && !o.get("title").getAsString().isBlank()) {
               NowPlaying.Backend.Result r = new NowPlaying.Backend.Result();
               long now = System.currentTimeMillis();
               boolean playing = o.get("playing").getAsBoolean();
               long pos = o.get("pos").getAsLong();
               if (playing && o.has("upd") && o.get("upd").getAsLong() > 0L) {
                  long ahead = o.get("now").getAsLong() - o.get("upd").getAsLong();
                  if (ahead > 0L && ahead < 21600000L) {
                     pos += ahead;
                  }
               }

               r.track = new NowPlaying.Track(
                  NowPlaying.s(o, "app"),
                  NowPlaying.s(o, "title"),
                  NowPlaying.s(o, "artist"),
                  NowPlaying.s(o, "album"),
                  pos,
                  o.get("dur").getAsLong(),
                  now,
                  playing,
                  o.has("seek") && o.get("seek").getAsBoolean()
               );
               if (o.has("art") && !o.get("art").isJsonNull()) {
                  r.art = Base64.getDecoder().decode(o.get("art").getAsString());
               }

               if (o.has("artErr") && !this.loggedArt) {
                  this.loggedArt = true;
                  System.err.println("[phone] Windows artwork unavailable");
               }

               return r;
            } else {
               return null;
            }
         }
      }

      @Override
      void command(String c) throws Exception {
         this.ask(c);
      }
   }
}
