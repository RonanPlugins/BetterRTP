package me.SuperRonanCraft.BetterRTP.references.rtpinfo;

import org.bukkit.entity.Player;
import org.bukkit.permissions.PermissionAttachmentInfo;
import java.util.Locale;

/** Numeric permissions override the configured amount, not the timer or accounting scope. */
final class LimitPermissions {
    private static final String PREFIX = "betterrtp.limit.";

    static long resolve(Player player, String world, long fallback) {
        String worldPrefix = PREFIX + world.toLowerCase(Locale.ROOT) + ".";
        long general = -1, specific = -1;
        for (PermissionAttachmentInfo info : player.getEffectivePermissions()) {
            if (!info.getValue()) continue;
            String permission = info.getPermission().toLowerCase(Locale.ROOT);
            if (!permission.startsWith(PREFIX)) continue;
            boolean matchesWorld = permission.startsWith(worldPrefix);
            String number = permission.substring(matchesWorld ? worldPrefix.length() : PREFIX.length());
            if (!number.matches("[0-9]+")) continue;
            long value;
            try {
                value = Long.parseLong(number);
            } catch (NumberFormatException ignored) {
                continue;
            }
            if (matchesWorld) specific = morePermissive(specific, value);
            else general = morePermissive(general, value);
        }
        return specific >= 0 ? specific : general >= 0 ? general : fallback;
    }

    private static long morePermissive(long previous, long next) {
        if (previous == 0 || next == 0) return 0;
        return Math.max(previous, next);
    }
}
