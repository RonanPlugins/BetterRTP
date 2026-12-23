import io.github.larslewerenz.spigottesting.Bot;
import io.github.larslewerenz.spigottesting.Bots;
import io.github.larslewerenz.spigottesting.CommandResult;
import io.github.larslewerenz.spigottesting.EventRecorder;
import io.github.larslewerenz.spigottesting.OffMainThread;
import me.SuperRonanCraft.BetterRTP.BetterRTP;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_TeleportPostEvent;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_TeleportPreEvent;
import me.SuperRonanCraft.BetterRTP.references.depends.DepEssentials;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.util.Collections;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import static io.github.larslewerenz.spigottesting.ServerTest.*;
import static org.junit.jupiter.api.Assertions.*;

/** The same Java 8 test bytecode and Maven-built release JAR run on every server. */
class BetterRTPCompatibilityTest {
    private static BetterRTP plugin;
    private static World world;
    private static String baseline;

    @BeforeAll
    static void prepareWorld() throws Exception {
        plugin = (BetterRTP) Bukkit.getPluginManager().getPlugin("BetterRTP");
        assertNotNull(plugin, "Release JAR must be discovered");
        assertTrue(plugin.isEnabled(), "BetterRTP must enable on this server");
        baseline = YamlConfiguration.loadConfiguration(configFile()).saveToString();
        world = Bukkit.getWorld("world");
        assertNotNull(world);
        // A known safe surface makes the test independent of terrain/biome changes.
        // RTP still performs its real location search, chunk loading and teleport.
        for (int x = -32; x <= 32; x++) {
            for (int z = -32; z <= 32; z++) {
                world.getBlockAt(x, 200, z).setType(Material.STONE);
                world.getBlockAt(x, 201, z).setType(Material.AIR);
                world.getBlockAt(x, 202, z).setType(Material.AIR);
            }
        }
    }

    @BeforeEach
    void resetConfiguration() throws Exception {
        YamlConfiguration config = new YamlConfiguration();
        config.loadFromString(baseline);
        config.save(configFile());
        plugin.reload(Bukkit.getConsoleSender());
    }

    @Test
    void startupLoadsResourcesAndServices() {
        assertTrue(plugin.isEnabled());
        assertNotNull(plugin.getEditorBridge(), "Bundled BetterSync must initialize");
        assertNotNull(plugin.getFoliaHandler());
        for (String file : new String[]{"config.yml", "effects.yml", "economy.yml", "lang/en.yml"}) {
            assertTrue(new File(plugin.getDataFolder(), file).isFile(), file);
        }
    }

    @Test
    @OffMainThread
    void commandsAndAliasesReportActualPluginVersion() {
        for (String alias : new String[]{"betterrtp", "rtp", "brtp", "randomtp", "wild", "wildtp"}) {
            CommandResult result = dispatchCommand(alias + " version");
            assertTrue(result.success(), alias);
            await(() -> result.messages().stream().anyMatch(s -> s.contains(plugin.getDescription().getVersion())),
                    alias + " version reply");
        }
    }

    @Test
    void tabCompletionOffersAdministrativeCommands() {
        assertTrue(plugin.getCommand("betterrtp").tabComplete(Bukkit.getConsoleSender(), "rtp",
                new String[]{"rel"}).contains("reload"));
    }

    @Test
    @OffMainThread
    void reloadReadsChangedConfiguration() throws Exception {
        sync(() -> { changeConfig("Default.MaxRadius", 20); return null; });
        assertEquals(20, plugin.getRTP().getRTPdefaultWorld().getMaxRadius());
        CommandResult result = dispatchCommand("rtp reload");
        await(() -> result.messages().stream().anyMatch(s -> ChatColor.stripColor(s).contains("reloaded successfully")),
                "reload reply");
        assertTrue(plugin.isEnabled());
    }

    @Test
    @OffMainThread
    void playerCommandFindsSafeLocationAndAppliesCooldown() {
        Bot bot = join("RtpPlayer");
        try (EventRecorder<RTP_TeleportPostEvent> teleports = recordEvents(RTP_TeleportPostEvent.class)) {
            bot.chat("/rtp");
            RTP_TeleportPostEvent event = awaitTeleport(teleports, bot);
            assertSafeDestination(event, bot);
            // Bukkit may swallow listener exceptions; call the optional hook directly on
            // this Essentials-free server to catch class-linkage regressions.
            sync(() -> {
                assertNull(Bukkit.getPluginManager().getPlugin("Essentials"));
                assertDoesNotThrow(() -> DepEssentials.setBackLocation(bot.player(), event.getOldLocation()));
                return null;
            });
            await(() -> !plugin.getRTP().getOperations().contains(bot.player().getUniqueId()), "request cleanup");
            bot.chat("/rtp");
            bot.awaitMessage("can't rtp for another");
            assertEquals(1, teleports.events().size(), "Cooldown must prevent a second teleport");
        }
    }

    @Test
    @OffMainThread
    void consoleCanForceTeleportWithFlags() {
        Bot bot = join("RtpForced");
        try (EventRecorder<RTP_TeleportPostEvent> teleports = recordEvents(RTP_TeleportPostEvent.class)) {
            CommandResult result = sync(() -> dispatchCommand("rtp player " + bot.name()
                    + " world NODELAY NOCOOLDOWN IGNORECOOLDOWN IGNOREMONEY IGNOREHUNGER"));
            assertTrue(result.success());
            assertSafeDestination(awaitTeleport(teleports, bot), bot);
        }
    }

    @Test
    @OffMainThread
    void permissionDenialDoesNotStartTeleport() {
        Bot bot = join("RtpDenied");
        sync(() -> { bot.player().addAttachment(plugin, "betterrtp.use", false); return null; });
        assertFalse(sync(() -> bot.player().hasPermission("betterrtp.use")), "Permission must be denied before the command");
        try (EventRecorder<RTP_TeleportPostEvent> teleports = recordEvents(RTP_TeleportPostEvent.class)) {
            bot.chat("/rtp");
            bot.awaitMessage("don't have permission");
            assertTrue(teleports.events().isEmpty());
            assertFalse(plugin.getRTP().getOperations().contains(bot.player().getUniqueId()));
        }
    }

    @Test
    @OffMainThread
    void disabledWorldRejectsTeleport() {
        Bot bot = join("RtpDisabled");
        sync(() -> { changeConfig("WorldFilter.Worlds", Collections.singletonList("world")); return null; });
        bot.chat("/rtp");
        bot.awaitMessage("Disabled World");
        assertFalse(plugin.getRTP().getOperations().contains(bot.player().getUniqueId()));
    }

    // Temporary migration regression; remove when ConfigMigrations.migrateWorldFilter is retired.
    @Test
    void legacyWorldListMigratesOnReload() throws Exception {
        YamlConfiguration config = YamlConfiguration.loadConfiguration(configFile());
        config.set("WorldFilter", null);
        config.set("DisabledWorlds", Collections.singletonList("world"));
        config.save(configFile());
        plugin.reload(Bukkit.getConsoleSender());

        YamlConfiguration migrated = YamlConfiguration.loadConfiguration(configFile());
        assertFalse(migrated.isSet("DisabledWorlds"));
        assertFalse(migrated.getBoolean("WorldFilter.Whitelist"));
        assertEquals(Collections.singletonList("world"), migrated.getStringList("WorldFilter.Worlds"));
        assertTrue(plugin.getRTP().isWorldDisabled("world"));
        assertFalse(plugin.getRTP().isWorldDisabled("new_world"));

        // Once the new section exists, a stale legacy key must not overwrite it.
        migrated.set("WorldFilter.Whitelist", true);
        migrated.set("DisabledWorlds", Collections.singletonList("other"));
        migrated.save(configFile());
        plugin.reload(Bukkit.getConsoleSender());
        YamlConfiguration reloaded = YamlConfiguration.loadConfiguration(configFile());
        assertFalse(reloaded.isSet("DisabledWorlds"));
        assertTrue(reloaded.getBoolean("WorldFilter.Whitelist"));
        assertEquals(Collections.singletonList("world"), reloaded.getStringList("WorldFilter.Worlds"));
        assertFalse(plugin.getRTP().isWorldDisabled("world"));
    }

    @Test
    @OffMainThread
    void worldWhitelistRejectsUnlistedWorldsAndAllowsListedDestinationsAfterReload() {
        Bot bot = join("RtpWhitelist");
        sync(() -> {
            YamlConfiguration config = YamlConfiguration.loadConfiguration(configFile());
            config.set("WorldFilter.Worlds", Collections.emptyList());
            config.set("WorldFilter.Whitelist", true);
            config.save(configFile());
            plugin.reload(Bukkit.getConsoleSender());
            assertTrue(plugin.getRTP().isWorldDisabled("world"));
            assertTrue(plugin.getRTP().isWorldDisabled("not_loaded_yet"));
            assertTrue(plugin.getRTP().getDisabledWorlds().contains("world"));
            assertFalse(plugin.getCommand("betterrtp").tabComplete(Bukkit.getConsoleSender(), "rtp",
                    new String[]{"player", bot.name(), "world"}).contains("world"));
            return null;
        });
        try (EventRecorder<RTP_TeleportPostEvent> teleports = recordEvents(RTP_TeleportPostEvent.class)) {
            bot.chat("/rtp");
            bot.awaitMessage("Disabled World");
            assertTrue(teleports.events().isEmpty());
            assertFalse(plugin.getRTP().getOperations().contains(bot.player().getUniqueId()));
            sync(() -> {
                changeConfig("WorldFilter.Worlds", Collections.singletonList("world"));
                assertFalse(plugin.getRTP().isWorldDisabled("world"));
                assertTrue(plugin.getRTP().isWorldDisabled("not_loaded_yet"));
                assertFalse(plugin.getRTP().getDisabledWorlds().contains("world"));
                assertTrue(plugin.getCommand("betterrtp").tabComplete(Bukkit.getConsoleSender(), "rtp",
                        new String[]{"player", bot.name(), "world"}).contains("world"));
                return null;
            });
            await(() -> plugin.getCooldowns().isLoaded() && plugin.getCooldowns().loadedPlayer(bot.player()),
                    "player cooldown data after whitelist reload");
            bot.chat("/rtp");
            assertSafeDestination(awaitTeleport(teleports, bot), bot);
        }
    }

    @Test
    @OffMainThread
    void cancellablePreEventPreventsTeleportAndCleansRequest() {
        Bot bot = join("RtpCancelled");
        Listener listener = new Listener() {};
        sync(() -> {
            Bukkit.getPluginManager().registerEvent(RTP_TeleportPreEvent.class, listener,
                    EventPriority.NORMAL, (ignored, event) -> {
                        if (event instanceof RTP_TeleportPreEvent) ((RTP_TeleportPreEvent) event).setCancelled(true);
                    }, plugin);
            return null;
        });
        try (EventRecorder<RTP_TeleportPreEvent> pre = recordEvents(RTP_TeleportPreEvent.class);
             EventRecorder<RTP_TeleportPostEvent> post = recordEvents(RTP_TeleportPostEvent.class)) {
            bot.chat("/rtp");
            assertTrue(pre.awaitEvent().isCancelled());
            await(() -> !plugin.getRTP().getOperations().contains(bot.player().getUniqueId()), "cancelled request cleanup");
            awaitTicks(5);
            assertTrue(post.events().isEmpty());
        } finally {
            sync(() -> { HandlerList.unregisterAll(listener); return null; });
        }
    }

    @Test
    @OffMainThread
    void reloadCancelsPendingRequest() {
        Bot bot = join("RtpReload");
        sync(() -> { changeConfig("Settings.Delay.Time", 3); return null; });
        await(() -> plugin.getCooldowns().isLoaded() && plugin.getCooldowns().loadedPlayer(bot.player()), "reload data");
        try (EventRecorder<RTP_TeleportPostEvent> post = recordEvents(RTP_TeleportPostEvent.class)) {
            bot.chat("/rtp");
            bot.awaitMessage("Teleporting in");
            assertTrue(plugin.getRTP().getOperations().contains(bot.player().getUniqueId()));
            sync(() -> dispatchCommand("rtp reload"));
            assertFalse(plugin.getRTP().getOperations().contains(bot.player().getUniqueId()));
            awaitTicks(70);
            assertTrue(post.events().isEmpty(), "Old delayed task must not teleport after reload");
        }
    }

    @Test
    @OffMainThread
    void disconnectCancelsPendingRequest() {
        Bot bot = join("RtpQuit");
        UUID uuid = bot.player().getUniqueId();
        sync(() -> { changeConfig("Settings.Delay.Time", 3); return null; });
        await(() -> plugin.getCooldowns().isLoaded() && plugin.getCooldowns().loadedPlayer(bot.player()), "reload data");
        bot.chat("/rtp");
        bot.awaitMessage("Teleporting in");
        assertTrue(plugin.getRTP().getOperations().contains(uuid));
        bot.quit();
        await(() -> !plugin.getRTP().getOperations().contains(uuid), "disconnect cleanup");
    }

    private static Bot join(String name) {
        Bot bot = Bots.join(name);
        sync(() -> {
            bot.player().setOp(false);
            bot.player().setGameMode(GameMode.CREATIVE);
            bot.player().addAttachment(plugin, "betterrtp.use", true);
            bot.player().addAttachment(plugin, "betterrtp.world.world", true);
            return null;
        });
        // Wait for client acknowledgement before issuing commands on older protocols.
        bot.teleport(new Location(world, 0.5, 201, 0.5));
        await(() -> plugin.getCooldowns().isLoaded() && plugin.getCooldowns().loadedPlayer(bot.player()),
                "player cooldown data");
        return bot;
    }

    private static RTP_TeleportPostEvent awaitTeleport(EventRecorder<RTP_TeleportPostEvent> events, Bot bot) {
        await(() -> events.events().stream().anyMatch(e -> e.getPlayer().equals(bot.player())),
                "RTP completion for " + bot.name());
        return events.events().stream().filter(e -> e.getPlayer().equals(bot.player())).findFirst().get();
    }

    private static void assertSafeDestination(RTP_TeleportPostEvent event, Bot bot) {
        sync(() -> {
            Location location = bot.player().getLocation();
            assertEquals(world, location.getWorld());
            assertEquals(event.getLocation().getBlockX(), location.getBlockX());
            assertEquals(event.getLocation().getBlockZ(), location.getBlockZ());
            assertTrue(Math.abs(location.getX()) <= 25 && Math.abs(location.getZ()) <= 25, "Maximum radius");
            assertTrue(Math.max(Math.abs(location.getX()), Math.abs(location.getZ())) >= 7, "Minimum radius");
            assertTrue(location.clone().subtract(0, 1, 0).getBlock().getType().isSolid(), "Solid ground");
            assertFalse(location.getBlock().getType().isSolid(), "Clear feet");
            assertFalse(location.clone().add(0, 1, 0).getBlock().getType().isSolid(), "Clear head");
            return null;
        });
    }

    private static void await(BooleanSupplier condition, String description) {
        long deadline = System.nanoTime() + 30_000_000_000L;
        while (!sync(() -> condition.getAsBoolean())) {
            if (System.nanoTime() > deadline) fail("Timed out waiting for " + description);
            awaitTicks(1);
        }
    }

    private static File configFile() { return new File(plugin.getDataFolder(), "config.yml"); }

    private static void changeConfig(String path, Object value) throws Exception {
        YamlConfiguration config = YamlConfiguration.loadConfiguration(configFile());
        config.set(path, value);
        config.save(configFile());
        plugin.reload(Bukkit.getConsoleSender());
    }
}
