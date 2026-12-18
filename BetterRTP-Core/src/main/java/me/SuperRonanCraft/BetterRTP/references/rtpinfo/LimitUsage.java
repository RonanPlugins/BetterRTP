package me.SuperRonanCraft.BetterRTP.references.rtpinfo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Immutable lifetime total and recent successful RTP timestamps for a player/scope. */
public final class LimitUsage {
    public static final String GLOBAL = "";
    public static final LimitUsage EMPTY = new LimitUsage(0, Collections.emptyList());

    public final long total;
    private final List<Long> times;

    public LimitUsage(long total, List<Long> times) {
        this.total = total;
        List<Long> sorted = new ArrayList<>(times);
        Collections.sort(sorted);
        this.times = Collections.unmodifiableList(sorted);
    }

    public LimitUsage record(long now, long duration) {
        List<Long> recent = new ArrayList<>();
        if (duration > 0) {
            long cutoff = now - duration;
            for (Long time : times) if (time > cutoff) recent.add(time);
            recent.add(now);
        }
        return new LimitUsage(total + 1, recent);
    }

    /** 0 if available, -1 if lifetime exhausted, or milliseconds until a use is available. */
    public long waitTime(long amount, long duration, long now, long lifetimeCount) {
        if (amount <= 0) return 0;
        if (duration == 0) return lifetimeCount >= amount ? -1 : 0;
        long cutoff = now - duration;
        int first = 0;
        while (first < times.size() && times.get(first) <= cutoff) first++;
        int used = times.size() - first;
        if (used < amount) return 0;
        // If the cap was lowered, enough old uses must expire to be below the new cap.
        long next = times.get(times.size() - (int) amount);
        return Math.max(1, duration - (now - next));
    }
}
