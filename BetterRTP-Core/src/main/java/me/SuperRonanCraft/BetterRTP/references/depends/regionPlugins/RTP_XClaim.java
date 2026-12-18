package me.SuperRonanCraft.BetterRTP.references.depends.regionPlugins;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;

public class RTP_XClaim implements RegionPluginCheck {

    private volatile Lookup lookup;
    private final AtomicBoolean warned = new AtomicBoolean();

    @Override
    public boolean check(Location loc) {
        if (!REGIONPLUGINS.XCLAIM.isEnabled())
            return true;
        if (loc.getWorld() == null)
            return false;

        try {
            Plugin plugin = Bukkit.getPluginManager().getPlugin("XClaim");
            if (plugin == null || !plugin.isEnabled())
                throw new IllegalStateException("XClaim is not enabled");

            ClassLoader loader = plugin.getClass().getClassLoader();
            Lookup current = lookup;
            if (current == null || current.loader != loader) {
                current = new Lookup(loader);
                lookup = current;
            }

            // XClaim's coordinate-only API does not load or generate a Bukkit chunk.
            Object chunk = current.chunkReference.invoke(null, loc);
            boolean unclaimed = current.getByChunk.invoke(null, chunk) == null;
            warned.set(false);
            return unclaimed;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            // Never accept a destination when the enabled protection check fails.
            if (warned.compareAndSet(false, true))
                Bukkit.getLogger().log(Level.WARNING,
                        "[BetterRTP] XClaim protection lookup failed; rejecting destinations. Check XClaim API compatibility.", e);
            return false;
        }
    }

    private static final class Lookup {
        private final ClassLoader loader;
        private final Method chunkReference;
        private final Method getByChunk;

        private Lookup(ClassLoader loader) throws ReflectiveOperationException {
            this.loader = loader;
            // Resolve only when the optional plugin is enabled, so XClaim need not be a build/runtime dependency.
            Class<?> reference = Class.forName("codes.wasabi.xclaim.util.ChunkReference", false, loader);
            Class<?> claim = Class.forName("codes.wasabi.xclaim.api.Claim", false, loader);
            chunkReference = reference.getMethod("of", Location.class);
            getByChunk = claim.getMethod("getByChunk", reference);
        }
    }
}
