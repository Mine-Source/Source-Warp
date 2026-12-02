package dev.sourcewarp.tpa;

import dev.sourcewarp.core.PlayerData;
import dev.sourcewarp.core.SourceWarpPlugin;
import dev.sourcewarp.messages.Messages;
import dev.sourcewarp.teleport.TeleportAction;
import dev.sourcewarp.teleport.TeleportRequest;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * TPA / TPAHERE requests. State is purely in memory (requests are short-lived by design) and is cleaned on expiry,
 * on accept/deny/cancel and when either player disconnects, so nothing can leak or be accepted after expiry.
 */
public final class TpaService {
    public static final class Request {
        public final UUID from, to;
        public final String fromName, toName;
        public final boolean here;
        public final long expiresAt;
        BukkitTask expiry;

        Request(Player from, Player to, boolean here, long expiresAt) {
            this.from = from.getUniqueId(); this.to = to.getUniqueId();
            this.fromName = from.getName(); this.toName = to.getName();
            this.here = here; this.expiresAt = expiresAt;
        }
    }

    private final SourceWarpPlugin plugin;
    /** receiver -> (sender -> request), insertion ordered */
    private final Map<UUID, Map<UUID, Request>> incoming = new HashMap<>();
    /** sender -> request (one outgoing request per sender) */
    private final Map<UUID, Request> outgoing = new HashMap<>();
    /** "sender>target" -> timestamp of the last request, for the per-target cooldown */
    private final Map<String, Long> lastSent = new HashMap<>();

    public TpaService(SourceWarpPlugin plugin) { this.plugin = plugin; }

    public List<Request> incomingFor(Player p) {
        Map<UUID, Request> m = incoming.get(p.getUniqueId());
        return m == null ? List.of() : new ArrayList<>(m.values());
    }

    public int pendingCount(Player p) {
        Map<UUID, Request> m = incoming.get(p.getUniqueId());
        return m == null ? 0 : m.size();
    }

    public Request outgoingOf(Player p) { return outgoing.get(p.getUniqueId()); }

    // ------------------------------------------------------------------- send

    public void send(Player from, Player to, boolean here) {
        var notifier = plugin.notifier();
        if (!from.hasPermission("sourcewarp.tpa.use")) { notifier.error(from, "general.no-permission"); return; }
        if (from.equals(to)) { notifier.error(from, "tpa.self"); return; }
        PlayerData target = plugin.players().get(to.getUniqueId());
        PlayerData sender = plugin.players().get(from.getUniqueId());
        boolean bypass = from.hasPermission("sourcewarp.tpa.bypass");
        if (!bypass && (!target.tpEnabled || target.ignored.contains(from.getUniqueId()))) {
            // Same message for "disabled" and "ignored" so blocked players cannot tell the difference.
            notifier.error(from, "tpa.target-disabled", "player", to.getName());
            return;
        }
        if (sender.ignored.contains(to.getUniqueId())) { notifier.error(from, "tpa.you-ignore", "player", to.getName()); return; }
        if (!plugin.config().teleport().bool("tpa.cross-world") && !from.getWorld().equals(to.getWorld())) {
            notifier.error(from, "tpa.cross-world-denied");
            return;
        }
        Request existing = outgoing.get(from.getUniqueId());
        if (existing != null) { notifier.error(from, "tpa.already-sent", "player", existing.toName); return; }
        long now = System.currentTimeMillis();
        String key = from.getUniqueId() + ">" + to.getUniqueId();
        long cd = plugin.config().teleport().integer("tpa.per-target-cooldown-seconds", 0, 3600) * 1000L;
        Long last = lastSent.get(key);
        if (last != null && now - last < cd && !from.hasPermission("sourcewarp.bypass.cooldown")) {
            notifier.error(from, "tpa.spam", "time", dev.sourcewarp.util.Text.formatDuration((cd - (now - last) + 999) / 1000));
            return;
        }
        Map<UUID, Request> inbox = incoming.computeIfAbsent(to.getUniqueId(), k -> new LinkedHashMap<>());
        if (inbox.size() >= plugin.config().teleport().integer("tpa.max-incoming", 1, 100)) {
            notifier.error(from, "tpa.target-full", "player", to.getName());
            return;
        }
        int seconds = plugin.config().teleport().integer("tpa.expire-seconds", 5, 3600);
        Request r = new Request(from, to, here, now + seconds * 1000L);
        inbox.put(from.getUniqueId(), r);
        outgoing.put(from.getUniqueId(), r);
        lastSent.put(key, now);
        r.expiry = Bukkit.getScheduler().runTaskLater(plugin, () -> expire(r), seconds * 20L);

        notifier.success(from, "tpa.sent", "player", to.getName(), "seconds", String.valueOf(seconds));
        String msgKey = here ? "tpa.received-here" : "tpa.received";
        plugin.messages().send(to, msgKey, "player", from.getName(), "player_safe", from.getName(), "seconds", String.valueOf(seconds));
        plugin.notifier().sounds().play(to, "tpa-received");
    }

    // ----------------------------------------------------------------- remove

    private void remove(Request r) {
        if (r.expiry != null) { r.expiry.cancel(); r.expiry = null; }
        Map<UUID, Request> inbox = incoming.get(r.to);
        if (inbox != null) {
            inbox.remove(r.from, r);
            if (inbox.isEmpty()) incoming.remove(r.to);
        }
        outgoing.remove(r.from, r);
    }

    private void expire(Request r) {
        r.expiry = null;
        remove(r);
        Player from = Bukkit.getPlayer(r.from);
        Player to = Bukkit.getPlayer(r.to);
        if (from != null) plugin.messages().send(from, "tpa.expired-sender", "player", r.toName);
        if (to != null) plugin.messages().send(to, "tpa.expired-receiver", "player", r.fromName);
    }

    // ----------------------------------------------------------------- respond

    private Request pick(Player receiver, String senderName) {
        Map<UUID, Request> inbox = incoming.get(receiver.getUniqueId());
        if (inbox == null || inbox.isEmpty()) return null;
        if (senderName == null || senderName.isBlank()) {
            Request latest = null;
            for (Request r : inbox.values()) latest = r; // most recent
            return latest;
        }
        for (Request r : inbox.values()) if (r.fromName.equalsIgnoreCase(senderName)) return r;
        return null;
    }

    public void accept(Player receiver, String senderName) {
        Request r = pick(receiver, senderName);
        if (r == null) { plugin.notifier().error(receiver, "tpa.none"); return; }
        if (System.currentTimeMillis() > r.expiresAt) { expire(r); plugin.notifier().error(receiver, "tpa.none"); return; }
        Player from = Bukkit.getPlayer(r.from);
        if (from == null || !from.isOnline()) { remove(r); plugin.notifier().error(receiver, "tpa.sender-offline"); return; }
        if (!plugin.config().teleport().bool("tpa.cross-world") && !from.getWorld().equals(receiver.getWorld())) {
            remove(r);
            plugin.notifier().error(receiver, "tpa.cross-world-denied");
            return;
        }
        if (plugin.teleport().hasPending(r.here ? receiver : from)) {
            plugin.notifier().error(receiver, "tpa.busy", "player", from.getName());
            return;
        }
        remove(r); // consumed: an accepted request can never be used twice
        Player mover = r.here ? receiver : from;
        Player dest = r.here ? from : receiver;
        UUID destId = dest.getUniqueId();
        plugin.messages().send(receiver, "tpa.accepted-receiver", "player", from.getName());
        plugin.messages().send(from, "tpa.accepted-sender", "player", receiver.getName());
        plugin.teleport().start(TeleportRequest.of(mover, TeleportAction.TPA)
                .name(dest.getName())
                .skipSafety(plugin.config().teleport().bool("tpa.allow-unsafe-target"))
                .to(() -> {
                    Player d = Bukkit.getPlayer(destId);
                    return d == null ? null : d.getLocation();
                })
                .price(plugin.config().teleport().number("tpa.cost", 0, 1e12), null, 0, "TPA", dest.getName()));
    }

    public void deny(Player receiver, String senderName) {
        Request r = pick(receiver, senderName);
        if (r == null) { plugin.notifier().error(receiver, "tpa.none"); return; }
        remove(r);
        plugin.notifier().success(receiver, "tpa.denied-receiver", "player", r.fromName);
        Player from = Bukkit.getPlayer(r.from);
        if (from != null) plugin.messages().send(from, "tpa.denied-sender", "player", receiver.getName());
    }

    public void denyAll(Player receiver) {
        for (Request r : incomingFor(receiver)) deny(receiver, r.fromName);
    }

    public void cancel(Player sender) {
        Request r = outgoing.get(sender.getUniqueId());
        if (r == null) { plugin.notifier().error(sender, "tpa.no-outgoing"); return; }
        remove(r);
        plugin.notifier().success(sender, "tpa.cancelled", "player", r.toName);
        Player to = Bukkit.getPlayer(r.to);
        if (to != null) plugin.messages().send(to, "tpa.cancelled-receiver", "player", sender.getName());
    }

    // ------------------------------------------------------- toggle / ignore

    public void toggle(Player p) {
        PlayerData d = plugin.players().get(p.getUniqueId());
        d.tpEnabled = !d.tpEnabled;
        plugin.storage().players.saveSettings(p.getUniqueId(), p.getName(), d.language, d.tpEnabled);
        plugin.notifier().success(p, d.tpEnabled ? "tpa.toggle-on" : "tpa.toggle-off");
    }

    public void ignore(Player p, UUID target, String targetName, boolean ignore) {
        PlayerData d = plugin.players().get(p.getUniqueId());
        if (ignore) d.ignored.add(target); else d.ignored.remove(target);
        plugin.storage().players.setIgnored(p.getUniqueId(), target, ignore);
        // drop pending requests of that player
        if (ignore) {
            Map<UUID, Request> inbox = incoming.get(p.getUniqueId());
            if (inbox != null && inbox.get(target) != null) remove(inbox.get(target));
        }
        plugin.notifier().success(p, ignore ? "tpa.ignored" : "tpa.unignored", "player", targetName);
    }

    // ------------------------------------------------------------- lifecycle

    /** Removes every request involving a player (quit). */
    public void onQuit(UUID id) {
        Request out = outgoing.get(id);
        if (out != null) remove(out);
        Map<UUID, Request> inbox = incoming.get(id);
        if (inbox != null) for (Request r : new ArrayList<>(inbox.values())) {
            remove(r);
            Player from = Bukkit.getPlayer(r.from);
            if (from != null) plugin.messages().send(from, "tpa.target-left", "player", r.toName);
        }
        lastSent.keySet().removeIf(k -> k.startsWith(id + ">"));
    }

    public void clearAll() {
        for (Request r : new ArrayList<>(outgoing.values())) remove(r);
        incoming.clear();
        outgoing.clear();
        lastSent.clear();
    }

    public int totalPending() { return outgoing.size(); }
}
