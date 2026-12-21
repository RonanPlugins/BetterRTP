package me.SuperRonanCraft.BetterRTP.references.depends.regionPlugins;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.plugin.RegisteredServiceProvider;
import pl.minecodes.plots.api.plot.PlotServiceApi;

public class RTP_MinePlots implements RegionPluginCheck {
    // NOT TESTED (3.6.6)
    // MinePlots- (v4.0.1)
    // https://builtbybit.com/resources/mineplots.21646/

    public boolean check(Location loc) {
        RegisteredServiceProvider<PlotServiceApi> serviceProvider = Bukkit.getServicesManager().getRegistration(PlotServiceApi.class);
        if (serviceProvider == null || !serviceProvider.getPlugin().isEnabled())
            throw new IllegalStateException("MinePlots service provider is unavailable");
        return serviceProvider.getProvider().getPlot(loc) == null;
    }
}
