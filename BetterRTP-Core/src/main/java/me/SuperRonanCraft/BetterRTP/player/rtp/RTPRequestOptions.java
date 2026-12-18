package me.SuperRonanCraft.BetterRTP.player.rtp;

import me.SuperRonanCraft.BetterRTP.references.rtpinfo.RTPBounds;
import me.SuperRonanCraft.BetterRTP.references.rtpinfo.worlds.RTPRectangle;
import me.SuperRonanCraft.BetterRTP.references.rtpinfo.worlds.RTPWorld;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** One-request horizontal overrides for /rtp player; never persisted in configuration. */
public final class RTPRequestOptions {

    private static final int MAX_RADIUS = 30_000_000;
    private static final String[] KEYS = {"rad", "minrad", "center", "shape"};
    private final Integer radius, minRadius, centerX, centerZ;
    private final RTP_SHAPE shape;

    private RTPRequestOptions(Integer radius, Integer minRadius, Integer centerX, Integer centerZ, RTP_SHAPE shape) {
        this.radius = radius;
        this.minRadius = minRadius;
        this.centerX = centerX;
        this.centerZ = centerZ;
        this.shape = shape;
    }

    /** Returns null for a legacy flags-only command. Options and flags can be interleaved. */
    public static RTPRequestOptions parse(String[] args, int start) {
        Integer radius = null, minRadius = null, centerX = null, centerZ = null;
        RTP_SHAPE shape = null;
        Set<String> seen = new HashSet<>();
        for (int i = start; i < args.length; i++) {
            String arg = args[i];
            if (isFlag(arg)) continue;
            int equals = arg.indexOf('=');
            if (equals <= 0) throw invalid("Expected a named option (key=value) or an existing RTP flag.");
            String key = key(arg);
            if (!seen.add(key)) throw invalid("An option cannot be specified more than once.");
            String value = arg.substring(equals + 1);
            switch (key) {
                case "rad": radius = number(value, 1, MAX_RADIUS, "rad"); break;
                case "minrad": minRadius = number(value, 0, MAX_RADIUS, "minrad"); break;
                case "center":
                    String[] parts = value.split(",", -1);
                    if (parts.length != 2) throw invalid("center must be two integer coordinates, e.g. center=500,-50.");
                    centerX = number(parts[0], -MAX_RADIUS, MAX_RADIUS - 1, "center X");
                    centerZ = number(parts[1], -MAX_RADIUS, MAX_RADIUS - 1, "center Z");
                    break;
                case "shape":
                    if ("circle".equalsIgnoreCase(value)) shape = RTP_SHAPE.CIRCLE;
                    else if ("square".equalsIgnoreCase(value)) shape = RTP_SHAPE.SQUARE;
                    else throw invalid("shape must be circle or square.");
                    break;
                default: throw invalid("Unknown named option. Use rad, minrad, center or shape.");
            }
        }
        if (radius != null && minRadius != null && minRadius >= radius)
            throw invalid("minrad must be smaller than rad.");
        return seen.isEmpty() ? null : new RTPRequestOptions(radius, minRadius, centerX, centerZ, shape);
    }

    /** Resolve against the selected player's effective configuration, then clip to the real world border. */
    public RTPBounds resolve(RTPWorld world, RTPBounds configured) {
        boolean rectangular = world.getShape() == RTP_SHAPE.RECTANGLE;
        if (rectangular && radius == null)
            throw invalid("The configured region is a rectangle; specify rad to create a temporary circle or square.");
        int max = radius == null ? configured.getMaxRadius() : radius;
        int min = minRadius != null ? minRadius : radius != null ? 0 : world.getMinRadius();
        if (min < 0 || max <= min) throw invalid("The effective minrad must be non-negative and smaller than rad.");
        RTP_SHAPE effectiveShape = shape != null ? shape : radius != null ? RTP_SHAPE.CIRCLE : world.getShape();
        int x, z;
        if (centerX != null) {
            x = centerX;
            z = centerZ;
        } else if (rectangular) {
            RTPRectangle rect = world.getRectangle();
            if (rect == null || !rect.isValid()) throw invalid("The configured rectangle is invalid; specify center=x,z.");
            x = midpoint(rect.getMinX(), rect.getMaxX());
            z = midpoint(rect.getMinZ(), rect.getMaxZ());
        } else {
            x = configured.getCenterX();
            z = configured.getCenterZ();
        }
        if (x < -MAX_RADIUS || x >= MAX_RADIUS || z < -MAX_RADIUS || z >= MAX_RADIUS)
            throw invalid("The effective center is outside Minecraft's coordinate limits.");
        RTPBounds bounds = RTPBounds.override(world.getWorld(), effectiveShape, x, z, min, max);
        if (!bounds.isValid()) throw invalid("The requested region does not overlap the world border.");
        return bounds;
    }

    private static int midpoint(int min, int max) {
        return (int) Math.floorDiv((long) min + max, 2L);
    }

    private static Integer number(String value, int min, int max, String name) {
        try {
            int number = Integer.parseInt(value);
            if (number >= min && number <= max) return number;
        } catch (NumberFormatException ignored) {
            // Provide the same clear error for malformed and out-of-range numbers.
        }
        throw invalid(name + " must be an integer between " + min + " and " + max + ".");
    }

    private static boolean isFlag(String value) {
        for (RTP_PlayerInfo.RTP_PLAYERINFO_FLAG flag : RTP_PlayerInfo.RTP_PLAYERINFO_FLAG.values())
            if (flag.name().equalsIgnoreCase(value)) return true;
        return false;
    }

    private static String key(String arg) {
        int equals = arg.indexOf('=');
        String name = (equals >= 0 ? arg.substring(0, equals) : arg).toLowerCase(Locale.ROOT);
        if ("radius".equals(name)) return "rad";
        if ("minradius".equals(name)) return "minrad";
        return name;
    }

    public static List<String> complete(String[] args, int start, boolean allowOptions) {
        List<String> choices = new ArrayList<>();
        Set<String> used = new HashSet<>();
        for (int i = start; i < args.length - 1; i++) used.add(key(args[i]));
        String prefix = args[args.length - 1].toLowerCase(Locale.ROOT);
        for (RTP_PlayerInfo.RTP_PLAYERINFO_FLAG flag : RTP_PlayerInfo.RTP_PLAYERINFO_FLAG.values())
            if (!used.contains(key(flag.name())) && flag.name().toLowerCase(Locale.ROOT).startsWith(prefix))
                choices.add(flag.name());
        if (!allowOptions) return choices;
        for (String key : KEYS)
            if (!used.contains(key) && (key + "=").startsWith(prefix)) choices.add(key + "=");
        if (!used.contains("shape") && prefix.startsWith("shape=")) {
            for (String value : new String[]{"shape=circle", "shape=square"})
                if (value.startsWith(prefix)) choices.add(value);
        }
        if (!used.contains("rad") && prefix.startsWith("rad=") && "rad=500".startsWith(prefix)) choices.add("rad=500");
        if (!used.contains("minrad") && prefix.startsWith("minrad=") && "minrad=0".startsWith(prefix)) choices.add("minrad=0");
        if (!used.contains("center") && prefix.startsWith("center=") && "center=0,0".startsWith(prefix)) choices.add("center=0,0");
        return choices;
    }

    private static InvalidOptionsException invalid(String message) {
        return new InvalidOptionsException(message);
    }

    public static final class InvalidOptionsException extends IllegalArgumentException {
        private InvalidOptionsException(String message) { super(message); }
    }
}
