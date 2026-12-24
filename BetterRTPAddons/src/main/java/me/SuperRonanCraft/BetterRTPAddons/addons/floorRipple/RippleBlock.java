package me.SuperRonanCraft.BetterRTPAddons.addons.floorRipple;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;

import java.util.Locale;

/** A snapshot captured on the block's region and sent later on the viewer's entity thread. */
@FunctionalInterface
interface RippleBlock {
    boolean MODERN = supportsBlockData();

    static boolean supportsBlockData() {
        try {
            Block.class.getMethod("getBlockData");
            return true;
        } catch (NoSuchMethodException legacy) {
            return false;
        }
    }

    void send(Player viewer, Location location);

    static RippleBlock material(String raw) {
        String name = raw.trim().toUpperCase(Locale.ROOT);
        if (!RippleBlock.MODERN)
            return LegacyBlocks.material(name);
        Material type = Material.matchMaterial(name);
        if (type == null || !type.isBlock() || !type.isSolid())
            throw new IllegalArgumentException(name);
        return NativeBlocks.material(type);
    }

    static RippleBlock snapshot(Block block) {
        return RippleBlock.MODERN ? NativeBlocks.snapshot(block) : LegacyBlocks.snapshot(block);
    }
}

// Keep all BlockData signatures out of classes loaded by pre-1.13 servers.
final class NativeBlocks {
    static RippleBlock material(Material type) {
        return change(type.createBlockData());
    }

    static RippleBlock snapshot(Block block) {
        return change(block.getBlockData());
    }

    static RippleBlock change(BlockData data) {
        return (viewer, location) -> viewer.sendBlockChange(location, data);
    }
}

@SuppressWarnings("deprecation")
final class LegacyBlocks {
    static RippleBlock material(String name) {
        int separator = name.indexOf(':');
        Material type = Material.matchMaterial(separator < 0 ? name : name.substring(0, separator));
        int data = separator < 0 ? 0 : Integer.parseInt(name.substring(separator + 1));
        if (type == null || !type.isBlock() || !type.isSolid() || data < 0 || data > 15)
            throw new IllegalArgumentException(name);
        return change(type, (byte) data);
    }

    static RippleBlock snapshot(Block block) {
        return change(block.getType(), block.getData());
    }

    private static RippleBlock change(Material type, byte data) {
        return (viewer, location) -> viewer.sendBlockChange(location, type, data);
    }
}
