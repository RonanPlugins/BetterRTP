package me.SuperRonanCraft.BetterRTP.player.events;

import com.tcoded.folialib.wrapper.task.WrappedTask;
import me.SuperRonanCraft.BetterRTP.BetterRTP;
import me.SuperRonanCraft.BetterRTP.versions.AsyncHandler;
import org.bukkit.event.world.WorldLoadEvent;

public class WorldLoad {

    WrappedTask loader;

    void load(WorldLoadEvent e) {
        // Excluded temporary worlds do not need cooldown tables. Do not cancel a
        // pending refresh for an allowed world when an unrelated world appears.
        if (BetterRTP.getInstance().getRTP().isWorldDisabled(e.getWorld().getName())) return;
        if (loader != null)
            loader.cancel();
        loader = AsyncHandler.syncLater(() -> {
            BetterRTP.debug("New world `" + e.getWorld().getName() + "` detected! Reloaded Databases!");
            BetterRTP.getInstance().getDatabaseHandler().load();
        }, 20L * 5);
    }
}
