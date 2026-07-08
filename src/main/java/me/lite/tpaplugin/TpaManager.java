package me.lite.tpaplugin;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Tracks pending /tpa and /tpahere requests and auto-expires them after 60 seconds.
 *
 * TPA      → requester teleports TO target   (player1 /tpa player2      → player1 goes to player2)
 * TPAHERE  → target teleports TO requester   (player1 /tpahere player2  → player2 comes to player1)
 *
 * Both use the same /tpaccept and /tpacancel flow.
 */
public class TpaManager {

    // ── Request type ─────────────────────────────────────────────────
    public enum RequestType { TPA, TPAHERE }

    /** Holds everything about one pending request. */
    private static class TpaRequest {
        final UUID requesterId;
        final UUID targetId;
        final RequestType type;

        TpaRequest(UUID requesterId, UUID targetId, RequestType type) {
            this.requesterId = requesterId;
            this.targetId    = targetId;
            this.type        = type;
        }
    }

    // ── State ─────────────────────────────────────────────────────────
    private static final long EXPIRE_TICKS = 20L * 60; // 60 seconds

    private final tpaplugin plugin;

    /** targetId → pending request directed at that player */
    private final Map<UUID, TpaRequest> pendingRequests = new HashMap<>();
    /** targetId → scheduled expiry task */
    private final Map<UUID, BukkitTask> expiryTasks     = new HashMap<>();

    public TpaManager(tpaplugin plugin) {
        this.plugin = plugin;
    }

    // ── Public API ────────────────────────────────────────────────────

    /** /tpa — player1 wants to teleport TO player2 */
    public void sendTpa(Player requester, Player target) {
        sendRequest(requester, target, RequestType.TPA);
    }

    /** /tpahere — player1 wants player2 to teleport TO player1 */
    public void sendTpaHere(Player requester, Player target) {
        sendRequest(requester, target, RequestType.TPAHERE);
    }

    public void acceptRequest(Player target) {
        UUID targetId = target.getUniqueId();
        TpaRequest req = pendingRequests.remove(targetId);
        cancelExpiryTask(targetId);

        if (req == null) {
            target.sendMessage("§cYou have no pending teleport requests.");
            return;
        }

        Player requester = Bukkit.getPlayer(req.requesterId);
        if (requester == null || !requester.isOnline()) {
            target.sendMessage("§cThat player is no longer online.");
            return;
        }

        if (req.type == RequestType.TPA) {
            // /tpa  → requester teleports to target
            requester.teleport(target);
            requester.sendMessage("§aYour request was accepted! Teleporting to §e" + target.getName() + "§a.");
            target.sendMessage("§aYou accepted §e" + requester.getName() + "§a's teleport request.");
        } else {
            // /tpahere → target teleports to requester
            target.teleport(requester);
            target.sendMessage("§aRequest accepted! Teleporting to §e" + requester.getName() + "§a.");
            requester.sendMessage("§e" + target.getName() + " §aaccepted your request and is on the way!");
        }
    }

    /**
     * Cancels a request. Works for both the target (declining) and the
     * requester (withdrawing their own outgoing request).
     */
    public void cancelRequest(Player player) {
        UUID playerId = player.getUniqueId();

        // Case 1: player is the target of a pending request
        if (pendingRequests.containsKey(playerId)) {
            TpaRequest req = pendingRequests.remove(playerId);
            cancelExpiryTask(playerId);

            Player requester = Bukkit.getPlayer(req.requesterId);
            if (requester != null && requester.isOnline()) {
                requester.sendMessage("§c" + player.getName() + " declined your teleport request.");
            }
            player.sendMessage("§aYou declined the teleport request.");
            return;
        }

        // Case 2: player is the requester withdrawing their outgoing request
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

    // ── Internal helpers ──────────────────────────────────────────────

    private void sendRequest(Player requester, Player target, RequestType type) {
        UUID targetId    = target.getUniqueId();
        UUID requesterId = requester.getUniqueId();

        cancelExpiryTask(targetId);
        pendingRequests.put(targetId, new TpaRequest(requesterId, targetId, type));

        // Tailored messages for each request type
        if (type == RequestType.TPA) {
            requester.sendMessage("§aTeleport request sent to §e" + target.getName()
                    + "§a. They have §e60 seconds §ato respond.");
            target.sendMessage("§e" + requester.getName() + " §awants to teleport §eto you§a.");
        } else {
            requester.sendMessage("§aTeleport-here request sent to §e" + target.getName()
                    + "§a. They have §e60 seconds §ato respond.");
            target.sendMessage("§e" + requester.getName() + " §awants you to §atelept to them§a.");
        }
        target.sendMessage("§7Type §a/tpaccept §7to accept or §c/tpacancel §7to decline.");

        // Schedule auto-expiry
        BukkitTask task = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            TpaRequest pending = pendingRequests.get(targetId);
            if (pending != null && pending.requesterId.equals(requesterId)) {
                pendingRequests.remove(targetId);
                expiryTasks.remove(targetId);

                Player r = Bukkit.getPlayer(requesterId);
                Player t = Bukkit.getPlayer(targetId);

                if (r != null) r.sendMessage("§cYour teleport request to "
                        + (t != null ? t.getName() : "the player") + " has expired.");
                if (t != null) t.sendMessage("§cThe teleport request from "
                        + (r != null ? r.getName() : "the player") + " has expired.");
            }
        }, EXPIRE_TICKS);

        expiryTasks.put(targetId, task);
    }

    private UUID findTargetForRequester(UUID requesterId) {
        for (Map.Entry<UUID, TpaRequest> entry : pendingRequests.entrySet()) {
            if (entry.getValue().requesterId.equals(requesterId)) {
                return entry.getKey();
            }
        }
        return null;
    }

    private void cancelExpiryTask(UUID targetId) {
        BukkitTask task = expiryTasks.remove(targetId);
        if (task != null) task.cancel();
    }
}