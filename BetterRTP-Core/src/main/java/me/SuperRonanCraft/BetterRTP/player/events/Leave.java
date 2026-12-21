package me.SuperRonanCraft.BetterRTP.player.events;

import me.SuperRonanCraft.BetterRTP.references.player.HelperPlayer;
import me.SuperRonanCraft.BetterRTP.BetterRTP;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTPEvent;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_CancelledEvent;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerQuitEvent;

class Leave {

    static void event(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        try {
            if (BetterRTP.getInstance().getRTP().getOperations().cancelIfActive(p.getUniqueId(), p))
                RTPEvent.notifyPlayer(p, new RTP_CancelledEvent(p, RTP_CancelledEvent.Reason.DISCONNECTED));
        } finally {
            HelperPlayer.unload(p);
        }
    }
}

