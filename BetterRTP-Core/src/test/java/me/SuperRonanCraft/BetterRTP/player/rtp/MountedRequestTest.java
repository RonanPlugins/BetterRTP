package me.SuperRonanCraft.BetterRTP.player.rtp;

import me.SuperRonanCraft.BetterRTP.references.helpers.HelperRTP_Check;
import org.bukkit.entity.Player;
import org.junit.Test;

import java.lang.reflect.Proxy;

import static org.junit.Assert.*;

public class MountedRequestTest {
    private Player player(boolean mounted, boolean vehicle) {
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{Player.class},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "isInsideVehicle": return mounted;
                        case "getVehicle": return vehicle ? proxy : null;
                        default: throw new AssertionError("Unexpected check: " + method);
                    }
                });
    }

    @Test public void eitherMountSignalRejectsBeforeCheckingWorldOrCooldown() {
        Player sender = player(false, false);
        for (Player target : new Player[]{player(true, true), player(true, false), player(false, true)}) {
            assertEquals(RTP_ERROR_REQUEST_REASON.MOUNTED, HelperRTP_Check.canRTP(target, target, null, null));
            assertEquals(RTP_ERROR_REQUEST_REASON.MOUNTED, HelperRTP_Check.canRTP(target, sender, null, null));
        }
        assertFalse(HelperRTP_Check.isMounted(sender));
    }
}
