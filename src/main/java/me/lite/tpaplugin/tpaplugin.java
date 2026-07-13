package me.lite.tpaplugin;

import me.lite.tpaplugin.commands.*;
import org.bukkit.plugin.java.JavaPlugin;

public final class tpaplugin extends JavaPlugin {

    private TpaManager  tpaManager;
    private HomeManager homeManager;

    @Override
    public void onEnable() {
        // Copies config.yml from the jar to plugins/tpaplugin/ if it doesn't exist yet
        saveDefaultConfig();

        // ── Managers ──────────────────────────────────────────────────
        tpaManager  = new TpaManager(this);
        homeManager = new HomeManager(this);

        // ── TPA Commands ──────────────────────────────────────────────
        getCommand("tpa").setExecutor(new TpaCommand(tpaManager));
        getCommand("tpahere").setExecutor(new Tpaherecommand(tpaManager));
        getCommand("tpaccept").setExecutor(new TpaAcceptCommand(tpaManager));
        getCommand("tpacancel").setExecutor(new TpaCancelCommand(tpaManager));

        // ── Home Commands ─────────────────────────────────────────────
        getCommand("sethome").setExecutor(new SetHomeCommand(homeManager));
        getCommand("home").setExecutor(new HomeCommand(homeManager));
        getCommand("back").setExecutor(new BackCommand(homeManager));

        // ── Listeners ─────────────────────────────────────────────────
        getServer().getPluginManager().registerEvents(
                new PlayerDeathListener(homeManager), this);

        getLogger().info("tpaplugin enabled successfully!");
    }

    @Override
    public void onDisable() {
        // Plugin shutdown logic
    }
}