package dev.phonemod.phone.web;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * The player's own Chrome, Edge or another Chromium browser, run without a window and shown on the
 * phone as pictures. It's here for sites whose videos Rinku can't play: Rinku's Chromium has no
 * H.264, and TikTok has nothing else.
 *
 * It gets a profile folder of its own, so the player's tabs, history, passwords and extensions are
 * not touched or used; signing in to a site is remembered in that folder only. It's driven through
 * the DevTools protocol on a port that only this computer can reach, picked by the browser.
 *
 * No Minecraft classes here. Callbacks come from background threads.
 */
public final class HiddenBrowser implements AutoCloseable {
    /** an installed browser */
    public record App(String name, Path file) {}

    public enum State { STARTING, RUNNING, IN_USE, FAILED, CLOSED }

    /** keys that aren't text */
    public enum Key {
        BACKSPACE(8, "Backspace", null), TAB(9, "Tab", null), ENTER(13, "Enter", "\r"), END(35, "End", null), HOME(36, "Home", null),
        LEFT(37, "ArrowLeft", null), UP(38, "ArrowUp", null), RIGHT(39, "ArrowRight", null), DOWN(40, "ArrowDown", null), DELETE(46, "Delete", null);

        final int code;
        final String name, text;

        Key(int code, String name, String text) {
            this.code = code;
            this.name = name;
            this.text = text;
        }
    }

    private static final int QUALITY = 82;
    private static final long START_MS = 20_000;

    private final App app;
    private final Path profile;
    private final String startScript, firstUrl;
    private final Consumer<byte[]> frames;
    private final AtomicInteger ids = new AtomicInteger();
    private final Map<Integer, CompletableFuture<JsonObject>> waiting = new ConcurrentHashMap<>();
    /** the page, then any sign-in window it opened; the last one is shown */
    private final List<Tab> tabs = new CopyOnWriteArrayList<>();
    private volatile State state = State.STARTING;
    private volatile Process process;
    private volatile WebSocket socket;
    private CompletableFuture<?> sending = CompletableFuture.completedFuture(null);
    private volatile boolean dark;
    private volatile int width, height;
    private boolean pressed;

    private static final class Tab {
        final String target, session;
        volatile String url = "";

        Tab(String target, String session) {
            this.target = target;
            this.session = session;
        }
    }

    /**
     * Starts the browser in the background.
     *
     * @param dark which look sites that follow the device should use
     * @param startScript runs in every page before the site's own code
     * @param frames gets each new picture as JPEG bytes; the next one is sent after it returns
     */
    public HiddenBrowser(App app, Path profile, int width, int height, boolean dark, String startScript, String url, Consumer<byte[]> frames) {
        this.app = app;
        this.profile = profile;
        this.width = width;
        this.height = height;
        this.dark = dark;
        this.startScript = startScript;
        this.firstUrl = url;
        this.frames = frames;
        Thread t = new Thread(this::start, "phone-browser");
        t.setDaemon(true);
        t.start();
    }

    // ---------- finding one ----------

    /** the browser to use, or null; -Dphone.browser=/path/to/browser picks one */
    public static App find() {
        String chosen = System.getProperty("phone.browser");
        if (chosen != null && Files.isRegularFile(Path.of(chosen))) return new App("your browser", Path.of(chosen));
        for (App a : candidates(System.getProperty("os.name", ""), System.getenv())) {
            if (Files.isRegularFile(a.file())) return a;
        }
        return null;
    }

    static List<App> candidates(String osName, Map<String, String> env) {
        List<App> list = new ArrayList<>();
        String os = osName.toLowerCase(Locale.ROOT);
        if (os.startsWith("windows")) {
            String[][] known = {{"Google Chrome", "Google\\Chrome\\Application\\chrome.exe"}, {"Microsoft Edge", "Microsoft\\Edge\\Application\\msedge.exe"},
                {"Brave", "BraveSoftware\\Brave-Browser\\Application\\brave.exe"}};
            for (String[] k : known) for (String root : new String[]{"ProgramFiles", "ProgramFiles(x86)", "LOCALAPPDATA"}) {
                String dir = env.get(root);
                if (dir != null && !dir.isBlank()) list.add(new App(k[0], Path.of(dir + "\\" + k[1])));
            }
        } else if (os.startsWith("mac")) {
            for (String name : new String[]{"Google Chrome", "Microsoft Edge", "Brave Browser", "Chromium"}) {
                list.add(new App(name, Path.of("/Applications/" + name + ".app/Contents/MacOS/" + name)));
            }
        } else {
            String[][] known = {{"Google Chrome", "google-chrome-stable"}, {"Google Chrome", "google-chrome"}, {"Microsoft Edge", "microsoft-edge-stable"},
                {"Brave", "brave-browser"}, {"Chromium", "chromium"}, {"Chromium", "chromium-browser"}};
            for (String[] k : known) for (String dir : env.getOrDefault("PATH", "/usr/bin").split(File.pathSeparator)) {
                if (!dir.isBlank()) list.add(new App(k[0], Path.of(dir, k[1])));
            }
        }
        return list;
    }

    /** where its profile goes: with the player's other app data, never in the game folder people zip up and share */
    public static Path profileDir(String name) {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT), home = System.getProperty("user.home", ".");
        String local = System.getenv("LOCALAPPDATA"), xdg = System.getenv("XDG_DATA_HOME");
        Path base = os.startsWith("windows") ? local != null && !local.isBlank() ? Path.of(local) : Path.of(home, "AppData", "Local")
            : os.startsWith("mac") ? Path.of(home, "Library", "Application Support")
            : xdg != null && !xdg.isBlank() ? Path.of(xdg) : Path.of(home, ".local", "share");
        return base.resolve("NoxPhonePlus").resolve(name);
    }

    // ---------- starting ----------

    private List<String> command() {
        return List.of(app.file().toString(), "--headless=new", "--remote-debugging-port=0", "--user-data-dir=" + profile.toAbsolutePath(),
            "--window-size=" + width + "," + height, "--force-device-scale-factor=1", "--autoplay-policy=no-user-gesture-required",
            "--no-first-run", "--no-default-browser-check", "--disable-extensions", "--disable-sync", "--disable-background-mode",
            "--disable-features=msImplicitSignin,Translate", "about:blank");
    }

    private void start() {
        try {
            Files.createDirectories(profile);
            if (!claim()) {
                state = State.IN_USE;
                return;
            }
            Path portFile = profile.resolve("DevToolsActivePort");
            Files.deleteIfExists(portFile);
            Process p = new ProcessBuilder(command()).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
            process = p;
            Runtime.getRuntime().addShutdownHook(new Thread(p::destroyForcibly, "phone-browser-exit"));
            remember(p);
            String[] address = null;
            for (long end = System.currentTimeMillis() + START_MS; address == null && System.currentTimeMillis() < end && p.isAlive(); Thread.sleep(50)) {
                if (Files.isRegularFile(portFile)) address = address(Files.readString(portFile));
            }
            if (address == null) {
                stop(p.isAlive() ? State.FAILED : State.IN_USE);
                return;
            }
            socket = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build().newWebSocketBuilder()
                .buildAsync(URI.create("ws://127.0.0.1:" + address[0] + address[1]), new Reader()).get(10, TimeUnit.SECONDS);
            send(null, "Browser.setDownloadBehavior", object("behavior", "deny"));
            String target = null;
            for (JsonElement e : send(null, "Target.getTargets", null).get(10, TimeUnit.SECONDS).getAsJsonArray("targetInfos")) {
                if (e.getAsJsonObject().get("type").getAsString().equals("page")) target = e.getAsJsonObject().get("targetId").getAsString();
            }
            if (target == null) target = send(null, "Target.createTarget", object("url", "about:blank")).get(10, TimeUnit.SECONDS).get("targetId").getAsString();
            attach(target).get(10, TimeUnit.SECONDS);
            JsonObject discover = new JsonObject();
            discover.addProperty("discover", true);
            send(null, "Target.setDiscoverTargets", discover);
            if (state == State.CLOSED) {
                stop(State.CLOSED);
                return;
            }
            state = State.RUNNING;
            load(firstUrl);
        } catch (InterruptedException interrupted) {
            stop(State.CLOSED);
        } catch (Exception e) {
            if (state != State.CLOSED) System.err.println("[phone] couldn't start the hidden browser: " + e);
            stop(state == State.CLOSED ? State.CLOSED : State.FAILED);
        }
    }

    /** the port and path in Chromium's DevToolsActivePort file, or null while it's incomplete */
    static String[] address(String file) {
        String[] lines = file.strip().split("\\R");
        return lines.length == 2 && lines[0].matches("[1-9][0-9]{0,4}") && lines[1].matches("/devtools/browser/[A-Za-z0-9-]+") ? lines : null;
    }

    private Path note() { return profile.resolve("phone-browser.txt"); }

    /** remembers which browser belongs to which game, so a crashed game's browser can be cleaned up */
    private void remember(Process p) throws IOException {
        ProcessHandle game = ProcessHandle.current();
        Files.writeString(note(), p.pid() + " " + started(p.toHandle()) + " " + game.pid() + " " + started(game));
    }

    private static long started(ProcessHandle h) { return h.info().startInstant().map(Instant::toEpochMilli).orElse(0L); }

    private static ProcessHandle running(String pid, String start) {
        return ProcessHandle.of(Long.parseLong(pid)).filter(h -> h.isAlive() && started(h) == Long.parseLong(start)).orElse(null);
    }

    /** false while another running game uses this profile; a browser left over from a crash is closed */
    private boolean claim() {
        try {
            String[] n = Files.readString(note()).strip().split(" ");
            ProcessHandle browser = running(n[0], n[1]), game = running(n[2], n[3]);
            if (browser == null) return true;
            if (game != null && game.pid() != ProcessHandle.current().pid()) return false;
            kill(browser);
            browser.onExit().get(5, TimeUnit.SECONDS);
        } catch (Exception noneBefore) {
            // first start, or the note is unreadable
        }
        return true;
    }

    private static void kill(ProcessHandle h) {
        h.descendants().forEach(ProcessHandle::destroyForcibly);
        h.destroyForcibly();
    }

    /** ends the browser, giving it a moment to save its cookies */
    private void stop(State end) {
        state = end;
        Process p = process;
        WebSocket ws = socket;
        if (p != null && p.isAlive()) {
            Thread t = new Thread(() -> {
                try {
                    if (ws != null) {
                        send(null, "Browser.close", null);
                        if (p.waitFor(4, TimeUnit.SECONDS)) return;
                    }
                } catch (InterruptedException ignored) {
                }
                kill(p.toHandle());
            }, "phone-browser-close");
            t.start();
        }
        waiting.values().forEach(f -> f.completeExceptionally(new IOException("browser closed")));
        waiting.clear();
        tabs.clear();
    }

    @Override
    public void close() {
        if (state != State.CLOSED) stop(State.CLOSED);
    }

    // ---------- the protocol ----------

    private static JsonObject object(String key, String value) {
        JsonObject o = new JsonObject();
        o.addProperty(key, value);
        return o;
    }

    private CompletableFuture<JsonObject> send(String session, String method, JsonObject params) {
        CompletableFuture<JsonObject> answer = new CompletableFuture<>();
        WebSocket ws = socket;
        if (ws == null) {
            answer.completeExceptionally(new IOException("browser not running"));
            return answer;
        }
        int id = ids.incrementAndGet();
        JsonObject o = new JsonObject();
        o.addProperty("id", id);
        o.addProperty("method", method);
        if (params != null) o.add("params", params);
        if (session != null) o.addProperty("sessionId", session);
        waiting.put(id, answer);
        synchronized (this) {
            // one message at a time, in order
            sending = sending.handle((x, e) -> null).thenCompose(x -> ws.sendText(o.toString(), true));
            sending.whenComplete((x, e) -> {
                if (e != null && waiting.remove(id) != null) answer.completeExceptionally(e);
            });
        }
        return answer;
    }

    private final class Reader implements WebSocket.Listener {
        private final StringBuilder text = new StringBuilder();

        @Override
        public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
            text.append(data);
            if (last) {
                String message = text.toString();
                text.setLength(0);
                try {
                    received(JsonParser.parseString(message).getAsJsonObject());
                } catch (RuntimeException e) {
                    System.err.println("[phone] hidden browser message ignored: " + e);
                }
            }
            ws.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onClose(WebSocket ws, int code, String reason) {
            gone();
            return null;
        }

        @Override public void onError(WebSocket ws, Throwable error) { gone(); }

        private void gone() {
            if (state != State.CLOSED) stop(State.FAILED);
        }
    }

    private void received(JsonObject o) {
        if (o.has("id")) {
            CompletableFuture<JsonObject> f = waiting.remove(o.get("id").getAsInt());
            if (f == null) return;
            if (o.has("error")) f.completeExceptionally(new IOException(o.get("error").toString()));
            else f.complete(o.has("result") ? o.getAsJsonObject("result") : new JsonObject());
            return;
        }
        JsonObject p = o.getAsJsonObject("params");
        String session = o.has("sessionId") ? o.get("sessionId").getAsString() : null;
        switch (o.get("method").getAsString()) {
            case "Page.screencastFrame" -> {
                Tab t = shown();
                if (t != null && t.session.equals(session)) frames.accept(Base64.getDecoder().decode(p.get("data").getAsString()));
                JsonObject ack = new JsonObject();
                ack.add("sessionId", p.get("sessionId"));
                send(session, "Page.screencastFrameAck", ack);
            }
            case "Page.frameNavigated" -> {
                JsonObject frame = p.getAsJsonObject("frame");
                if (!frame.has("parentId")) moved(session, frame.get("url").getAsString());
            }
            case "Page.navigatedWithinDocument" -> {
                Tab t = tab(session);
                if (t != null && t.target.equals(p.get("frameId").getAsString())) moved(session, p.get("url").getAsString());
            }
            case "Page.javascriptDialogOpening" -> {
                // nobody can see these; "leave this page?" is the only one answered with yes
                JsonObject answer = new JsonObject();
                answer.addProperty("accept", p.get("type").getAsString().equals("beforeunload"));
                send(session, "Page.handleJavaScriptDialog", answer);
            }
            case "Target.targetCreated" -> {
                JsonObject info = p.getAsJsonObject("targetInfo");
                String id = info.get("targetId").getAsString();
                // "Continue with Google" and the like open a window: show it until it closes
                if (info.get("type").getAsString().equals("page") && info.has("openerId") && tabs.stream().noneMatch(t -> t.target.equals(id))) attach(id);
            }
            case "Target.targetDestroyed" -> {
                String id = p.get("targetId").getAsString();
                boolean wasShown = shown() != null && shown().target.equals(id);
                if (tabs.removeIf(t -> t.target.equals(id)) && wasShown && shown() != null) show(shown());
            }
            default -> {}
        }
    }

    private Tab shown() { return tabs.isEmpty() ? null : tabs.get(tabs.size() - 1); }

    private Tab tab(String session) {
        for (Tab t : tabs) if (t.session.equals(session)) return t;
        return null;
    }

    private void moved(String session, String url) {
        Tab t = tab(session);
        if (t != null) t.url = url;
    }

    private CompletableFuture<?> attach(String target) {
        JsonObject o = object("targetId", target);
        o.addProperty("flatten", true);
        return send(null, "Target.attachToTarget", o).thenAccept(r -> {
            Tab t = new Tab(target, r.get("sessionId").getAsString());
            send(t.session, "Page.enable", null);
            theme(t);
            send(t.session, "Page.addScriptToEvaluateOnNewDocument", object("source", startScript));
            tabs.add(t);
            show(t);
        });
    }

    private void show(Tab t) {
        size(t);
        send(null, "Target.activateTarget", object("targetId", t.target));
        JsonObject cast = object("format", "jpeg");
        cast.addProperty("quality", QUALITY);
        send(t.session, "Page.startScreencast", cast);
    }

    private void theme(Tab t) {
        JsonObject scheme = object("name", "prefers-color-scheme");
        scheme.addProperty("value", dark ? "dark" : "light");
        JsonArray features = new JsonArray();
        features.add(scheme);
        JsonObject o = new JsonObject();
        o.add("features", features);
        send(t.session, "Emulation.setEmulatedMedia", o);
    }

    private void size(Tab t) {
        JsonObject o = new JsonObject();
        o.addProperty("width", width);
        o.addProperty("height", height);
        o.addProperty("deviceScaleFactor", 1);
        o.addProperty("mobile", false);
        send(t.session, "Emulation.setDeviceMetricsOverride", o);
    }

    // ---------- using it ----------

    public State state() { return state; }

    public boolean running() { return state == State.RUNNING && shown() != null; }

    /** the address of what's shown, "" before the first page */
    public String url() {
        Tab t = shown();
        return t == null ? "" : t.url;
    }

    /** a sign-in window is open in front of the page */
    public boolean popup() { return tabs.size() > 1; }

    public void closePopup() {
        Tab t = shown();
        if (popup()) send(null, "Target.closeTarget", object("targetId", t.target));
    }

    public void load(String url) {
        Tab t = shown();
        if (t != null) send(t.session, "Page.navigate", object("url", url));
    }

    public void resize(int w, int h) {
        if (w == width && h == height || w < 1 || h < 1) return;
        width = w;
        height = h;
        if (running()) size(shown());
    }

    /** which look sites that follow the device should use */
    public void dark(boolean on) {
        if (on == dark) return;
        dark = on;
        tabs.forEach(this::theme);
    }

    public int width() { return width; }

    public int height() { return height; }

    /** runs code in the page; gives back the text it returns, or null */
    public CompletableFuture<String> eval(String code) {
        Tab t = shown();
        if (t == null) return CompletableFuture.completedFuture(null);
        JsonObject o = object("expression", code);
        o.addProperty("returnByValue", true);
        return send(t.session, "Runtime.evaluate", o).handle((r, failed) -> failed != null ? null : text(r));
    }

    /** the text in a Runtime.evaluate answer, or null if the code returned anything else */
    static String text(JsonObject answer) {
        if (!(answer.get("result") instanceof JsonObject r) || !r.has("type") || !r.get("type").getAsString().equals("string")) return null;
        return r.get("value").getAsString();
    }

    public void js(String code) { eval(code); }

    private void mouse(String type, int x, int y, String button, JsonObject extra) {
        Tab t = shown();
        if (t == null) return;
        JsonObject o = extra == null ? new JsonObject() : extra;
        o.addProperty("type", type);
        o.addProperty("x", x);
        o.addProperty("y", y);
        o.addProperty("button", button);
        o.addProperty("buttons", pressed ? 1 : 0);
        send(t.session, "Input.dispatchMouseEvent", o);
    }

    public void mouseMove(int x, int y) { mouse("mouseMoved", x, y, pressed ? "left" : "none", null); }

    public void mousePress(int x, int y) {
        mouseMove(x, y);
        pressed = true;
        JsonObject o = new JsonObject();
        o.addProperty("clickCount", 1);
        mouse("mousePressed", x, y, "left", o);
    }

    public void mouseRelease(int x, int y) {
        pressed = false;
        JsonObject o = new JsonObject();
        o.addProperty("clickCount", 1);
        mouse("mouseReleased", x, y, "left", o);
    }

    /** one notch of the wheel is 1; up is positive */
    public void wheel(int x, int y, double amount) {
        JsonObject o = new JsonObject();
        o.addProperty("deltaX", 0);
        o.addProperty("deltaY", -amount * 100);
        mouse("mouseWheel", x, y, "none", o);
    }

    public void key(Key key, boolean shift) {
        Tab t = shown();
        if (t == null) return;
        for (String type : new String[]{key.text == null ? "rawKeyDown" : "keyDown", "keyUp"}) {
            JsonObject o = object("type", type);
            o.addProperty("key", key.name);
            o.addProperty("code", key.name);
            o.addProperty("windowsVirtualKeyCode", key.code);
            o.addProperty("modifiers", shift ? 8 : 0);
            if (key.text != null && type.equals("keyDown")) o.addProperty("text", key.text);
            send(t.session, "Input.dispatchKeyEvent", o);
        }
    }

    /** one typed character */
    public void type(char c) {
        Tab t = shown();
        if (t == null) return;
        for (String type : new String[]{"keyDown", "keyUp"}) {
            JsonObject o = object("type", type);
            o.addProperty("key", String.valueOf(c));
            if (type.equals("keyDown")) o.addProperty("text", String.valueOf(c));
            send(t.session, "Input.dispatchKeyEvent", o);
        }
    }

    public void paste(String text) {
        Tab t = shown();
        if (t != null && text != null && !text.isEmpty()) send(t.session, "Input.insertText", object("text", text));
    }

    public void selectAll() {
        Tab t = shown();
        if (t == null) return;
        JsonObject o = object("type", "rawKeyDown");
        o.addProperty("key", "a");
        o.addProperty("code", "KeyA");
        o.addProperty("windowsVirtualKeyCode", 65);
        o.addProperty("modifiers", 2);
        JsonArray commands = new JsonArray();
        commands.add("selectAll");
        o.add("commands", commands);
        send(t.session, "Input.dispatchKeyEvent", o);
    }

    /** signs out of everything in this profile: cookies, and what this site stored */
    public CompletableFuture<?> forget(String origin) {
        Tab t = shown();
        if (t == null) return CompletableFuture.completedFuture(null);
        JsonObject o = object("origin", origin);
        o.addProperty("storageTypes", "all");
        return CompletableFuture.allOf(send(t.session, "Network.clearBrowserCookies", null), send(t.session, "Storage.clearDataForOrigin", o))
            .handle((x, e) -> null);
    }
}
