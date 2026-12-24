package me.SuperRonanCraft.BetterRTPAddons.addons.flashback;

import me.SuperRonanCraft.BetterRTP.versions.AsyncHandler;
import me.SuperRonanCraft.BetterRTPAddons.Main;
import org.bukkit.Location;
import org.bukkit.entity.Player;


import java.util.*;

public class FlashbackPlayer {
    Player p;
    Location oldLoc;
    AddonFlashback plugin;
    private final List<Runnable> cancellations = new ArrayList<>();

    public FlashbackPlayer(AddonFlashback plugin, Player p, Location oldLoc, Long seconds, HashMap<Long, String> warnings) {
        this.plugin = plugin;
        this.p = p;
        this.oldLoc = oldLoc;
        if (warnings != null)
            createTimers(seconds, orderMap(warnings));
        schedule(runFlashback(seconds), seconds);
    }

    private void schedule(Runnable action, long delaySeconds) {
        // Timers run globally. Only touch the player from their owning region.
        cancellations.add(AsyncHandler.syncLater(() -> AsyncHandler.syncAtEntity(p, () -> {
            if (current()) action.run();
        }, () -> {}), Math.max(1L, 20L * delaySeconds))::cancel);
    }

    private boolean current() {
        return Main.getInstance().isEnabled() && p.isOnline() && plugin.players.get(p.getUniqueId()) == this;
    }

    void createTimers(Long seconds, TreeMap<Long, String> warnings) {
        for (Map.Entry<Long, String> entry : warnings.entrySet()) {
            String str = entry.getValue();
            long time = seconds - entry.getKey();
            if (time >= 0)
                schedule(runWarning(str), time);
        }
    }

    TreeMap<Long, String> orderMap(HashMap<Long, String> warnings) {
        return new TreeMap<>(warnings);
    }

    private Runnable runFlashback(Long seconds) {
        if (!plugin.database.setPlayer(p, oldLoc, System.currentTimeMillis() + (seconds * 1000)))
            p.sendMessage("A Database error has occurred!");
        return () -> {
            plugin.msgs.getWarning(p);
            AsyncHandler.teleportAsync(p, oldLoc).whenComplete((success, error) ->
                    AsyncHandler.syncAtEntity(p, () -> {
                        if (!current()) return;
                        if (Boolean.TRUE.equals(success) && error == null) {
                            plugin.database.removePlayer(p);
                            plugin.players.remove(p.getUniqueId(), this);
                        } else {
                            Main.getInstance().getLogger().warning("Flashback failed for " + p.getUniqueId()
                                    + "; keeping return location for reconnect.");
                        }
                    }, () -> {}));
        };
    }

    private Runnable runWarning(String msg) {
        return () -> plugin.msgs.sms(p, msg);
    }

    public void cancel() {
        cancellations.forEach(Runnable::run);
    }
}
