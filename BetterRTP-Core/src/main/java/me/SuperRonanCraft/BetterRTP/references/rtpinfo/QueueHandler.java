package me.SuperRonanCraft.BetterRTP.references.rtpinfo;

import me.SuperRonanCraft.BetterRTP.BetterRTP;
import me.SuperRonanCraft.BetterRTP.player.rtp.RTP_SHAPE;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_TeleportPostEvent;
import me.SuperRonanCraft.BetterRTP.references.database.DatabaseHandler;
import me.SuperRonanCraft.BetterRTP.references.database.DatabaseQueue;
import me.SuperRonanCraft.BetterRTP.references.rtpinfo.worlds.RTPWorld;
import me.SuperRonanCraft.BetterRTP.references.rtpinfo.worlds.WorldPlayer;
import me.SuperRonanCraft.BetterRTP.versions.AsyncHandler;
import org.bukkit.Location;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.plugin.PluginManager;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public class QueueHandler implements Listener { //Randomly queues up some safe locations

    boolean loaded = false;
    private final QueueGenerator generator = new QueueGenerator();

    public static boolean isEnabled() {
        return BetterRTP.getInstance().getSettings().isQueueEnabled();
    }

    public void registerEvents(BetterRTP pl) {
        PluginManager pm = pl.getServer().getPluginManager();
        pm.registerEvents(this, pl);
    }

    public void unload() {
        generator.unload();
    }

    public void load() {
        loaded = false;
        generator.load();
    }

    @EventHandler
    public void onRTP(RTP_TeleportPostEvent e) {
        //Delete previously used location
        remove(e.getLocation());
    }

    public static QueueData getRandomAsync(RTPWorld rtpWorld) {
        if (rtpWorld.getWorld() == null || BetterRTP.getInstance().getRTP().isWorldDisabled(rtpWorld.getWorld().getName())) return null;
        List<QueueData> queueData = getApplicableAsync(rtpWorld);
        // One-off command geometry may reuse queued locations but must not create a new refill target.
        boolean temporary = rtpWorld instanceof WorldPlayer && ((WorldPlayer) rtpWorld).getRequestOptions() != null;
        if (!temporary && queueData.size() <= QueueGenerator.queueMin)
            BetterRTP.getInstance().getQueue().generator.generate(rtpWorld);
        if (!queueData.isEmpty()) {
            QueueData randomQueue = queueData.get(ThreadLocalRandom.current().nextInt(queueData.size()));
            queueData.clear();
            return randomQueue;
        }
        return null;
    }

    public static List<QueueData> getApplicableAsync(RTPWorld rtpWorld) {
        if (!isEnabled()) return new ArrayList<>();
        return getApplicableAsync(RTPBounds.of(rtpWorld));
    }

    public static List<QueueData> getApplicableAsync(RTPBounds bounds) {
        if (!isEnabled() || !bounds.isValid()
                || BetterRTP.getInstance().getRTP().isWorldDisabled(bounds.getWorld().getName())) return new ArrayList<>();
        return DatabaseHandler.getQueue().getInRange(new DatabaseQueue.QueueRangeData(bounds));
    }

    public static void remove(Location loc) {
        if (!isEnabled()) return;
        AsyncHandler.async(() -> {
            //Delete all queue data async
            if (DatabaseHandler.getQueue().removeLocation(loc)) {
                //BetterRTP.getInstance().getQueue().queueList.remove(data);
                BetterRTP.debug("-Removed a queue " + loc);
            }
        });
    }

    public static boolean isInCircle(Location loc, RTPWorld rtpWorld) {
        return RTPBounds.of(rtpWorld).contains(loc, RTP_SHAPE.CIRCLE);
    }

    public static boolean isInSquare(Location loc, RTPWorld rtpWorld) {
        return RTPBounds.of(rtpWorld).contains(loc, RTP_SHAPE.SQUARE);
    }
}

