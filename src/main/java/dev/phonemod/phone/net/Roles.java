package dev.phonemod.phone.net;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.phonemod.phone.ui.G;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Roles the server owner gives people ("Content Creator", "Mod Creator"...), shown as little tags next
 * to their name in Contacts, Messages, Instacraft and Snapcraft. They come from the relay.
 */
public final class Roles {
    public record Role(String text, int color) {}

    private static final Map<String, List<Role>> ROLES = new ConcurrentHashMap<>();
    /** the server's Discord invite, set by the relay (may be empty) */
    public static volatile String discord = "";

    private Roles() {}

    static void clear() {
        ROLES.clear();
        discord = "";
    }

    static void handle(Frames.Frame f) {
        JsonObject o = f.json();
        if (o.has("discord")) {
            String link = o.get("discord").isJsonPrimitive() ? o.get("discord").getAsString() : "";
            discord = link.length() <= 256 ? link : "";
        }
        if (!o.has("roles") || !o.get("roles").isJsonObject()) return;
        if (!o.has("one")) ROLES.clear();
        int remaining = 4096;
        for (var entry : o.getAsJsonObject("roles").entrySet()) {
            if (--remaining < 0) break;
            String id = entry.getKey();
            if (id.length() != 36 || !entry.getValue().isJsonArray()) continue;
            List<Role> list = new ArrayList<>();
            int count = 0;
            for (JsonElement r : entry.getValue().getAsJsonArray()) {
                if (++count > 8) break;
                if (!r.isJsonObject()) continue;
                JsonObject j = r.getAsJsonObject();
                if (!j.has("n") || !j.get("n").isJsonPrimitive() || !j.getAsJsonPrimitive("n").isString()) continue;
                String name = j.get("n").getAsString();
                if (name.isBlank() || name.length() > 32 || name.chars().anyMatch(Character::isISOControl)) continue;
                int color = 0xff5865f2;
                if (j.has("c") && j.get("c").isJsonPrimitive()) {
                    try { color = 0xff000000 | j.get("c").getAsInt(); }
                    catch (NumberFormatException ignored) {}
                }
                list.add(new Role(name, color));
            }
            if (list.isEmpty()) ROLES.remove(id);
            else if (ROLES.size() < 4096 || ROLES.containsKey(id)) ROLES.put(id, List.copyOf(list));
        }
    }
    public static List<Role> of(String uuid) {
        if (uuid == null) return List.of();
        return ROLES.getOrDefault(uuid, List.of());
    }


    public static float draw(G g, String uuid, float x, float y, float size, int maxX) {
        List<Role> list = of(uuid);
        if (list.isEmpty()) return 0;
        float ts = Math.max(0.42f, size * 0.72f);
        int h = Math.max(7, Math.round(10 * ts + 2));
        int ty = Math.round(y + (size * 9 - h) / 2f);
        float cx = x + 3;
        for (int i = 0; i < list.size(); i++) {
            Role r = list.get(i);
            int w = Math.round(g.width(r.text(), ts, true)) + 6;
            if (cx + w > maxX) {
                int left = list.size() - i;
                if (i > 0 && cx + 12 <= maxX) g.text("+" + left, cx, y + (size - ts) * 4, 0xFF8E8E93, ts);
                break;
            }
            g.round(Math.round(cx), ty, w, h, Math.min(4, h / 2), r.color());
            g.bold(r.text(), cx + 3, ty + (h - ts * 9) / 2f + 0.5f, textOn(r.color()), ts);
            cx += w + 2;
        }
        return cx - x;
    }

    /** white on dark colours, black on light ones */
    private static int textOn(int c) {
        int lum = ((c >> 16 & 255) * 299 + (c >> 8 & 255) * 587 + (c & 255) * 114) / 1000;
        return lum > 170 ? 0xFF000000 : 0xFFFFFFFF;
    }
}
