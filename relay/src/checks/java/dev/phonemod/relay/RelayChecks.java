package dev.phonemod.relay;

import java.lang.reflect.InvocationTargetException;

/** Runs every relay check suite with assertions on: gradlew :relay:relayChecks */
public final class RelayChecks {
    /** each has a public static void run() that throws on failure; a suite not written yet is skipped */
    static final String[] SUITES = {"dev.phonemod.relay.ModerationChecks", "dev.phonemod.relay.DashboardChecks"};

    public static void main(String[] args) throws Throwable {
        boolean assertions = false;
        assert assertions = true;
        if (!assertions) throw new AssertionError("Run the relay checks with -ea");
        int ran = 0;
        for (String name : SUITES) {
            Class<?> suite;
            try { suite = Class.forName(name); } catch (ClassNotFoundException notYet) { continue; }
            try { suite.getMethod("run").invoke(null); } catch (InvocationTargetException failed) { throw failed.getCause(); }
            ran++;
        }
        System.out.println("PASS relay checks (" + ran + " suites)");
    }
}
