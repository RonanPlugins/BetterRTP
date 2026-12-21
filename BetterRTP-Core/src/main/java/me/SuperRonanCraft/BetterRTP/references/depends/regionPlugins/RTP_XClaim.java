package me.SuperRonanCraft.BetterRTP.references.depends.regionPlugins;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;

public class RTP_XClaim implements RegionPluginCheck {

    private volatile Lookup lookup;

    @Override
    public boolean check(Location loc) throws ReflectiveOperationException {
        if (loc.getWorld() == null)
            return false;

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
        return current.getByChunk.invoke(null, chunk) == null;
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
