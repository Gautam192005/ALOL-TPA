package me.lite.tpaplugin;

import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;

public class PlayerDeathListener implements Listener {

    private final HomeManager homeManager;

    public PlayerDeathListener(HomeManager homeManager) {
        this.homeManager = homeManager;
    }

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent event) {
        // Save exactly where the player died so /back works after rejoin/restart
        homeManager.saveDeathLocation(
                event.getEntity(),
                event.getEntity().getLocation()
        );
    }
}
