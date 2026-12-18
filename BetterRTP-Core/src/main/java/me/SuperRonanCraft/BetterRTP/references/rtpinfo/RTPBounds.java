package me.SuperRonanCraft.BetterRTP.references.rtpinfo;

import me.SuperRonanCraft.BetterRTP.player.rtp.RTP_SHAPE;
import me.SuperRonanCraft.BetterRTP.references.rtpinfo.worlds.RTPWorld;
import me.SuperRonanCraft.BetterRTP.references.rtpinfo.worlds.RTPRectangle;
import me.SuperRonanCraft.BetterRTP.references.rtpinfo.worlds.WorldPlayer;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.WorldBorder;

import java.util.concurrent.ThreadLocalRandom;

/** Immutable horizontal bounds shared by coordinate generation and validation. */
public final class RTPBounds {

    // The block containing the destination's center must be inside Minecraft's coordinate limits.
    private static final int WORLD_MIN = -30_000_000, WORLD_MAX = 29_999_999;
    private static final double HALF_DIAGONAL = Math.sqrt(0.5);
    private static final int MAX_CIRCLE_DRAWS = 128;

    private final World world;
    private final RTP_SHAPE shape;
    private final int centerX, centerZ, minRadius, maxRadius;
    private final int xLow, xHigh, zLow, zHigh;

    private RTPBounds(World world, RTP_SHAPE shape, int centerX, int centerZ, int minRadius, int maxRadius,
                      int borderXLow, int borderXHigh, int borderZLow, int borderZHigh, RTPRectangle rectangle) {
        this.world = world;
        this.shape = shape;
        this.centerX = centerX;
        this.centerZ = centerZ;
        this.minRadius = minRadius;
        this.maxRadius = maxRadius;
        if (shape == RTP_SHAPE.RECTANGLE) {
            // Intersect the absolute rectangle with the world and optional world-border limits.
            boolean valid = rectangle != null && rectangle.isValid();
            this.xLow = valid ? Math.max(borderXLow, rectangle.getMinX()) : 1;
            this.xHigh = valid ? Math.min(borderXHigh, rectangle.getMaxX()) : 0;
            this.zLow = valid ? Math.max(borderZLow, rectangle.getMinZ()) : 1;
            this.zHigh = valid ? Math.min(borderZHigh, rectangle.getMaxZ()) : 0;
        } else {
            // Use long arithmetic before clipping to prevent overflowing center +/- radius.
            this.xLow = (int) Math.max(borderXLow, (long) centerX - Math.max(0, maxRadius));
            this.xHigh = (int) Math.min(borderXHigh, (long) centerX + Math.max(0, maxRadius));
            this.zLow = (int) Math.max(borderZLow, (long) centerZ - Math.max(0, maxRadius));
            this.zHigh = (int) Math.min(borderZHigh, (long) centerZ + Math.max(0, maxRadius));
        }
    }

    /** Resolve the world border once, before handing bounds to an async search. */
    public static RTPBounds resolve(RTPWorld settings) {
        return resolve(settings.getWorld(), settings.getShape(), settings.getCenterX(), settings.getCenterZ(),
                settings.getMinRadius(), settings.getMaxRadius(), settings.getRectangle(), settings.getUseWorldborder(), true);
    }

    /** A one-off region always clips to the actual border without moving an explicit center. */
    public static RTPBounds override(World world, RTP_SHAPE shape, int centerX, int centerZ, int minRadius, int maxRadius) {
        return resolve(world, shape, centerX, centerZ, minRadius, maxRadius, null, true, false);
    }

    private static RTPBounds resolve(World world, RTP_SHAPE shape, int centerX, int centerZ, int minRadius, int max,
                                     RTPRectangle rectangle, boolean useBorder, boolean recenter) {
        int xLow = WORLD_MIN, xHigh = WORLD_MAX, zLow = WORLD_MIN, zHigh = WORLD_MAX;
        if (world != null && useBorder) {
            WorldBorder border = world.getWorldBorder();
            Location center = border.getCenter();
            double half = border.getSize() / 2.0;
            // Rectangles use absolute coordinates, so the border clips rather than recenters them.
            if (recenter && shape != RTP_SHAPE.RECTANGLE) {
                centerX = center.getBlockX();
                centerZ = center.getBlockZ();
                max = Math.min(max, (int) half);
            }
            // Validate the actual destination block center (x + .5, z + .5).
            xLow = Math.max(xLow, (int) Math.ceil(center.getX() - half - 0.5));
            xHigh = Math.min(xHigh, (int) Math.ceil(center.getX() + half - 0.5) - 1);
            zLow = Math.max(zLow, (int) Math.ceil(center.getZ() - half - 0.5));
            zHigh = Math.min(zHigh, (int) Math.ceil(center.getZ() + half - 0.5) - 1);
        }
        return new RTPBounds(world, shape, centerX, centerZ, minRadius, max,
                xLow, xHigh, zLow, zHigh, rectangle);
    }

    public static RTPBounds of(RTPWorld settings) {
        if (settings instanceof WorldPlayer) {
            RTPBounds bounds = ((WorldPlayer) settings).getBounds();
            if (bounds != null) return bounds;
        }
        return resolve(settings);
    }

    public World getWorld() { return world; }
    public int getCenterX() { return centerX; }
    public int getCenterZ() { return centerZ; }
    public int getMaxRadius() { return maxRadius; }
    public int getMinRadius() { return minRadius; }
    public RTP_SHAPE getShape() { return shape; }
    public int getXLow() { return xLow; }
    public int getXHigh() { return xHigh; }
    public int getZLow() { return zLow; }
    public int getZHigh() { return zHigh; }

    public boolean isValid() {
        return world != null && xLow <= xHigh && zLow <= zHigh
                && (shape == RTP_SHAPE.RECTANGLE || (minRadius >= 0 && maxRadius > minRadius));
    }

    public boolean contains(Location location) {
        return contains(location, shape);
    }

    public boolean contains(Location location, RTP_SHAPE candidateShape) {
        return location != null && world != null && world.equals(location.getWorld())
                && location.getX() >= WORLD_MIN && location.getX() < WORLD_MAX + 1.0
                && location.getZ() >= WORLD_MIN && location.getZ() < WORLD_MAX + 1.0
                && contains(location.getBlockX(), location.getBlockZ(), candidateShape);
    }

    public boolean contains(long x, long z) {
        return contains(x, z, shape);
    }

    private boolean contains(long x, long z, RTP_SHAPE candidateShape) {
        if (!isValid() || x < xLow || x > xHigh || z < zLow || z > zHigh) return false;
        if (shape == RTP_SHAPE.RECTANGLE || candidateShape == RTP_SHAPE.RECTANGLE)
            return shape == candidateShape;
        long dx = x - centerX, dz = z - centerZ;
        if (candidateShape == RTP_SHAPE.CIRCLE) {
            // Bounds above guarantee |dx| and |dz| <= maxRadius, so their squared sum fits in a long.
            long distanceSquared = dx * dx + dz * dz;
            return distanceSquared >= (long) minRadius * minRadius
                    && distanceSquared <= (long) maxRadius * maxRadius;
        }
        return Math.max(Math.abs(dx), Math.abs(dz)) >= minRadius;
    }

    public Location randomLocation() {
        if (!isValid()) return null;
        ThreadLocalRandom random = ThreadLocalRandom.current();
        return shape == RTP_SHAPE.CIRCLE ? randomCircle(random) : randomSquareOrRectangle(random);
    }

    private Location randomSquareOrRectangle(ThreadLocalRandom random) {
        if (shape == RTP_SHAPE.RECTANGLE || minRadius == 0)
            return new Location(world, random.nextLong(xLow, (long) xHigh + 1), 69,
                    random.nextLong(zLow, (long) zHigh + 1));

        // Four disjoint strips covering the square ring, clipped to the effective bounds.
        long innerXLow = (long) centerX - minRadius + 1;
        long innerXHigh = (long) centerX + minRadius - 1;
        long innerZLow = (long) centerZ - minRadius + 1;
        long innerZHigh = (long) centerZ + minRadius - 1;
        Rectangle[] strips = {
                new Rectangle(xLow, Math.min(xHigh, innerXLow - 1), zLow, zHigh),
                new Rectangle(Math.max(xLow, innerXHigh + 1), xHigh, zLow, zHigh),
                new Rectangle(Math.max(xLow, innerXLow), Math.min(xHigh, innerXHigh),
                        zLow, Math.min(zHigh, innerZLow - 1)),
                new Rectangle(Math.max(xLow, innerXLow), Math.min(xHigh, innerXHigh),
                        Math.max(zLow, innerZHigh + 1), zHigh)
        };
        long total = 0;
        for (Rectangle strip : strips) total += strip.area();
        if (total == 0) return null;
        long index = random.nextLong(total);
        for (Rectangle strip : strips) {
            long area = strip.area();
            if (index < area)
                return new Location(world, strip.xLow + index % strip.width, 69,
                        strip.zLow + index / strip.width);
            index -= area;
        }
        return null;
    }

    private Location randomCircle(ThreadLocalRandom random) {
        // Expand the annulus by half a block diagonal so every eligible integer coordinate
        // has its entire unit square in the sampling area. Rounding + rejection then samples
        // valid block coordinates uniformly, including the inner and outer boundaries.
        double inner = Math.max(0, minRadius - HALF_DIAGONAL);
        double outer = maxRadius + HALF_DIAGONAL;
        double area = (outer - inner) * (outer + inner);
        long width = (long) xHigh - xLow + 1;
        long height = (long) zHigh - zLow + 1;
        boolean sampleBox = width * height <= Math.PI * area;
        for (int i = 0; i < MAX_CIRCLE_DRAWS; i++) {
            long x, z;
            if (sampleBox) {
                // Prefer the clipped bounding box when it is the smaller proposal area.
                x = random.nextLong(xLow, (long) xHigh + 1);
                z = random.nextLong(zLow, (long) zHigh + 1);
            } else {
                double radius = Math.sqrt(inner * inner + random.nextDouble() * area);
                double angle = random.nextDouble() * 2 * Math.PI;
                x = centerX + Math.round(radius * Math.cos(angle));
                z = centerZ + Math.round(radius * Math.sin(angle));
            }
            if (contains(x, z)) return new Location(world, x, 69, z);
        }
        // A clipped or nearly empty range must never cause an unbounded search.
        return null;
    }

    private static final class Rectangle {
        private final long xLow, zLow, width, height;

        private Rectangle(long xLow, long xHigh, long zLow, long zHigh) {
            this.xLow = xLow;
            this.zLow = zLow;
            this.width = Math.max(0, xHigh - xLow + 1);
            this.height = Math.max(0, zHigh - zLow + 1);
        }

        private long area() {
            return width * height;
        }
    }
}
