package dev.sourcewarp.homes;

import dev.sourcewarp.core.PlayerData;
import dev.sourcewarp.core.SourceWarpPlugin;
import dev.sourcewarp.economy.EconomyService;
import dev.sourcewarp.model.Home;
import dev.sourcewarp.permissions.Perms;
import dev.sourcewarp.teleport.SafetyChecker;
import dev.sourcewarp.teleport.TeleportAction;
import dev.sourcewarp.teleport.TeleportRequest;
import dev.sourcewarp.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Personal homes. A player's homes live in {@link PlayerData#homes}, loaded asynchronously at login. */
public final class HomeService {
    private final SourceWarpPlugin plugin;
    private final java.util.Map<java.util.UUID, Integer> creating = new java.util.HashMap<>();

    public HomeService(SourceWarpPlugin plugin) { this.plugin = plugin; }

    public List<Home> homesOf(Player p) { return new ArrayList<>(plugin.players().get(p.getUniqueId()).homes); }

    public Home find(Player p, String name) {
        String k = Text.key(name);
        for (Home h : plugin.players().get(p.getUniqueId()).homes) if (Text.key(h.name).equals(k)) return h;
        return null;
    }

    public int limitFor(Player p) {
        if (p.hasPermission("sourcewarp.home.unlimited")) return Integer.MAX_VALUE;
        return Perms.limit(p, "sourcewarp.limit.homes.", plugin.config().main().integer("limits.homes-default", 0, 1000));
    }

    private double cost(Player p, String path) {
        if (p.hasPermission("sourcewarp.bypass.cost")) return 0;
        double base = plugin.config().teleport().number(path, 0, 1e12);
        return EconomyService.discounted(base, Perms.percent(p, plugin.config().economy().string("discount-permission-prefix")));
    }

    public String cleanName(String raw) { return Text.sanitize(raw, plugin.config().main().integer("limits.home-name-length", 2, 32)); }

    /** @return message key for an invalid name or null */
    public String validateName(Player p, String name, Home ignore) {
        if (name.length() < 1) return "home.name-invalid";
        if (!name.matches("[\\p{L}\\p{N}_\\-]+")) return "home.name-invalid";
        Home existing = find(p, name);
        if (existing != null && (ignore == null || existing.id != ignore.id)) return "home.exists";
        return null;
    }

    public void set(Player p, String rawName, Consumer<Home> done) {
        if (!p.hasPermission("sourcewarp.home.use")) { plugin.notifier().error(p, "general.no-permission"); return; }
        String name = cleanName(rawName.isBlank() ? "home" : rawName);
        PlayerData d = plugin.players().get(p.getUniqueId());
        String err = validateName(p, name, null);
        if (err != null) { plugin.notifier().error(p, err, "name", name); return; }
        if (d.homes.size() + creating.getOrDefault(p.getUniqueId(), 0) >= limitFor(p)) { plugin.notifier().error(p, "home.limit-reached", "limit", String.valueOf(limitFor(p))); return; }
        String world = p.getWorld().getName();
        if (plugin.config().teleport().strings("homes.denied-worlds").stream().anyMatch(w -> w.equalsIgnoreCase(world))) {
            plugin.notifier().error(p, "home.world-denied");
            return;
        }
        if (!plugin.integrations().canEnter(p, p.getLocation())) { plugin.notifier().error(p, "teleport.region-denied"); return; }

        double c = cost(p, "homes.set-cost");
        EconomyService.Charge charge = null;
        if (c > 0) {
            if (!plugin.economy().available()) { plugin.notifier().error(p, "economy.unavailable"); return; }
            EconomyService.Result r = plugin.economy().charge(p.getUniqueId(), null, c, 0, "HOME_SET", name);
            if (!r.ok()) {
                plugin.notifier().error(p, r.failure() == EconomyService.Failure.INSUFFICIENT ? "economy.insufficient" : "economy.failed",
                        "price", plugin.economy().format(c));
                return;
            }
            charge = r.charge();
        }
        final EconomyService.Charge settled = charge;
        Home h = new Home();
        h.ownerUuid = p.getUniqueId();
        h.name = name;
        h.location = SafetyChecker.toData(p.getLocation());
        h.createdAt = System.currentTimeMillis();
        creating.merge(p.getUniqueId(), 1, Integer::sum);
        plugin.storage().homes.insert(h).whenComplete((saved, ex) -> plugin.sync(() -> {
            creating.merge(p.getUniqueId(), -1, (a, b) -> a + b <= 0 ? null : a + b);
            if (ex != null || saved == null) {
                if (settled != null) settled.rollback();
                plugin.notifier().error(p, "home.save-failed");
                return;
            }
            if (settled != null) settled.commit();
            d.homes.add(saved);
            plugin.notifier().notify(p, "home-created", "home.created", "name", saved.name);
            if (done != null) done.accept(saved);
        }));
    }

    public void delete(Player p, Home h, Runnable done) {
        plugin.storage().homes.delete(h.id).whenComplete((v, ex) -> plugin.sync(() -> {
            if (ex != null) { plugin.notifier().error(p, "home.save-failed"); return; }
            plugin.players().get(p.getUniqueId()).homes.removeIf(x -> x.id == h.id);
            plugin.notifier().success(p, "home.deleted", "name", h.name);
            if (done != null) done.run();
        }));
    }

    private void update(Player p, Home h, Consumer<Home> mutation, String okKey, Runnable done) {
        Home copy = h.copy();
        mutation.accept(copy);
        plugin.storage().homes.update(copy).whenComplete((v, ex) -> plugin.sync(() -> {
            if (ex != null) { plugin.notifier().error(p, "home.save-failed"); return; }
            List<Home> list = plugin.players().get(p.getUniqueId()).homes;
            for (int i = 0; i < list.size(); i++) if (list.get(i).id == copy.id) { list.set(i, copy); break; }
            if (okKey != null) plugin.notifier().success(p, okKey, "name", copy.name);
            if (done != null) done.run();
        }));
    }

    public void rename(Player p, Home h, String raw, Runnable done) {
        String name = cleanName(raw);
        String err = validateName(p, name, h);
        if (err != null) { plugin.notifier().error(p, err, "name", name); return; }
        update(p, h, c -> c.name = name, "home.renamed", done);
    }

    public void describe(Player p, Home h, String raw, Runnable done) {
        String d = Text.sanitize(raw, plugin.config().main().integer("limits.description-length", 0, 200));
        update(p, h, c -> c.description = d, "home.described", done);
    }

    public void setIcon(Player p, Home h, Material m, Runnable done) {
        if (m == null || !m.isItem() || m.isAir()) { plugin.notifier().error(p, "pwarp.icon-invalid"); return; }
        update(p, h, c -> c.icon = m.name(), "home.icon-changed", done);
    }

    public void toggleFavorite(Player p, Home h, Runnable done) {
        update(p, h, c -> c.favorite = !c.favorite, null, done);
    }

    public void relocate(Player p, Home h, Runnable done) {
        String world = p.getWorld().getName();
        if (plugin.config().teleport().strings("homes.denied-worlds").stream().anyMatch(w -> w.equalsIgnoreCase(world))) {
            plugin.notifier().error(p, "home.world-denied");
            return;
        }
        var loc = SafetyChecker.toData(p.getLocation());
        update(p, h, c -> c.location = loc, "home.moved", done);
    }

    public void teleport(Player p, Home h) {
        if (!p.hasPermission("sourcewarp.home.use")) { plugin.notifier().error(p, "general.no-permission"); return; }
        long id = h.id;
        PlayerData d = plugin.players().get(p.getUniqueId());
        plugin.teleport().start(TeleportRequest.of(p, TeleportAction.HOME)
                .name(h.name)
                .to(() -> {
                    Home cur = null;
                    for (Home x : d.homes) if (x.id == id) { cur = x; break; }
                    if (cur == null) return null;
                    var world = Bukkit.getWorld(cur.location.world());
                    return world == null ? null : SafetyChecker.toLocation(cur.location, world);
                })
                .price(cost(p, "homes.teleport-cost"), null, 0, "HOME_TELEPORT", h.name)
                .discountable(false)); // already discounted above
    }

    /** Resolves "/home" without argument: the only home, one called "home", or the first favourite; null when ambiguous. */
    public Home defaultHome(Player p) {
        List<Home> list = homesOf(p);
        if (list.size() == 1) return list.get(0);
        Home named = find(p, "home");
        if (named != null) return named;
        for (Home h : list) if (h.favorite) return h;
        return null;
    }
}
