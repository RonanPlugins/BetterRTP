package me.SuperRonanCraft.BetterRTP.references.depends.regionPlugins;

import lombok.Getter;
import me.SuperRonanCraft.BetterRTP.references.settings.SoftDepends;

import java.util.function.Supplier;

public enum REGIONPLUGINS {
    DOMINION("Dominion", () -> new RTP_Dominion()),
    FACTIONSUUID("FactionsUUID", "Factions", () -> new RTP_FactionsUUID()),
    GRIEFDEFENDER("GriefDefender", () -> new RTP_GriefDefender()),
    GRIEFPREVENTION("GriefPrevention", () -> new RTP_GriefPrevention()),
    HCLAIMS("hClaims", "hClaims", () -> new RTP_hClaims(), "hClaim"),
    HUSKCLAIMS("HuskClaims", () -> new RTP_HuskClaims()),
    HUSKTOWNS("HuskTowns", () -> new RTP_HuskTowns()),
    KINGDOMSX("KingdomsX", "Kingdoms", () -> new RTP_KingdomsX()),
    LANDS("Lands", () -> new RTP_Lands()),
    PUEBLOS("Pueblos", () -> new RTP_Pueblos()),
    REDPROTECT("RedProtect", () -> new RTP_RedProtect()),
    RESIDENCE("Residence", () -> new RTP_Residence()),
    SABERFACTIONS("SaberFactions", "Factions", () -> new RTP_SaberFactions()),
    TOWNY("Towny", () -> new RTP_Towny()),
    ULTIMATECLAIMS("UltimateClaims", () -> new RTP_UltimateClaims()),
    WORLDGUARD("WorldGuard", () -> new RTP_WorldGuard()),
    MINEPLOTS("MinePlots", () -> new RTP_MinePlots()),
    FACTIONSBRIDGE("FactionsBridge", () -> new RTP_FactionsBridge()),
    CRASH_CLAIM("CrashClaim", () -> new RTP_CrashClaim()),
    XCLAIM("XClaim", () -> new RTP_XClaim());

    @Getter private final SoftDepends.RegionPlugin plugin = new SoftDepends.RegionPlugin();
    @Getter private final String setting_name, pluginyml_name;
    private final Supplier<RegionPluginCheck> factory;
    private volatile RegionPluginCheck validator;
    @Getter private final String[] pluginyml_aliases;

    REGIONPLUGINS(String all_name, Supplier<RegionPluginCheck> factory) {
        this(all_name, all_name, factory);
    }

    REGIONPLUGINS(String setting_name, String pluginyml_name, Supplier<RegionPluginCheck> factory, String... pluginyml_aliases) {
        this.setting_name = setting_name;
        this.pluginyml_name = pluginyml_name;
        this.factory = factory;
        this.pluginyml_aliases = pluginyml_aliases;
    }

    public RegionPluginCheck getValidator() {
        RegionPluginCheck current = validator;
        if (current == null) {
            synchronized (this) {
                current = validator;
                if (current == null)
                    validator = current = factory.get();
            }
        }
        return current;
    }

    public boolean isEnabled() {
        return plugin.isEnabled();
    }
}
