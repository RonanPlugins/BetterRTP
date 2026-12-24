package me.SuperRonanCraft.BetterRTP.references.depends.regionPlugins;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.plugin.RegisteredServiceProvider;
import java.lang.reflect.Method;

public class RTP_MinePlots implements RegionPluginCheck {
    // Discover the optional API from Bukkit once per hook. Look up its current provider
    // on every check so a disabled or unregistered service cannot authorize a teleport.
    private volatile Api api;

    private static final class Api {
        final Class<?> service;
        final Method getPlot;

        Api(Class<?> service) throws NoSuchMethodException {
            this.service = service;
            this.getPlot = service.getMethod("getPlot", Location.class);
        }
    }

    private Api resolve() {
        for (Class<?> service : Bukkit.getServicesManager().getKnownServices()) {
            if (!service.getName().equals("pl.minecodes.plots.api.plot.PlotServiceApi"))
                continue;
            try {
                return new Api(service);
            } catch (NoSuchMethodException error) {
                throw new IllegalStateException("Unsupported MinePlots service API", error);
            }
        }
        throw new IllegalStateException("MinePlots service provider is unavailable");
    }

    @Override
    public boolean check(Location loc) {
        Api lookup = api;
        if (lookup == null)
            api = lookup = resolve();
        RegisteredServiceProvider<?> registration = Bukkit.getServicesManager().getRegistration(lookup.service);
        if (registration == null || !registration.getPlugin().isEnabled()) {
            api = null;
            throw new IllegalStateException("MinePlots service provider is unavailable");
        }
        try {
            return lookup.getPlot.invoke(registration.getProvider(), loc) == null;
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("MinePlots lookup failed", error);
        }
    }
}
