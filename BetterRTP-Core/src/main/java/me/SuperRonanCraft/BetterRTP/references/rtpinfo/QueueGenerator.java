package me.SuperRonanCraft.BetterRTP.references.rtpinfo;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.jetbrains.annotations.Nullable;

import com.tcoded.folialib.wrapper.task.WrappedTask;

import me.SuperRonanCraft.BetterRTP.BetterRTP;
import me.SuperRonanCraft.BetterRTP.player.commands.RTP_SETUP_TYPE;
import me.SuperRonanCraft.BetterRTP.player.rtp.RTP;
import me.SuperRonanCraft.BetterRTP.references.database.DatabaseHandler;
import me.SuperRonanCraft.BetterRTP.references.helpers.HelperRTP;
import me.SuperRonanCraft.BetterRTP.references.rtpinfo.worlds.RTPWorld;
import me.SuperRonanCraft.BetterRTP.references.rtpinfo.worlds.WorldCustom;
import me.SuperRonanCraft.BetterRTP.versions.AsyncHandler;

public class QueueGenerator {


    public static final int queueMax = 32, queueMin = 2; //Amount to ready up for each rtp world
    private final int queueMaxAttempts = 50;

    // Claim the entire refill pass, including the database readiness delay. Old callbacks
    // must not restart generation after a reload or clear a newer pass.
    private volatile QueueRun activeRun;
    private WrappedTask task;

    public synchronized void unload() {
        activeRun = null;
        if (task != null) {
            task.cancel();
            task = null;
        }
    }

    public synchronized void load() {
        unload();
        generate(null);
    }

    synchronized void generate(@Nullable RTPWorld rtpWorld) {
        if (!QueueHandler.isEnabled() || activeRun != null || (rtpWorld != null && isExcluded(rtpWorld))) return;
        QueueRun run = new QueueRun(rtpWorld);
        activeRun = run;
        waitForDatabase(run);
    }

    private void waitForDatabase(QueueRun run) {
        schedule(run, true, 10L, () -> {
            if (!DatabaseHandler.getQueue().isLoaded()) {
                waitForDatabase(run);
                return;
            }
            BetterRTP.debug("Attempting to queue up some more safe locations...");
            queueGenerator(run);
        });
    }

    private boolean isCurrent(QueueRun run) {
        return activeRun == run && QueueHandler.isEnabled();
    }

    private synchronized void finish(QueueRun run) {
        if (activeRun == run) {
            activeRun = null;
            task = null;
        }
    }

    private void runSafely(QueueRun run, Runnable action) {
        if (!isCurrent(run)) return;
        try {
            action.run();
        } catch (RuntimeException | LinkageError error) {
            finish(run);
            BetterRTP.getInstance().getLogger().log(Level.WARNING, "Queue generation failed", error);
        }
    }

    private synchronized void schedule(QueueRun run, boolean async, long ticks, Runnable action) {
        if (!isCurrent(run)) return;
        try {
            Runnable guarded = () -> runSafely(run, action);
            task = async ? AsyncHandler.asyncLater(guarded, ticks) : AsyncHandler.syncLater(guarded, ticks);
        } catch (RuntimeException | LinkageError error) {
            finish(run);
            BetterRTP.getInstance().getLogger().log(Level.WARNING, "Could not schedule queue generation", error);
        }
    }

    private void queueGenerator(QueueRun run) {
        // Resolve world borders on the global/main scheduler, then do database work asynchronously.
        schedule(run, false, 20L, () -> {
            RTPBounds requested = run.rtpWorld == null || isExcluded(run.rtpWorld) ? null : RTPBounds.of(run.rtpWorld);
            List<QueueTarget> targets = new ArrayList<>();
            for (RTP_SETUP_TYPE setup : RTP_SETUP_TYPE.values()) {
                HashMap<String, RTPWorld> map = getFromSetup(setup);
                if (map == null) continue;
                for (Map.Entry<String, RTPWorld> entry : map.entrySet()) {
                    String id = getId(setup, entry.getKey());
                    if (!run.isDone(id) && !isExcluded(entry.getValue()))
                        targets.add(new QueueTarget(entry.getValue(), id));
                }
            }
            AsyncHandler.async(() -> runSafely(run, () -> fillQueue(run, requested, targets)));
        });
    }

    private void fillQueue(QueueRun run, RTPBounds requested, List<QueueTarget> targets) {
        // Prefer the requested setup (including permission-group bounds), but an exhausted
        // requested setup must not prevent other worlds or locations from being filled.
        if (requested != null && requested.isValid()) {
            String type = "rtp_" + (run.rtpWorld.getID() != null ? run.rtpWorld.getID() : requested.getWorld().getName());
            if (tryTarget(run, run.rtpWorld, requested, type)) return;
        }

        for (QueueTarget target : targets)
            if (tryTarget(run, target.world, target.bounds, target.id)) return;

        finish(run);
        BetterRTP.debug("Queueing paused, all targets filled or retry limits reached!");
    }

    private boolean tryTarget(QueueRun run, RTPWorld world, RTPBounds bounds, String id) {
        if (!isCurrent(run) || !bounds.isValid() || run.isDone(id) || isExcluded(world)) return false;
        TargetProgress progress = run.progress.get(id);
        int count = QueueHandler.getApplicableAsync(bounds).size();

        // Start a refill below the low-water mark, and fill toward queueMax once started.
        if (count >= queueMax || (progress == null && count >= queueMin)) {
            run.complete(id);
            return false;
        }

        if (progress == null) {
            progress = new TargetProgress();
            run.progress.put(id, progress);
        }
        if (progress.attempts >= queueMaxAttempts) {
            progress.done = true;
            BetterRTP.debug("Max attempts to create a Queue reached for " + id + " (amount: " + count + ")");
            return false;
        }

        // Count every candidate, even if no coordinate is generated, the chunk load fails,
        // no safe block is found, or the database cannot save it.
        progress.attempts++;
        addQueue(world, bounds, id, run);
        return true;
    }

    private static final class QueueTarget {
        private final RTPWorld world;
        private final RTPBounds bounds;
        private final String id;

        private QueueTarget(RTPWorld world, String id) {
            this.world = world;
            this.id = id;
            this.bounds = RTPBounds.of(world);
        }
    }

    private static final class QueueRun {
        private final RTPWorld rtpWorld;
        private final Map<String, TargetProgress> progress = new HashMap<>();

        private QueueRun(@Nullable RTPWorld rtpWorld) {
            this.rtpWorld = rtpWorld;
        }

        private boolean isDone(String id) {
            TargetProgress target = progress.get(id);
            return target != null && target.done;
        }

        private void complete(String id) {
            progress.computeIfAbsent(id, key -> new TargetProgress()).done = true;
        }
    }

    private static final class TargetProgress {
        private int attempts;
        private boolean done;
    }

    private static boolean isExcluded(RTPWorld world) {
        return world.getWorld() == null || BetterRTP.getInstance().getRTP().isWorldDisabled(world.getWorld().getName());
    }

    private static HashMap<String, RTPWorld> getFromSetup(RTP_SETUP_TYPE type) {
        switch (type) {
            case LOCATION: return BetterRTP.getInstance().getRTP().getRTPworldLocations();
            case CUSTOM_WORLD: return BetterRTP.getInstance().getRTP().getRTPcustomWorld();
            case DEFAULT:
                HashMap<String, RTPWorld> list = new HashMap<>();
                RTP rtp = BetterRTP.getInstance().getRTP();
                for (World world : Bukkit.getWorlds())
                    if (!rtp.isWorldDisabled(world.getName()) && !rtp.getRTPcustomWorld().containsKey(world.getName()))
                        list.put(world.getName(), new WorldCustom(world, rtp.getRTPdefaultWorld()));
                return list;
            default:
                break;
        }
        return null;
    }

    private static String getId(RTP_SETUP_TYPE type, String id) {
        switch (type) {
            case CUSTOM_WORLD: return "custom_" + id;
            case LOCATION: return "location_" + id;
            case DEFAULT: return "default_" + id;
            default:
                break;
        }
        return "unknown_" + id;
    }

    private void addQueue(RTPWorld rtpWorld, RTPBounds bounds, String id, QueueRun run) {
        if (!isCurrent(run)) return;
        Location loc = RandomLocation.generateLocation(bounds);
        if (loc == null) {
            BetterRTP.debug("Queue position wasn't able to generate a location!");
            queueGenerator(run);
            return;
        }

        AsyncHandler.atLoadedChunk(loc, () -> {
            if (!isCurrent(run)) return;
            Location safeLoc = RandomLocation.getSafeLocation(
                    HelperRTP.getWorldType(rtpWorld.getWorld()),
                    loc.getWorld(),
                    loc,
                    rtpWorld.getMinY(),
                    rtpWorld.getMaxY(),
                    rtpWorld.getBiomes());

            if (safeLoc == null) {
                queueGenerator(run);
                return;
            }

            AsyncHandler.async(() -> runSafely(run, () -> {
                QueueData data = DatabaseHandler.getQueue().addQueue(safeLoc);
                if (data != null) {
                    String _x = String.valueOf(data.getLocation().getBlockX());
                    String _y = String.valueOf(data.getLocation().getBlockY());
                    String _z = String.valueOf(data.getLocation().getBlockZ());
                    String _world = data.getLocation().getWorld().getName();
                    BetterRTP.debug("Queue position generated"
                            + ": id= " + id + ", database_ID= " + data.database_id
                            + ", location= x: " + _x + ", y: " + _y + ", z: " + _z + ", world: " + _world);
                } else {
                    BetterRTP.debug("Database error occurred for a queue when trying to save: " + safeLoc);
                }
                queueGenerator(run);
            }));
        }).exceptionally(error -> {
            if (isCurrent(run)) {
                BetterRTP.getInstance().getLogger().log(Level.WARNING,
                        "Failed to generate queue position for " + id + " at " + loc, error);
                queueGenerator(run);
            }
            return null;
        });
    }
}
