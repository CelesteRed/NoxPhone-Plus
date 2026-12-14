package dev.phonemod.phone.map;

import net.fabricmc.loader.api.FabricLoader;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/** Read-only adapter for the current Xaero minimap world. */
public final class XaeroPins {
    private static boolean tried;
    private static Method getCurrentSession, getSession, getWorldManager, getCurrentWorld, getSets, getWaypoints,
        wpX, wpY, wpZ, wpName, wpTemporary;
    private static Object minimapModule;
    private XaeroPins() {}

    public static boolean xaeroInstalled() {
        FabricLoader fl = FabricLoader.getInstance();
        return fl.isModLoaded("xaerominimap") || fl.isModLoaded("xaerominimapfair");
    }

    private static boolean hook() {
        if (tried) return getCurrentSession != null;
        tried = true;
        try {
            Class<?> hud = Class.forName("xaero.hud.HudSession");
            Class<?> modules = Class.forName("xaero.hud.minimap.BuiltInHudModules");
            Class<?> hudModule = Class.forName("xaero.hud.module.HudModule");
            Class<?> ms = Class.forName("xaero.hud.minimap.module.MinimapSession");
            Class<?> wm = Class.forName("xaero.hud.minimap.world.MinimapWorldManager");
            Class<?> world = Class.forName("xaero.hud.minimap.world.MinimapWorld");
            Class<?> set = Class.forName("xaero.hud.minimap.waypoint.set.WaypointSet");
            Class<?> wp = Class.forName("xaero.common.minimap.waypoints.Waypoint");
            getCurrentSession = hud.getMethod("getCurrentSession");
            getSession = hud.getMethod("getSession", hudModule);
            minimapModule = modules.getField("MINIMAP").get(null);
            getWorldManager = ms.getMethod("getWorldManager");
            getCurrentWorld = wm.getMethod("getCurrentWorld");
            getSets = world.getMethod("getIterableWaypointSets");
            getWaypoints = set.getMethod("getWaypoints");
            wpX = wp.getMethod("getX");
            wpY = wp.getMethod("getY");
            wpZ = wp.getMethod("getZ");
            wpName = wp.getMethod("getName");
            wpTemporary = wp.getMethod("isTemporary");
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError t) {
            getCurrentSession = null;
            return false;
        }
    }

    private static Object session() {
        try {
            Object hs = getCurrentSession.invoke(null);
            return hs == null ? null : getSession.invoke(hs, minimapModule);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError t) { return null; }
    }

    private static Object world() {
        try {
            Object ms = session();
            if (ms == null) return null;
            return getCurrentWorld.invoke(getWorldManager.invoke(ms));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError t) { return null; }
    }

    public static List<TerrainMap.Marker> pins() throws ReflectiveOperationException {
        Object world = xaeroInstalled() && hook() ? world() : null;
        if (world == null) throw new IllegalStateException("Xaero unavailable");
        List<TerrainMap.Marker> out = new ArrayList<>();
        for (Object set : (Iterable<?>) getSets.invoke(world)) {
            for (Object p : (Iterable<?>) getWaypoints.invoke(set)) {
                if ((Boolean) wpTemporary.invoke(p)) continue;
                String name = (String) wpName.invoke(p);
                if (name == null || name.isBlank() || name.length() > 64) continue;
                out.add(new TerrainMap.Marker(name, (Integer) wpX.invoke(p), (Integer) wpY.invoke(p), (Integer) wpZ.invoke(p)));
                if (out.size() == 256) return out;
            }
        }
        return out;
    }
}
