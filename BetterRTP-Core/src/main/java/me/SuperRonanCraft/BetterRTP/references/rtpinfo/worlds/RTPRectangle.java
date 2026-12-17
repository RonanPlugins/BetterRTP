package me.SuperRonanCraft.BetterRTP.references.rtpinfo.worlds;

import me.SuperRonanCraft.BetterRTP.player.rtp.RTP_SHAPE;

import java.util.Map;
import java.util.logging.Logger;

/** Absolute, inclusive block coordinates configured for a rectangular RTP region. */
public final class RTPRectangle {
    public static final RTPRectangle DEFAULT = new RTPRectangle(-1000, 1000, -1000, 1000);

    private final Integer minX, maxX, minZ, maxZ;

    public RTPRectangle(Integer minX, Integer maxX, Integer minZ, Integer maxZ) {
        this.minX = minX;
        this.maxX = maxX;
        this.minZ = minZ;
        this.maxZ = maxZ;
    }

    public Integer getMinX() { return minX; }
    public Integer getMaxX() { return maxX; }
    public Integer getMinZ() { return minZ; }
    public Integer getMaxZ() { return maxZ; }

    public boolean isValid() {
        return minX != null && maxX != null && minZ != null && maxZ != null
                && minX <= maxX && minZ <= maxZ;
    }

    /** Missing coordinates inherit their defaults; explicitly malformed coordinates remain invalid. */
    public RTPRectangle withOverrides(Map<?, ?> values) {
        if (values == null) return this;
        Integer xMin = minX, xMax = maxX, zMin = minZ, zMax = maxZ;
        for (Map.Entry<?, ?> entry : values.entrySet()) {
            String key = String.valueOf(entry.getKey());
            if (key.equalsIgnoreCase("MinX")) xMin = integer(entry.getValue());
            else if (key.equalsIgnoreCase("MaxX")) xMax = integer(entry.getValue());
            else if (key.equalsIgnoreCase("MinZ")) zMin = integer(entry.getValue());
            else if (key.equalsIgnoreCase("MaxZ")) zMax = integer(entry.getValue());
        }
        return new RTPRectangle(xMin, xMax, zMin, zMax);
    }

    private static Integer integer(Object value) {
        if (!(value instanceof Byte || value instanceof Short || value instanceof Integer || value instanceof Long))
            return null;
        long number = ((Number) value).longValue();
        return number >= Integer.MIN_VALUE && number <= Integer.MAX_VALUE ? (int) number : null;
    }

    public void warnIfInvalid(RTP_SHAPE shape, Logger logger, String source) {
        if (shape == RTP_SHAPE.RECTANGLE && !isValid())
            logger.warning("Invalid RTP rectangle for " + source
                    + "! MinX/MaxX and MinZ/MaxZ must be integers with each minimum <= its maximum. "
                    + "RTP will not search this region until it is corrected.");
    }
}
