package me.SuperRonanCraft.BetterRTP.references.rtpinfo;

import me.SuperRonanCraft.BetterRTP.versions.AsyncHandler;
import me.SuperRonanCraft.BetterRTP.references.database.DatabaseChunkData;
import me.SuperRonanCraft.BetterRTP.BetterRTP;
import me.SuperRonanCraft.BetterRTP.references.rtpinfo.worlds.RTPWorld;
import me.SuperRonanCraft.BetterRTP.references.rtpinfo.worlds.WORLD_TYPE;
import org.bukkit.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.bukkit.block.Block;

import java.util.List;
import java.util.concurrent.CompletableFuture;

public class RandomLocation {

    public static Location generateLocation(RTPWorld rtpWorld) {
        return generateLocation(RTPBounds.of(rtpWorld));
    }

    public static Location generateLocation(RTPBounds bounds) {
        return bounds.randomLocation();
    }

    public static Location getSafeLocation(WORLD_TYPE type, World world, Location loc, int minY, int maxY, List<String> biomes) {
        switch (type) { //Get a Y position and check for bad blocks
            case NETHER: return getLocAtNether(loc.getBlockX(), loc.getBlockZ(), minY, maxY, world, biomes);
            case NORMAL:
            default: return getLocAtNormal(loc.getBlockX(), loc.getBlockZ(), minY, maxY, world, biomes);
        }
    }
    private static Location getLocAtNormal(int x, int z, int minY, int maxY, World world, List<String> biomes) {
        Block b = getHighestBlock(x, z, world);
        if (!b.getType().isSolid()) { //Water, lava, shrubs...
            if (!badBlock(b.getType().name(), x, z, world, null)) { //Make sure it's not an invalid block (ex: water, lava...)
                //int y = world.getHighestBlockYAt(x, z);
                b = world.getBlockAt(x, b.getY() - 1, z);
            }
        }
        //Between max and min y
        if (    b.getY() >= minY
                && b.getY() <= maxY
                && !badBlock(b.getType().name(), x, z, world, biomes)) {
            return new Location(world, x, b.getY() + 1, z);
        }
        return null;
    }

    public static Block getHighestBlock(int x, int z, World world) {
        Block b = world.getHighestBlockAt(x, z);
        if (b.getType().toString().endsWith("AIR")) //1.15.1 or less
            b = world.getBlockAt(x, b.getY() - 1, z);
        return b;
    }

    private static Location getLocAtNether(int x, int z, int minY, int maxY, World world, List<String> biomes) {
        //Max and Min Y
        for (int y = minY + 1; y < maxY/*world.getMaxHeight()*/; y++) {
            Block block_current = world.getBlockAt(x, y, z);
            if (block_current.getType().name().endsWith("AIR") || !block_current.getType().isSolid()) {
                if (!block_current.getType().name().endsWith("AIR") &&
                        !block_current.getType().isSolid()) { //Block is not a solid (ex: lava, water...)
                    String block_in = block_current.getType().name();
                    if (badBlock(block_in, x, z, world, null))
                        continue;
                }
                String block = world.getBlockAt(x, y - 1, z).getType().name();
                if (block.endsWith("AIR")) //Block below is air, skip
                    continue;
                if (world.getBlockAt(x, y + 1, z).getType().name().endsWith("AIR") //Head space
                        && !badBlock(block, x, z, world, biomes)) //Valid block
                    return new Location(world, x, y, z);
            }
        }
        return null;
    }

    // Bad blocks, or bad biome
    public static boolean badBlock(String block, int x, int z, World world, List<String> biomes) {
        for (String currentBlock : BetterRTP.getInstance().getRTP().getBlockList()) //Check Block
            if (currentBlock.equalsIgnoreCase(block))
                return true;
        //Check Biomes
        if (biomes == null || biomes.isEmpty())
            return false;
        String biomeCurrent = world.getBiome(x, z).name();
        for (String biome : biomes)
            if (biomeCurrent.toUpperCase().contains(biome.toUpperCase()))
                return false;
        return true;
        //FALSE MEANS NO BAD BLOCKS/BIOME WHERE FOUND!
    }

    private static final AtomicBoolean testing = new AtomicBoolean();

    public static void runChunkTest() {
        BetterRTP plugin = BetterRTP.getInstance();
        World world = Bukkit.getWorld("world");
        DatabaseChunkData database = plugin.getDatabaseHandler().getDatabaseChunks();
        if (world == null || !database.isLoaded()) {
            plugin.getLogger().warning("Chunk test requires a loaded 'world' and a ready chunk database.");
            return;
        }
        if (!testing.compareAndSet(false, true)) {
            plugin.getLogger().warning("Chunk test already running.");
            return;
        }
        plugin.getLogger().info("Starting chunk test!");
        cacheChunkAt(world, database, -32, -32);
    }

    private static void cacheChunkAt(World world, DatabaseChunkData database, int x, int z) {
        Location center = new Location(world, x * 16 + 8, 0, z * 16 + 8);
        CompletableFuture<Void> written = new CompletableFuture<>();
        AsyncHandler.atLoadedChunk(center, () -> {
            Chunk chunk = center.getChunk();
            ChunkSnapshot snapshot = chunk.getChunkSnapshot(true, true, false);
            database.writeChunk(chunk, snapshot.getHighestBlockYAt(8, 8), snapshot.getBiome(8, 8))
                    .whenComplete((unused, error) -> {
                        if (error != null) written.completeExceptionally(error);
                        else written.complete(null);
                    });
        }).thenCompose(unused -> written).whenComplete((unused, error) -> {
            if (error != null || (x == 32 && z == 32)) {
                testing.set(false);
                if (error != null)
                    BetterRTP.getInstance().getLogger().warning("Chunk test stopped at " + x + ", " + z + ": " + error);
                else
                    BetterRTP.getInstance().getLogger().info("Chunk test complete.");
                return;
            }
            cacheChunkAt(world, database, z == 32 ? x + 1 : x, z == 32 ? -32 : z + 1);
        });
    }
}
