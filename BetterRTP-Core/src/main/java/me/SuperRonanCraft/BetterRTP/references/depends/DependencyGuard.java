package me.SuperRonanCraft.BetterRTP.references.depends;

import me.SuperRonanCraft.BetterRTP.BetterRTP;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/** A boundary for optional plugin APIs. The caller selects the appropriate safe fallback. */
public final class DependencyGuard {
    private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();

    private DependencyGuard() {}

    @FunctionalInterface
    public interface Lookup<T> {
        T get() throws ReflectiveOperationException;
    }

    public static <T> T call(String hook, String failureMessage, T fallback, Lookup<T> lookup) {
        try {
            return lookup.get();
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            warnOnce(hook, failureMessage, error);
            return fallback;
        }
    }

    public static void warnOnce(String hook, String message, Throwable error) {
        if (WARNED.add(hook))
            BetterRTP.getInstance().getLogger().log(Level.WARNING, hook + ": " + message, error);
    }

    public static void reset() {
        WARNED.clear();
    }
}
