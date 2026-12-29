package me.SuperRonanCraft.BetterRTP.references.messages;

import me.SuperRonanCraft.BetterRTP.player.rtp.effects.RTPEffect_ActionBar;
import me.SuperRonanCraft.BetterRTP.player.rtp.effects.RTPEffect_ActionBar.Category;
import org.bukkit.command.CommandSender;

import java.util.HashMap;
import java.util.List;
import java.util.function.BooleanSupplier;

public enum MessagesCore {

    SUCCESS_PAID("Success.Paid", Category.SUCCESS),
    SUCCESS_BYPASS("Success.Bypass", Category.SUCCESS),
    SUCCESS_LOADING("Success.Loading", Category.STATUS),
    SUCCESS_TELEPORT("Success.Teleport", Category.STATUS),
    FAILED_MOUNTED("Failed.Mounted", Category.ERROR),
    FAILED_NOTSAFE("Failed.NotSafe", Category.ERROR),
    FAILED_PRICE("Failed.Price", Category.ERROR),
    FAILED_HUNGER("Failed.Hunger", Category.ERROR),
    OTHER_NOTSAFE("Other.NotSafe", Category.ERROR),
    OTHER_SUCCESS("Other.Success", Category.SUCCESS),
    OTHER_BIOME("Other.Biome", Category.ERROR),
    NOTEXIST("NotExist"),
    RELOAD("Reload"),
    UPDATE("Update"),
    NOPERMISSION("NoPermission.Basic"),
    NOPERMISSION_WORLD("NoPermission.World", Category.ERROR),
    DISABLED_WORLD("DisabledWorld"),
    COOLDOWN("Cooldown", Category.COOLDOWN),
    LIMIT("Limit", Category.COOLDOWN),
    LOCKED("Locked", Category.ERROR),
    INVALID("Invalid"),
    INVALID_PLAYER_OPTIONS("InvalidPlayerOptions", Category.ERROR),
    NOTONLINE("NotOnline"),
    DELAY("Delay", Category.DELAY),
    SIGN("Sign"),
    MOVED("Moved", Category.ERROR),
    ALREADY("Already", Category.ERROR),
    TIMED_OUT("TimedOut", Category.ERROR),
    //EDIT
    EDIT_ERROR("Edit.Error"),
    EDIT_SET("Edit.Set"),
    EDIT_REMOVE("Edit.Remove"),
    ;

    final String section;
    private final Category category;

    MessagesCore(String section) {
        this(section, null);
    }

    MessagesCore(String section, Category category) {
        this.section = section;
        this.category = category;
    }

    private static final String pre = "Messages.";

    private String text() {
        return Message_RTP.getLang().getString(pre + section);
    }

    private void deliver(CommandSender recipient, String message, Object placeholders, boolean chatAllowed) {
        if (category == null) {
            if (chatAllowed) Message_RTP.sms(recipient, message, placeholders);
        } else
            RTPEffect_ActionBar.sendMessage(category, recipient, message, placeholders, chatAllowed);
    }

    public void send(CommandSender sendi) {
        deliver(sendi, text(), null, true);
    }

    public void sendReason(CommandSender sendi, String reason) {
        deliver(sendi, text().replace("%reason%", reason), null, true);
    }

    public void send(CommandSender sendi, Object placeholderInfo) {
        deliver(sendi, text(), placeholderInfo, true);
    }

    public void send(CommandSender sendi, List<Object> placeholderInfo) {
        deliver(sendi, text(), placeholderInfo, true);
    }

    /** Shared errors (permissions, offline player, world) are routed only for RTP commands. */
    public void sendError(CommandSender recipient, Object placeholders) {
        RTPEffect_ActionBar.sendMessage(Category.ERROR, recipient, text(), placeholders, true);
    }

    /** A title's SendMessage setting suppresses chat, not the independently selected action bar. */
    public void sendDisplayed(CommandSender recipient, Object placeholders, boolean chatAllowed) {
        deliver(recipient, text(), placeholders, chatAllowed);
    }

    public void sendDelayStart(CommandSender recipient, int seconds, boolean chatAllowed,
                               BooleanSupplier guard, Runnable displayed) {
        RTPEffect_ActionBar.sendDelayStart(recipient, text(), seconds, chatAllowed, guard, displayed);
    }

    public String get(CommandSender p, Object placeholderInfo) {
        return Message.placeholder(p, Message_RTP.getLang().getString(pre + section), placeholderInfo);
    }

    public void send(CommandSender sendi, HashMap<String, String> placeholder_values) {
        String msg = Message_RTP.getLang().getString(pre + section);
        for (String ph : placeholder_values.values())
            msg = msg.replace(ph, placeholder_values.get(ph));
        deliver(sendi, msg, null, true);
    }
}
