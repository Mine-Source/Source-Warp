package dev.sourcewarp.warps;

import dev.sourcewarp.core.SourceWarpPlugin;
import dev.sourcewarp.economy.EconomyService;
import dev.sourcewarp.model.ServerWarp;
import dev.sourcewarp.teleport.SafetyChecker;
import dev.sourcewarp.teleport.TeleportAction;
import dev.sourcewarp.teleport.TeleportRequest;
import dev.sourcewarp.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/** Official (staff-managed) warps. The whole set is small, so it is cached in memory. */
public final class ServerWarpService {
    public static final List<String> EDIT_PROPERTIES = List.of("displayname", "description", "icon", "category", "cost",
            "permission", "visibility", "featured", "cooldown", "maxuses", "relocate", "insecure");

    private final SourceWarpPlugin plugin;
    private final Map<String, ServerWarp> warps = new TreeMap<>();

    public ServerWarpService(SourceWarpPlugin plugin) { this.plugin = plugin; }

    public void loadBlocking() {
        warps.clear();
        for (ServerWarp w : plugin.storage().serverWarps.loadAll().join()) warps.put(w.name, w);
        plugin.getLogger().info("Loaded " + warps.size() + " server warps.");
    }

    public ServerWarp get(String name) { return name == null ? null : warps.get(Text.key(name)); }
    public List<ServerWarp> all() { return new ArrayList<>(warps.values()); }
    public int count() { return warps.size(); }

    public boolean isFavorite(Player p, ServerWarp w) {
        var d = plugin.players().getIfLoaded(p.getUniqueId());
        return d != null && d.serverFavorites.contains(w.name);
    }

    public void toggleFavorite(Player p, ServerWarp w) {
        var d = plugin.players().get(p.getUniqueId());
        boolean now = d.serverFavorites.add(w.name);
        if (!now) d.serverFavorites.remove(w.name);
        plugin.storage().serverWarps.setFavorite(p.getUniqueId(), w.name, now);
        plugin.notifier().notify(p, "favorite", now ? "warp.favorite-added" : "warp.favorite-removed", dev.sourcewarp.messages.Messages.vars("name", w.name));
    }

    public boolean canUse(Player p, ServerWarp w) {
        if (p.hasPermission("sourcewarp.admin")) return true;
        if (!p.hasPermission("sourcewarp.warp.use")) return false;
        return switch (w.visibility) {
            case PUBLIC -> w.permission.isBlank() || p.hasPermission(w.permission);
            case RESTRICTED -> !w.permission.isBlank() && p.hasPermission(w.permission);
            case PRIVATE -> p.hasPermission("sourcewarp.warp." + w.name);
        };
    }

    /** Warps shown to this player: PRIVATE and unreachable RESTRICTED ones are hidden, except for staff. */
    public List<ServerWarp> visibleTo(Player p) {
        List<ServerWarp> out = new ArrayList<>();
        for (ServerWarp w : warps.values()) if (canUse(p, w) || w.visibility == ServerWarp.Visibility.RESTRICTED && p.hasPermission("sourcewarp.warp.use")) out.add(w);
        return out;
    }

    // ------------------------------------------------------------------ admin

    public void create(Player p, String rawName) {
        if (!p.hasPermission("sourcewarp.warp.create")) { plugin.notifier().error(p, "general.no-permission"); return; }
        String name = Text.key(rawName);
        if (!name.matches("[a-z0-9_\\-]{2,32}")) { plugin.notifier().error(p, "warp.name-invalid"); return; }
        if (warps.containsKey(name)) { plugin.notifier().error(p, "warp.exists", "name", name); return; }
        ServerWarp w = new ServerWarp();
        w.name = name;
        w.displayName = name;
        w.location = SafetyChecker.toData(p.getLocation());
        w.createdAt = System.currentTimeMillis();
        plugin.storage().serverWarps.save(w).whenComplete((v, ex) -> plugin.sync(() -> {
            if (ex != null) { plugin.notifier().error(p, "warp.save-failed"); return; }
            warps.put(w.name, w);
            plugin.audit(p, "WARP_CREATE", w.name);
            plugin.notifier().success(p, "warp.created", "name", w.name);
        }));
    }

    public void delete(Player p, String name) {
        ServerWarp w = get(name);
        if (w == null) { plugin.notifier().error(p, "warp.not-found", "name", name); return; }
        if (!p.hasPermission("sourcewarp.warp.delete")) { plugin.notifier().error(p, "general.no-permission"); return; }
        plugin.storage().serverWarps.delete(w.name).whenComplete((v, ex) -> plugin.sync(() -> {
            if (ex != null) { plugin.notifier().error(p, "warp.save-failed"); return; }
            warps.remove(w.name);
            plugin.storage().serverWarps.clearFavorites(w.name);
            for (Player online : Bukkit.getOnlinePlayers()) {
                var d = plugin.players().getIfLoaded(online.getUniqueId());
                if (d != null) d.serverFavorites.remove(w.name);
            }
            plugin.audit(p, "WARP_DELETE", w.name);
            plugin.notifier().success(p, "warp.deleted", "name", w.name);
        }));
    }

    /** Edits one property. Returns false (after telling the player) when the value is invalid. */
    public boolean edit(Player p, String name, String property, String value) {
        ServerWarp src = get(name);
        if (src == null) { plugin.notifier().error(p, "warp.not-found", "name", name); return false; }
        if (!p.hasPermission("sourcewarp.warp.edit")) { plugin.notifier().error(p, "general.no-permission"); return false; }
        ServerWarp w = src.copy();
        String prop = property.toLowerCase(Locale.ROOT);
        String v = value == null ? "" : value.trim();
        switch (prop) {
            case "displayname" -> w.displayName = Text.sanitize(v, 48).isEmpty() ? w.name : Text.sanitize(v, 48);
            case "description" -> w.description = Text.sanitize(v, 120);
            case "icon" -> {
                Material m = Material.matchMaterial(v.toUpperCase(Locale.ROOT));
                if (m == null || !m.isItem() || m.isAir()) { plugin.notifier().error(p, "warp.invalid-value", "property", prop); return false; }
                w.icon = m.name();
            }
            case "category" -> w.category = Text.key(v);
            case "cost" -> {
                double d = Text.parseDouble(v, -1);
                if (d < 0 || !Double.isFinite(d) || d > 1e12) { plugin.notifier().error(p, "warp.invalid-value", "property", prop); return false; }
                w.cost = EconomyService.round2(d);
            }
            case "permission" -> w.permission = v.equalsIgnoreCase("none") ? "" : Text.sanitize(v, 80);
            case "visibility" -> {
                try { w.visibility = ServerWarp.Visibility.valueOf(v.toUpperCase(Locale.ROOT)); }
                catch (IllegalArgumentException e) { plugin.notifier().error(p, "warp.invalid-value", "property", prop); return false; }
            }
            case "featured" -> w.featured = Boolean.parseBoolean(v);
            case "insecure" -> w.insecure = Boolean.parseBoolean(v);
            case "cooldown" -> w.cooldownSeconds = Math.max(0, Math.min(86400, Text.parseInt(v, 0)));
            case "maxuses" -> w.maxUses = Math.max(0, Math.min(1_000_000, Text.parseInt(v, 0)));
            case "relocate" -> w.location = SafetyChecker.toData(p.getLocation());
            default -> { plugin.notifier().error(p, "warp.unknown-property", "property", prop); return false; }
        }
        plugin.storage().serverWarps.save(w).whenComplete((x, ex) -> plugin.sync(() -> {
            if (ex != null) { plugin.notifier().error(p, "warp.save-failed"); return; }
            warps.put(w.name, w);
            plugin.audit(p, "WARP_EDIT", w.name + " " + prop);
            plugin.notifier().success(p, "warp.edited", "name", w.name, "property", prop);
        }));
        return true;
    }

    // -------------------------------------------------------------------- use

    public void use(Player p, ServerWarp w) {
        if (!canUse(p, w)) { plugin.notifier().error(p, "warp.no-access"); return; }
        if (w.maxUses > 0 && !p.hasPermission("sourcewarp.bypass.limit")) {
            plugin.storage().serverWarps.usesOf(w.name, p.getUniqueId()).whenComplete((n, ex) -> plugin.sync(() -> {
                if (!p.isOnline()) return;
                if (ex == null && n != null && n >= w.maxUses) plugin.notifier().error(p, "warp.max-uses", "max", String.valueOf(w.maxUses));
                else go(p, w);
            }));
        } else {
            go(p, w);
        }
    }

    private void go(Player p, ServerWarp w) {
        String key = w.name;
        TeleportRequest r = TeleportRequest.of(p, TeleportAction.WARP)
                .name(w.displayName)
                .skipSafety(w.insecure)
                .to(() -> {
                    ServerWarp cur = warps.get(key);
                    if (cur == null) return null;
                    var world = Bukkit.getWorld(cur.location.world());
                    return world == null ? null : SafetyChecker.toLocation(cur.location, world);
                })
                .price(w.cost, null, 0, "WARP_TELEPORT", w.name)
                .onSuccess(l -> {
                    w.visits++;
                    plugin.storage().serverWarps.addVisit(w.name);
                    if (w.maxUses > 0) plugin.storage().serverWarps.incrementUses(w.name, p.getUniqueId());
                });
        if (w.cooldownSeconds > 0) r.cooldown("warp:" + w.name, w.cooldownSeconds);
        plugin.teleport().start(r);
    }
}
