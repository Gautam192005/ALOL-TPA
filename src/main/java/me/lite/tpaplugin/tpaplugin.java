package me.lite.tpaplugin;

import me.lite.tpaplugin.commands.TpaAcceptCommand;
import me.lite.tpaplugin.commands.TpaCancelCommand;
import me.lite.tpaplugin.commands.TpaCommand;
import org.bukkit.plugin.java.JavaPlugin;

public final class tpaplugin extends JavaPlugin {

    private TpaManager tpaManager;

    @Override
    public void onEnable() {
        tpaManager = new TpaManager(this);

        getCommand("tpa").setExecutor(new TpaCommand(tpaManager));
        getCommand("tpaccept").setExecutor(new TpaAcceptCommand(tpaManager));
        getCommand("tpacancel").setExecutor(new TpaCancelCommand(tpaManager));

        getLogger().info("tpaplugin enabled - TPA commands registered.");
    }

    @Override
    public void onDisable() {
        // Plugin shutdown logic
    }
}
