package me.SuperRonanCraft.BetterRTPAddons;

import me.SuperRonanCraft.BetterRTP.BetterRTP;
import me.SuperRonanCraft.BetterRTP.player.commands.RTPCommand;
import me.SuperRonanCraft.BetterRTP.references.helpers.HelperRTP_Command;
import me.SuperRonanCraft.BetterRTPAddons.addons.commands.AddonCommands;
import me.SuperRonanCraft.BetterRTPAddons.addons.actionbar.AddonActionBar;
import me.SuperRonanCraft.BetterRTPAddons.addons.extraEffects.AddonExtraEffects;
import me.SuperRonanCraft.BetterRTPAddons.addons.flashback.AddonFlashback;
import me.SuperRonanCraft.BetterRTPAddons.addons.floorRipple.AddonFloorRipple;
import me.SuperRonanCraft.BetterRTPAddons.addons.logger.AddonLogger;
import me.SuperRonanCraft.BetterRTPAddons.addons.magicStick.AddonMagicStick;
import me.SuperRonanCraft.BetterRTPAddons.addons.parties.AddonParty;
import me.SuperRonanCraft.BetterRTPAddons.addons.portals.AddonPortals;
import me.SuperRonanCraft.BetterRTPAddons.addons.rtpmenu.AddonRTPMenu;

import java.util.ArrayList;
import java.util.List;

public class AddonsHandler {

    public List<Addons> addons = new ArrayList<>();
    AddonsCommand cmd = new AddonsCommand();

    public void load() {
        unload();
        //int addonCount = 0;
        for (Addons addon : Addons.values())
            if (addon.isEnabled()) {
                addon.load();
                addons.add(addon);
                //addonCount++;
            }
        //Main.getInstance().getLogger().log(Level.INFO, addonCount + "/" + Addons.values().length + " addons were enabled!");
        if (!BetterRTP.getInstance().getCmd().commands.contains(cmd))
            HelperRTP_Command.registerCommand(cmd, false);
    }

    public void unload() {
        try {
            for (Addons addon : addons)
                addon.disable();
        } finally {
            addons.clear();
            // Core retains these command objects after this plugin's classloader closes.
            BetterRTP core = BetterRTP.getInstance();
            if (core != null && core.getCmd() != null)
                core.getCmd().commands.removeIf(command ->
                        command.getClass().getClassLoader() == getClass().getClassLoader());
        }
    }

    public enum Addons {
        LOGGER(new AddonLogger()),              //Does this thing work?
        FLASH_BACK(new AddonFlashback()),       //Never get lost adventuring
        PORTALS(new AddonPortals()),            //Fancy walk-in portals
        //INTERFACES(new AddonInterface())
        MAGICSTICK(new AddonMagicStick()),      //Handy teleport want
        EXTRAEFFECTS(new AddonExtraEffects()),  //New cosmetica!
        FLOOR_RIPPLE(new AddonFloorRipple()),  //Client-side floor animation
        ACTION_BAR(new AddonActionBar()),      //Optional teleport result action bars
        COMMANDS(new AddonCommands()),          //Commands on rtp events
        PARTY_RTP(new AddonParty()),            //Adds parties!
        RTP_MENU(new AddonRTPMenu()),           //Adds /rtp menu
        ;

        final Addon addon;

        Addons(Addon addon) {
            this.addon = addon;
        }

        public boolean isEnabled() {
            return addon.isEnabled();
        }

        void load() {
            addon.load();
            BetterRTP.debug("Addon " + this.name() + " has been enabled!");
        }

        void disable() {
            addon.unload();
        }

        RTPCommand getCmd() {
            return addon.getCmd();
        }
    }

}
