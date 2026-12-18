package me.SuperRonanCraft.BetterRTPAddons.addons.parties;

import lombok.Getter;
import me.SuperRonanCraft.BetterRTP.BetterRTP;
import me.SuperRonanCraft.BetterRTP.player.rtp.RTPOperationTracker;
import me.SuperRonanCraft.BetterRTP.player.rtp.RTPSetupInformation;
import me.SuperRonanCraft.BetterRTP.player.rtp.RTP_ERROR_REQUEST_REASON;
import me.SuperRonanCraft.BetterRTP.player.rtp.RTP_PlayerInfo;
import me.SuperRonanCraft.BetterRTP.player.rtp.RTP_TYPE;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_TeleportPostEvent;
import me.SuperRonanCraft.BetterRTP.references.helpers.HelperRTP;
import me.SuperRonanCraft.BetterRTP.references.helpers.HelperRTP_Check;
import me.SuperRonanCraft.BetterRTP.references.messages.Message;
import me.SuperRonanCraft.BetterRTP.references.messages.Message_RTP;
import me.SuperRonanCraft.BetterRTP.references.rtpinfo.worlds.WorldPlayer;
import me.SuperRonanCraft.BetterRTP.versions.AsyncHandler;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;
import java.util.logging.Level;

public class PartyData {

    @Getter private final Player leader;
    @Getter private final HashMap<Player, Boolean> members = new HashMap<>();
    @Getter private final List<Player> invited = new ArrayList<>();

    public PartyData(Player leader) {
        this.leader = leader;
    }

    public boolean add(Player p) {
        if (!members.containsKey(p)) {
            members.put(p, false);
            return true;
        }
        return false;
    }

    public boolean invite(Player p) {
        if (!invited.contains(p) && !members.containsKey(p)) {
            invited.add(p);
            return true;
        }
        return false;
    }

    public boolean remove(Player p) {
        return members.remove(p) != null;
    }

    public boolean contains(Player p) {
        return leader.equals(p) || members.containsKey(p);
    }

    public boolean isLeader(Player p) {
        return this.leader.equals(p);
    }

    public boolean allReady() {
        return !members.containsValue(false);
    }

    public boolean readyUp(Player p) {
        if (members.containsKey(p) && !members.get(p)) {
            members.put(p, true);
            return true;
        }
        return false;
    }

    public void clear() {
        members.replaceAll((p, v) -> false);
    }

    public String getNotReady() {
        List<Player> notReady = new ArrayList<>();
        members.forEach((p, ready) -> {
            if (!ready) notReady.add(p);
        });
        StringBuilder notReady_str = new StringBuilder("[");
        notReady.forEach(p -> notReady_str.append(p.getName()));
        notReady_str.append("]");
        return notReady_str.toString();
    }

    public void tpAll(RTP_TeleportPostEvent e) {
        Location destination = e.getLocation().clone();
        RTP_TYPE type = e.getType();
        for (Player member : new ArrayList<>(members.keySet())) {
            if (member.equals(leader)) continue;
            AsyncHandler.syncAtEntity(member, () -> teleportMember(member, destination.clone(), type), () -> {});
        }
    }

    private void teleportMember(Player player, Location destination, RTP_TYPE type) {
        if (!player.isOnline()) return;
        BetterRTP plugin = BetterRTP.getInstance();
        World world = destination.getWorld();
        if (world == null) return;

        // Followers use their own effective restrictions at the leader's actual destination.
        // Keep the existing forced-party behavior: do not charge followers money or hunger.
        RTP_PlayerInfo info = new RTP_PlayerInfo();
        info.setApplyDelay(false);
        info.setTakeMoney(false);
        info.setTakeHunger(false);
        WorldPlayer memberWorld = HelperRTP.getPlayerWorld(new RTPSetupInformation(
                world, player, player, true, null, type, null, info));
        memberWorld.setPrice(0);
        RTP_ERROR_REQUEST_REASON reason = HelperRTP_Check.canRTP(player, leader, memberWorld, info);
        if (reason != null) {
            String message = HelperRTP.getFailureMessage(player, memberWorld, reason);
            if (!message.isEmpty())
                player.sendMessage(Message.placeholder(player, Message_RTP.getPrefix() + message, memberWorld));
            return;
        }

        boolean recordCooldown = HelperRTP_Check.applyCooldown(player);
        boolean recordLimit = HelperRTP_Check.applyLimit(player);
        UUID uuid = player.getUniqueId();
        Location oldLocation = player.getLocation();
        RTPOperationTracker.Operation operation = plugin.getRTP().getOperations().start(uuid, player);
        if (operation == null) return;

        try {
            AsyncHandler.teleportAsync(player, destination).whenComplete((success, error) -> {
                if (error != null || !Boolean.TRUE.equals(success)) {
                    operation.finish();
                    if (error != null) logFailure(uuid, error);
                    return;
                }
                // Like Core, persist a confirmed successful teleport even if the session has retired.
                if (recordCooldown || recordLimit) {
                    try {
                        plugin.getCooldowns().recordSuccessful(uuid, world, recordCooldown, recordLimit);
                    } catch (RuntimeException ex) {
                        logFailure(uuid, ex);
                    }
                }
                try {
                    AsyncHandler.syncAtEntity(player, () -> {
                        try {
                            if (operation.isActive() && player.isOnline())
                                plugin.getRTP().getTeleport().afterTeleport(player, destination, memberWorld, 0, oldLocation, type);
                        } finally {
                            operation.finish();
                        }
                    }, operation::finish);
                } catch (RuntimeException ex) {
                    operation.finish();
                    logFailure(uuid, ex);
                }
            });
        } catch (RuntimeException ex) {
            operation.finish();
            logFailure(uuid, ex);
        }
    }

    private void logFailure(UUID player, Throwable error) {
        BetterRTP.getInstance().getLogger().log(Level.WARNING, "Party RTP failed for " + player, error);
    }

    public boolean isMember(Player member) {
        return this.members.containsKey(member);
    }
}
