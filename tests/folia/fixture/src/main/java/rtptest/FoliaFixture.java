package rtptest;

import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;

/** Test-only permissions, applied on the joining player's owning thread. */
public final class FoliaFixture extends JavaPlugin implements Listener {
    @Override public void onEnable() {
        getServer().getPluginManager().registerEvents(this, this);
    }
    @EventHandler public void onJoin(PlayerJoinEvent event) {
        event.getPlayer().addAttachment(this, "betterrtp.world.world", true);
    }
}
