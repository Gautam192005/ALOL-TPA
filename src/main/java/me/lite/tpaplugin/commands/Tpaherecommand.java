package me.lite.tpaplugin.commands;

import me.lite.tpaplugin.TpaManager;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class Tpaherecommand implements CommandExecutor {

    private final TpaManager tpaManager;

    public Tpaherecommand(TpaManager tpaManager) {
        this.tpaManager = tpaManager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("Only players can use this command.");
            return true;
        }

        Player requester = (Player) sender;

        if (args.length != 1) {
            requester.sendMessage("§cUsage: /tpahere <player>");
            return true;
        }

        Player target = Bukkit.getPlayer(args[0]);

        if (target == null || !target.isOnline()) {
            requester.sendMessage("§cPlayer §e" + args[0] + " §cis not online.");
            return true;
        }

        if (target.equals(requester)) {
            requester.sendMessage("§cYou cannot send a teleport request to yourself.");
            return true;
        }

        tpaManager.sendTpaHere(requester, target);
        return true;
    }
}