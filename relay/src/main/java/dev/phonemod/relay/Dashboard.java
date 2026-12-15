package dev.phonemod.relay;

import java.nio.file.Path;
import java.util.Properties;

/** The moderation website (relay/MODERATION.md). Placeholder until the real one lands; it never starts. */
public final class Dashboard {
    /** starts the dashboard when relay.properties sets dashboard-port, or returns null when it's off */
    public static Dashboard start(Properties config, Path base, ModerationApi api) {
        return null;
    }

    public void stop() {}
}
