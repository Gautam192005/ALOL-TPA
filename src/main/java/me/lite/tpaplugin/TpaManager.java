package me.lite.tpaplugin;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Tracks pending /tpa requests (target -> requester) and auto-expires
 * them after 60 seconds if nobody accepts or cancels.
 */
public class TpaManager {

    private static final long EXPIRE_TICKS = 20L * 60; // 60 seconds

    private final tpaplugin plugin;
    private final Map<UUID, UUID> pendingRequests = new HashMap<>(); // targetId -> requesterId
    private final Map<UUID, BukkitTask> expiryTasks = new HashMap<>(); // targetId -> scheduled expiry task

    public TpaManager(tpaplugin plugin) {
        this.plugin = plugin;
    }

    public void sendRequest(Player requester, Player target) {
        UUID targetId = target.getUniqueId();
        UUID requesterId = requester.getUniqueId();

        cancelExpiryTask(targetId);
        pendingRequests.put(targetId, requesterId);

        requester.sendMessage("§aTeleport request sent to §e" + target.getName()
                + "§a. They have 60 seconds to respond.");
        target.sendMessage("§e" + requester.getName() + " §ahas requested to teleport to you.");
        target.sendMessage("§7Type §a/tpaccept §7to accept or §c/tpacancel §7to decline.");

        BukkitTask task = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            UUID stillPendingRequester = pendingRequests.get(targetId);
            if (stillPendingRequester != null && stillPendingRequester.equals(requesterId)) {
                pendingRequests.remove(targetId);
                expiryTasks.remove(targetId);

                Player r = Bukkit.getPlayer(requesterId);
                Player t = Bukkit.getPlayer(targetId);

                if (r != null) {
                    r.sendMessage("§cYour teleport request to "
                            + (t != null ? t.getName() : "the player") + " has expired.");
                }
                if (t != null) {
                    t.sendMessage("§cThe teleport request from "
                            + (r != null ? r.getName() : "the player") + " has expired.");
                }
            }
        }, EXPIRE_TICKS);

        expiryTasks.put(targetId, task);
    }

    public boolean hasPendingRequest(UUID targetId) {
        return pendingRequests.containsKey(targetId);
    }

    public void acceptRequest(Player target) {
        UUID targetId = target.getUniqueId();
        UUID requesterId = pendingRequests.remove(targetId);
        cancelExpiryTask(targetId);

        if (requesterId == null) {
            target.sendMessage("§cYou have no pending teleport requests.");
            return;
        }

        Player requester = Bukkit.getPlayer(requesterId);
        if (requester == null || !requester.isOnline()) {
            target.sendMessage("§cThat player is no longer online.");
            return;
        }

        requester.teleport(target);
        requester.sendMessage("§aYour request was accepted! Teleporting to §e" + target.getName() + "§a.");
        target.sendMessage("§aYou accepted §e" + requester.getName() + "§a's teleport request.");
    }

    /**
     * Cancels a request. Works whether the caller is the target (declining
     * an incoming request) or the requester (cancelling their own outgoing request).
     */
    public void cancelRequest(Player player) {
        UUID playerId = player.getUniqueId();

        // Case 1: player is the target of a pending request
        if (pendingRequests.containsKey(playerId)) {
            UUID requesterId = pendingRequests.remove(playerId);
            cancelExpiryTask(playerId);

            Player requester = Bukkit.getPlayer(requesterId);
            if (requester != null && requester.isOnline()) {
                requester.sendMessage("§cYour teleport request to " + player.getName() + " was declined.");
            }
            player.sendMessage("§aYou declined the teleport request.");
            return;
        }

        // Case 2: player is the requester of an outgoing request they want to cancel
        UUID matchingTargetId = findTargetForRequester(playerId);
        if (matchingTargetId != null) {
            pendingRequests.remove(matchingTargetId);
            cancelExpiryTask(matchingTargetId);

            Player target = Bukkit.getPlayer(matchingTargetId);
            if (target != null && target.isOnline()) {
                target.sendMessage("§c" + player.getName() + " cancelled their teleport request.");
            }
            player.sendMessage("§aYour teleport request has been cancelled.");
            return;
        }

        player.sendMessage("§cYou have no pending teleport requests.");
    }

    private UUID findTargetForRequester(UUID requesterId) {
        for (Map.Entry<UUID, UUID> entry : pendingRequests.entrySet()) {
            if (entry.getValue().equals(requesterId)) {
                return entry.getKey();
            }
        }
        return null;
    }

    private void cancelExpiryTask(UUID targetId) {
        BukkitTask task = expiryTasks.remove(targetId);
        if (task != null) {
            task.cancel();
        }
    }
}
