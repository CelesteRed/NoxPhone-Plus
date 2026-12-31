package dev.phonemod.phone.apps;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.InputConstants;
import dev.phonemod.phone.Phone;
import dev.phonemod.phone.call.CallManager;
import dev.phonemod.phone.data.Settings;
import dev.phonemod.phone.media.DynImage;
import dev.phonemod.phone.media.Images;
import dev.phonemod.phone.ui.G;
import dev.phonemod.phone.web.HiddenBrowser;
import dev.phonemod.phone.web.HiddenBrowser.Key;
import dev.phonemod.phone.web.Web;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundSource;

/**
 * TikTok, laid out like the phone app: full-screen videos you swipe through, with likes, comments,
 * profiles and search. tiktok.com runs in the player's own Chrome or Edge, hidden (see
 * {@link HiddenBrowser}), and does the actual work, so signing in happens on TikTok's own page; the
 * mod never stores or looks at a password. The look and the swiping are in
 * assets/phone/web/tiktok.js, which runs in that page. This class shows the page, passes touches
 * and keys to it, and asks it a few times a second what it's showing.
 *
 * Leaving the app pauses it and keeps the page for a few minutes, so it reopens where you were.
 */
public final class TikTokApp extends BaseApp {
    static final String ORIGIN = "https://www.tiktok.com", HOME = ORIGIN + "/foryou";
    private static final String SCRIPT = "/assets/phone/web/tiktok.js";
    private static final long KEEP_MS = 5 * 60_000L, SLOW_MS = 30_000L;
    /** browser pixels per phone unit; tiktok.js is drawn for this */
    private static final int SCALE = 3;
    private static final int BAR = STATUS + 26;
    private static final int PINK = 0xFFFE2C55, WHITE = 0xFFFFFFFF, GREY = 0xFFAEAEB2;

    /** what tiktok.js says about the page */
    record Page(String view, boolean ready, boolean prompt, boolean typing, boolean back, boolean light, boolean plays, String copy, String act) {
        static final Page NONE = new Page("", false, false, false, false, false, true, null, null);

        static Page parse(String json) {
            if (json == null || json.length() > 4096) return null;
            try {
                JsonObject o = JsonParser.parseString(json).getAsJsonObject();
                return new Page(text(o, "view"), flag(o, "ready"), flag(o, "prompt"), flag(o, "typing"), flag(o, "back"), flag(o, "light"),
                    flag(o, "plays"), text(o, "copy"), text(o, "act"));
            } catch (RuntimeException notOurs) {
                return null;
            }
        }

        private static boolean flag(JsonObject o, String key) {
            JsonElement e = o.get(key);
            return e != null && e.isJsonPrimitive() && e.getAsBoolean();
        }

        private static String text(JsonObject o, String key) {
            JsonElement e = o.get(key);
            return e != null && e.isJsonPrimitive() ? e.getAsString() : null;
        }

        boolean feed() { return "feed".equals(view); }
    }

    /** the newest picture of the page; the browser's thread fills one buffer while the other is shown */
    private static final class Screen {
        private final DynImage image = new DynImage("tiktok", true);
        private int[] back = new int[0], front = new int[0];
        private int w, h;
        private boolean queued, closed, shown;

        /** on the browser's thread; the next picture comes after this */
        void take(byte[] jpeg) {
            BufferedImage img;
            try {
                img = Images.decode(jpeg);
            } catch (IOException damaged) {
                return;
            }
            int iw = img.getWidth(), ih = img.getHeight(), n = iw * ih;
            if (back.length != n) back = new int[n];
            if (img.getType() == BufferedImage.TYPE_3BYTE_BGR && img.getRaster().getDataBuffer() instanceof DataBufferByte data && data.getData().length == n * 3) {
                byte[] b = data.getData();
                for (int i = 0, j = 0; i < n; i++, j += 3) back[i] = 0xFF000000 | (b[j + 2] & 255) << 16 | (b[j + 1] & 255) << 8 | b[j] & 255;
            } else img.getRGB(0, 0, iw, ih, back, 0, iw);
            synchronized (this) {
                int[] t = front;
                front = back;
                back = t;
                w = iw;
                h = ih;
                if (queued || closed) return;
                queued = true;
            }
            Minecraft.getInstance().execute(this::upload);
        }

        private synchronized void upload() {
            queued = false;
            if (closed) return;
            image.set(front, w, h);
            shown = true;
        }

        synchronized void close() {
            closed = true;
            shown = false;
            image.release();
        }
    }

    private static String script;

    private HiddenBrowser browser;
    private Screen screen;
    private Page page = Page.NONE;
    private CompletableFuture<String> answer;
    private CompletableFuture<?> signingOut;
    private long askedAt, startedAt, parkedAt, tappedAt;
    private int ticks;
    private boolean touching;
    private int touchX, touchY, hoverX = -1, hoverY = -1;

    public TikTokApp() {
        super("tiktok", "TikTok");
    }

    @Override public String description() { return "Your TikTok feed. Sign in with your own account"; }

    @Override public String developer() { return "NoxPhone+ (unofficial)"; }

    @Override public String category() { return "Social"; }

    @Override public int splashColor() { return 0xFF000000; }

    @Override public boolean lightStatusBar() { return !live() || !page.light() || page.prompt() || elsewhere(); }

    @Override public boolean takesAudioFocus() { return live() && parkedAt == 0; }

    /** a text box on the page has the keys (right after a tap the page may not have said so yet) */
    @Override
    public boolean typing() {
        return live() && (page.typing() || elsewhere()
            || System.currentTimeMillis() - tappedAt < 400 && (!page.feed() || page.back() || page.prompt()));
    }

    private boolean live() { return browser != null && browser.running(); }

    static boolean tikTok(String url) {
        try {
            URI u = URI.create(url);
            String host = u.getHost() == null ? "" : u.getHost().toLowerCase(Locale.ROOT);
            return "https".equals(u.getScheme()) && (host.equals("tiktok.com") || host.endsWith(".tiktok.com"));
        } catch (IllegalArgumentException | NullPointerException invalid) {
            return false;
        }
    }

    /** signing in with Google, Apple or Facebook goes through their pages: those show their address */
    private boolean elsewhere() {
        if (!live()) return false;
        String url = browser.url();
        return browser.popup() || !url.isEmpty() && !url.startsWith("about:") && !url.startsWith("chrome-error:") && !tikTok(url);
    }

    private int top() { return elsewhere() ? BAR : 0; }

    // ---------- drawing ----------

    @Override
    protected void draw(G g, int mx, int my, float pt) {
        g.fill(0, 0, G.W, G.H, 0xFF000000);
        if (Settings.get().offlineMode) {
            note(g, "Local only", "TikTok needs the internet", null);
            return;
        }
        if (!Settings.get().tiktokBrowser) {
            welcome(g);
            return;
        }
        if (CallManager.get().busy()) {
            note(g, "Paused", "TikTok continues after your call", null);
            return;
        }
        HiddenBrowser.State state = browser == null ? HiddenBrowser.State.STARTING : browser.state();
        if (state == HiddenBrowser.State.IN_USE) {
            note(g, "Already open", "TikTok is running in another Minecraft", "Try again");
            return;
        }
        if (state == HiddenBrowser.State.FAILED) {
            note(g, "TikTok stopped", "The browser behind it closed", "Try again");
            return;
        }
        if (live() && !page.plays()) {
            note(g, "Can't play videos", "This browser has no H.264. Install Chrome or Edge", null);
            return;
        }
        boolean away = elsewhere();
        if (live()) {
            int t = top();
            browser.dark(Settings.get().darkMode);
            browser.resize(G.W * SCALE, (G.H - t) * SCALE);
            if (screen.shown && (page.ready() || away)) g.image(screen.image.id, 0, t, G.W, G.H - t, screen.image.width(), screen.image.height());
            if (!touching && my >= t && (mx != hoverX || my != hoverY)) {
                hoverX = mx;
                hoverY = my;
                browser.mouseMove(mx * SCALE, (my - t) * SCALE);
            }
        }
        if (away) {
            g.fill(0, 0, G.W, BAR, 0xFF161823);
            g.text("x", 10, STATUS + 6, WHITE, 1.0f);
            hit(0, STATUS, 28, BAR - STATUS, this::leaveSite);
            g.center(g.ellipsize(Web.host(browser.url()), G.W - 60, 0.7f), G.W / 2f, STATUS + 9, WHITE, 0.7f);
        } else if (!page.ready()) splash(g);
    }

    private void splash(G g) {
        int cx = G.W / 2, cy = G.H / 2;
        if (startedAt > 0 && System.currentTimeMillis() - startedAt > SLOW_MS) {
            note(g, "TikTok didn't load", "Check your connection", "Try again");
            return;
        }
        g.image(icon(), cx - 24, cy - 52, 48, 48, 128, 128);
        int dx = Math.round((float) Math.sin(System.currentTimeMillis() / 143.0) * 5);
        g.circle(cx - dx, cy + 20, 4, 0xFF25F4EE);
        g.circle(cx + dx, cy + 20, 4, PINK);
    }

    private void note(G g, String title, String text, String retry) {
        int cx = G.W / 2, y = G.H / 2;
        g.image(icon(), cx - 20, y - 58, 40, 40, 128, 128);
        g.center(title, cx, y - 6, WHITE, 0.95f);
        int line = y + 10;
        for (String l : g.wrap(text, G.W - 40, 0.6f)) {
            g.center(l, cx, line, GREY, 0.6f);
            line += 10;
        }
        if (retry != null) button(g, retry, cx - 40, line + 8, 80, 22, PINK, WHITE, this::shut);
    }

    /** asked once: a mod shouldn't start somebody's browser without telling them */
    private void welcome(G g) {
        HiddenBrowser.App app = HiddenBrowser.find();
        int cx = G.W / 2, y = G.H / 2 - 118;
        g.image(icon(), cx - 24, y, 48, 48, 128, 128);
        g.center("TikTok", cx, y + 58, WHITE, 1.5f);
        y += 84;
        String text = app == null
            ? "TikTok needs Google Chrome or Microsoft Edge on this computer. Install one of them, then open this app again."
            : "TikTok runs in " + app.name() + " on this computer, hidden in the background while you use this app."
                + " It gets a separate profile: your own tabs, history and passwords aren't used."
                + " You sign in on TikTok's own page.";
        for (String l : g.wrap(text, G.W - 36, 0.65f)) {
            g.center(l, cx, y, GREY, 0.65f);
            y += 11;
        }
        if (app != null) {
            button(g, "Continue", 24, y + 16, G.W - 48, 26, PINK, WHITE, () -> {
                Settings.get().tiktokBrowser = true;
                Settings.get().save();
            });
        }
    }

    // ---------- life ----------

    private static String script() {
        if (script == null) {
            try (InputStream in = TikTokApp.class.getResourceAsStream(SCRIPT)) {
                if (in == null) throw new IOException("missing " + SCRIPT);
                script = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }
        return script;
    }

    private void start() {
        HiddenBrowser.App app = HiddenBrowser.find();
        if (app == null) { // uninstalled since: back to the first screen, which says what's needed
            Settings.get().tiktokBrowser = false;
            return;
        }
        Screen s = screen = new Screen();
        browser = new HiddenBrowser(app, HiddenBrowser.profileDir("tiktok"), G.W * SCALE, G.H * SCALE, Settings.get().darkMode, script(), HOME, s::take);
        startedAt = System.currentTimeMillis();
    }

    /** closes the browser; it starts again when the app is on screen */
    private void shut() {
        if (browser != null) browser.close();
        if (screen != null) screen.close();
        browser = null;
        screen = null;
        page = Page.NONE;
        answer = null;
        signingOut = null;
        touching = false;
        parkedAt = tappedAt = startedAt = 0;
    }

    /** closes a sign-in window, or leaves another site */
    private void leaveSite() {
        if (browser.popup()) browser.closePopup();
        else home();
    }

    private void home() {
        page = Page.NONE;
        answer = null;
        startedAt = System.currentTimeMillis();
        browser.load(HOME);
    }

    @Override public void onOpen() { hoverX = hoverY = -1; }

    /** put away or switched to another app: quiet, but still there */
    @Override
    public void onClose() {
        if (touching) mouseReleased(touchX, touchY, 0);
        if (browser == null) return;
        if (live() && page.ready()) park();
        else shut();
    }

    private void park() {
        if (parkedAt == 0) parkedAt = System.currentTimeMillis();
        browser.js("window.__np&&__np.park(true)");
    }

    /** runs every tick, also while the phone is away */
    public static void globalTick() {
        if (!(Phone.get().app("tiktok") instanceof TikTokApp app) || app.browser == null) return;
        if (Settings.get().offlineMode || !Phone.get().inWorld()) app.shut();
        else if (app.parkedAt == 0) return;
        else if (!app.live() || System.currentTimeMillis() - app.parkedAt > KEEP_MS) app.shut();
        else if (++app.ticks % 20 == 0) app.park();
    }

    /** the game is closing */
    public static void quit() {
        if (Phone.get().app("tiktok") instanceof TikTokApp app) app.shut();
    }

    @Override
    public void tick() {
        if (Settings.get().offlineMode || !Settings.get().tiktokBrowser) return;
        if (CallManager.get().busy()) {
            if (live()) park();
            return;
        }
        if (browser == null) start();
        if (!live()) return;
        parkedAt = 0;
        if (signingOut != null) {
            if (!signingOut.isDone()) return;
            signingOut = null;
            home();
        }
        long now = System.currentTimeMillis();
        if (answer != null && answer.isDone()) {
            Page p = Page.parse(answer.getNow(null));
            answer = null;
            if (p != null) told(p);
        } else if (answer != null && now - askedAt > 2000) answer = null;
        if (answer == null && ++ticks % 3 == 0 && !elsewhere()) {
            float volume = Math.clamp(Settings.get().volume, 0f, 1f) * Minecraft.getInstance().options.getSoundSourceVolume(SoundSource.MASTER);
            answer = browser.eval("window.__np&&(__np.park(false),__np.volume(" + volume + "),__np.state())");
            askedAt = now;
        }
    }

    private void told(Page p) {
        page = p;
        if (p.copy() != null && p.copy().startsWith(ORIGIN + "/@") && p.copy().length() < 300) {
            Minecraft.getInstance().keyboardHandler.setClipboard(p.copy());
        }
        if ("logout".equals(p.act())) {
            page = Page.NONE;
            startedAt = System.currentTimeMillis();
            signingOut = browser.forget(ORIGIN);
        }
    }

    @Override
    public boolean back() {
        if (!live()) return false;
        if (elsewhere()) { leaveSite(); return true; }
        if (!page.back()) return false;
        browser.js("window.__np&&__np.back()");
        return true;
    }

    // ---------- touch and keys ----------

    private boolean onPage(double y) {
        return live() && parkedAt == 0 && (page.ready() || elsewhere()) && page.plays() && y >= top();
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (!onPage(y)) return super.mouseClicked(x, y, button);
        if (button != 0) return true;
        touching = true;
        tappedAt = System.currentTimeMillis();
        at(x, y);
        browser.mousePress(touchX * SCALE, (touchY - top()) * SCALE);
        return true;
    }

    /** keeps the last spot when the pointer leaves the phone */
    private void at(double x, double y) {
        if (x < -500 || y < -500) return;
        touchX = (int) Math.clamp(x, 0, G.W - 1);
        touchY = (int) Math.clamp(y, 0, G.H - 1);
    }

    @Override
    public boolean mouseDragged(double x, double y, double dx, double dy) {
        if (!touching) return super.mouseDragged(x, y, dx, dy);
        at(x, y);
        if (live()) browser.mouseMove(touchX * SCALE, (touchY - top()) * SCALE);
        return true;
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (!touching) return super.mouseReleased(x, y, button);
        if (button != 0) return true;
        touching = false;
        at(x, y);
        if (live()) browser.mouseRelease(touchX * SCALE, (touchY - top()) * SCALE);
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double amount) {
        if (onPage(y)) browser.wheel((int) x * SCALE, ((int) y - top()) * SCALE, amount);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int mods) {
        if (!live() || key == InputConstants.KEY_ESCAPE) return false;
        if (typing()) {
            type(key, mods);
            return true;
        }
        String action = switch (key) {
            case InputConstants.KEY_DOWN -> "step(1)";
            case InputConstants.KEY_UP -> "step(-1)";
            case InputConstants.KEY_RIGHT -> "side(1)";
            case InputConstants.KEY_LEFT -> "side(-1)";
            case InputConstants.KEY_SPACE -> "toggle()";
            case InputConstants.KEY_L -> "like()";
            default -> null;
        };
        if (action == null) return false;
        browser.js("window.__np&&__np." + action);
        return true;
    }

    /** letters arrive in charTyped; these are the rest */
    private void type(int key, int mods) {
        if ((mods & (InputConstants.MOD_CONTROL | InputConstants.MOD_SUPER)) != 0) {
            if (key == InputConstants.KEY_V) browser.paste(Minecraft.getInstance().keyboardHandler.getClipboard());
            else if (key == InputConstants.KEY_A) browser.selectAll();
            return;
        }
        Key k = switch (key) {
            case InputConstants.KEY_BACKSPACE -> Key.BACKSPACE;
            case InputConstants.KEY_DELETE -> Key.DELETE;
            case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> Key.ENTER;
            case InputConstants.KEY_TAB -> Key.TAB;
            case InputConstants.KEY_LEFT -> Key.LEFT;
            case InputConstants.KEY_RIGHT -> Key.RIGHT;
            case InputConstants.KEY_UP -> Key.UP;
            case InputConstants.KEY_DOWN -> Key.DOWN;
            case InputConstants.KEY_HOME -> Key.HOME;
            case InputConstants.KEY_END -> Key.END;
            default -> null;
        };
        if (k != null) browser.key(k, (mods & InputConstants.MOD_SHIFT) != 0);
    }

    @Override
    public boolean charTyped(char c) {
        if (!typing()) return false;
        browser.type(c);
        return true;
    }

    /** the arrow keys swipe while you walk around with the phone in your hand */
    @Override public boolean wantsHeldKeys() { return live() && page.feed() && !page.prompt(); }

    @Override public void heldKey(int key) { keyPressed(key, 0); }
}
