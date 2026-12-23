package me.SuperRonanCraft.BetterRTP;

import com.ronanplugins.bettersync.editor.EditorClient;
import com.ronanplugins.bettersync.editor.EditorSchema;

import lombok.Getter;
import me.SuperRonanCraft.BetterRTP.player.PlayerInfo;
import me.SuperRonanCraft.BetterRTP.player.commands.Commands;
import me.SuperRonanCraft.BetterRTP.player.events.EventListener;
import me.SuperRonanCraft.BetterRTP.player.rtp.RTP;
import me.SuperRonanCraft.BetterRTP.references.Permissions;
import me.SuperRonanCraft.BetterRTP.references.RTPLogger;
import me.SuperRonanCraft.BetterRTP.references.WarningHandler;
import me.SuperRonanCraft.BetterRTP.references.database.DatabaseHandler;
import me.SuperRonanCraft.BetterRTP.references.depends.DepEconomy;
import me.SuperRonanCraft.BetterRTP.references.depends.DependencyGuard;
import me.SuperRonanCraft.BetterRTP.references.depends.DepPlaceholderAPI;
import me.SuperRonanCraft.BetterRTP.references.file.Files;
import me.SuperRonanCraft.BetterRTP.references.invs.RTPInventories;
import me.SuperRonanCraft.BetterRTP.references.messages.Message_RTP;
import me.SuperRonanCraft.BetterRTP.references.messages.MessagesCore;
import me.SuperRonanCraft.BetterRTP.references.player.playerdata.PlayerDataManager;
import me.SuperRonanCraft.BetterRTP.references.rtpinfo.CooldownHandler;
import me.SuperRonanCraft.BetterRTP.references.rtpinfo.QueueHandler;
import me.SuperRonanCraft.BetterRTP.references.settings.Settings;
import me.SuperRonanCraft.BetterRTP.references.web.Metrics;
import me.SuperRonanCraft.BetterRTP.references.web.Updater;
import me.SuperRonanCraft.BetterRTP.versions.FoliaHandler;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.List;

public class BetterRTP extends JavaPlugin {
    @Getter private final Permissions perms = new Permissions();
    @Getter private final DepEconomy eco = new DepEconomy();
    @Getter private final Commands cmd = new Commands(this);
    @Getter private final RTP RTP = new RTP();
    private final EventListener listener = new EventListener();
    @Getter private static BetterRTP instance;
    @Getter private final Files files = new Files();
    @Getter private final RTPInventories invs = new RTPInventories();
    @Getter private final PlayerInfo pInfo = new PlayerInfo();
    @Getter private final PlayerDataManager playerDataManager = new PlayerDataManager();
    @Getter private final Settings settings = new Settings();
    @Getter private final CooldownHandler cooldowns = new CooldownHandler();
    @Getter private final QueueHandler queue = new QueueHandler();
    @Getter private final DatabaseHandler databaseHandler = new DatabaseHandler();
    @Getter private final WarningHandler warningHandler = new WarningHandler();
    @Getter private final RTPLogger rtpLogger = new RTPLogger();
    @Getter private final FoliaHandler foliaHandler = new FoliaHandler();
    @Getter private EditorClient editorBridge;

    @Override
    public void onEnable() {
        instance = this;
        loadAll();
        editorBridge = new EditorClient(
                this, EditorSchema.load(this, "META-INF/editor-schema.json"),
                EditorClient.website(this, "META-INF/betterrtp-editor.properties"),
                me.SuperRonanCraft.BetterRTP.versions.AsyncHandler::sync, this::reload,
                me.SuperRonanCraft.BetterRTP.references.PermissionNode.EDITOR::check,
                () -> me.SuperRonanCraft.BetterRTP.references.file.FileOther.FILETYPE.CONFIG.getConfig().saveToString());
        new Updater(this);
        new Metrics(this);
        listener.registerEvents(this);
        queue.registerEvents(this);
        if (isPlaceholderAPI())
            DependencyGuard.call("PlaceholderAPI registration",
                    "Could not register the BetterRTP expansion. Check API compatibility.", false, () -> {
                        if (!new DepPlaceholderAPI().register())
                            throw new IllegalStateException("PlaceholderAPI rejected the BetterRTP expansion");
                        return true;
                    });
    }

    @Override
    public void onDisable() {
        RTP.getOperations().clear();
        playerDataManager.clear();
        if (editorBridge != null) editorBridge.close();
        invs.closeAll();
        queue.unload();
        rtpLogger.unload();
    }

    public boolean isPlaceholderAPI() {
        return Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI");
    }

    @Override
    public boolean onCommand(CommandSender sendi, Command cmd, String label, String[] args) {
        try {
            this.cmd.commandExecuted(sendi, label, args);
        } catch (NullPointerException e) {
            e.printStackTrace();
            Message_RTP.sms(sendi, "&cERROR &7Seems like your Administrator did not update their language file!");
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return this.cmd.onTabComplete(sender, args);
    }

    public void reload(CommandSender sendi) {
        invs.closeAll();
        loadAll();
        MessagesCore.RELOAD.send(sendi);
    }

    //(Re)Load all plugin systems/files/cache
    private void loadAll() {
        RTP.getOperations().clear();
        DependencyGuard.reset();
        foliaHandler.load();
        playerDataManager.clear();
        for (org.bukkit.entity.Player player : Bukkit.getOnlinePlayers())
            playerDataManager.startSession(player);
        files.loadAll();
        settings.load();
        cooldowns.load();
        rtpLogger.setup(this);
        invs.load();
        RTP.load();
        // Publish the world policy before asynchronous cooldown-table discovery.
        databaseHandler.load();
        cmd.load();
        listener.load();
        eco.load();
        perms.register();
        queue.load();
    }

    public static void debug(String str) {
        getInstance().getLogger().info(str);
    }
}
