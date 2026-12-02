package dev.sourcewarp.playerwarps;

import dev.sourcewarp.core.PlayerData;
import dev.sourcewarp.core.SourceWarpPlugin;
import dev.sourcewarp.economy.EconomyService;
import dev.sourcewarp.messages.Categories;
import dev.sourcewarp.messages.Messages;
import dev.sourcewarp.model.PlayerWarp;
import dev.sourcewarp.model.Report;
import dev.sourcewarp.permissions.Perms;
import dev.sourcewarp.teleport.SafetyChecker;
import dev.sourcewarp.teleport.TeleportAction;
import dev.sourcewarp.teleport.TeleportRequest;
import dev.sourcewarp.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.logging.Level;

/**
 * Player-owned warps: catalogue cache, creation, editing, visiting (with paid entry), ratings, favourites and reports.
 * <p>
 * The catalogue (metadata only: names, locations, counters) is kept in memory so menus, search and sorting never hit the
 * database; per-player data (favourites) is loaded when the player joins. All mutation happens on the main thread;
 * database work is asynchronous and money is only kept when the database write succeeded (charge &rarr; write &rarr;
 * commit/rollback).
 */
public final class PlayerWarpService {
    private final SourceWarpPlugin plugin;
    private final Map<Long, PlayerWarp> byId = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<String, Long> byName = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<UUID, Long> lastReport = new HashMap<>();

    public PlayerWarpService(SourceWarpPlugin plugin) { this.plugin = plugin; }

    // ------------------------------------------------------------------ cache

    /** Loads the whole catalogue (startup only, blocking). */
    public void loadBlocking() {
        List<PlayerWarp> all = plugin.storage().playerWarps.loadAll().join();
        byId.clear();
        byName.clear();
        for (PlayerWarp w : all) index(w);
        applyRecentVisits(plugin.storage().playerWarps.recentVisits(windowStartDay()).join());
        plugin.storage().playerWarps.purgeVisitsBefore(windowStartDay() - 30);
        plugin.getLogger().info("Loaded " + all.size() + " player warps.");
    }

    private int rankingWindowDays() { return plugin.config().main().integer("player-warps.ranking.window-days", 1, 90); }

    private int windowStartDay() {
        return dev.sourcewarp.storage.PlayerWarpRepository.dayOf(System.currentTimeMillis()) - (rankingWindowDays() - 1);
    }

    private void applyRecentVisits(Map<Long, Long> recent) {
        for (PlayerWarp w : byId.values()) w.recentVisits = recent.getOrDefault(w.id, 0L);
    }

    /**
     * Re-reads the per-day counters so old visits age out of the ranking window. Cheap (one grouped query), runs
     * asynchronously; the result is applied on the main thread.
     */
    public void refreshRanking() {
        plugin.storage().playerWarps.recentVisits(windowStartDay()).whenComplete((map, ex) -> {
            if (ex != null) { plugin.getLogger().log(Level.WARNING, "Could not refresh the player-warp ranking", ex); return; }
            plugin.sync(() -> applyRecentVisits(map));
        });
    }

    private void index(PlayerWarp w) {
        byId.put(w.id, w);
        byName.put(Text.key(w.name), w.id);
    }

    public Collection<PlayerWarp> all() { return byId.values(); }
    public int count() { return byId.size(); }
    public PlayerWarp byId(long id) { return byId.get(id); }

    public PlayerWarp byName(String name) {
        Long id = byName.get(Text.key(name));
        return id == null ? null : byId.get(id);
    }

    public List<PlayerWarp> ownedBy(UUID owner) {
        List<PlayerWarp> out = new ArrayList<>();
        for (PlayerWarp w : byId.values()) if (w.ownerUuid.equals(owner)) out.add(w);
        out.sort((a, b) -> Long.compare(a.createdAt, b.createdAt));
        return out;
    }

    /** Warps a player can see in lists: visible ones plus their own (even hidden or suspended). */
    public List<PlayerWarp> run(Player viewer, WarpQuery q) {
        List<PlayerWarp> list = q.run(byId.values(), false);
        if (q.owner != null && viewer != null && q.owner.equals(viewer.getUniqueId())) return q.run(byId.values(), true);
        return list;
    }

    public WarpQuery newQuery() {
        WarpQuery q = new WarpQuery();
        var cfg = plugin.config().main();
        q.rankingRatingWeight = cfg.number("player-warps.ranking.rating-weight", 0, 100);
        q.rankingUsageWeight = cfg.number("player-warps.ranking.usage-weight", 0, 100);
        if (q.rankingRatingWeight + q.rankingUsageWeight <= 0) { q.rankingRatingWeight = 0.55; q.rankingUsageWeight = 0.45; }
        return q;
    }

    // ----------------------------------------------------------------- limits

    public int limitFor(Player p) {
        if (p.hasPermission("sourcewarp.playerwarp.unlimited")) return Integer.MAX_VALUE;
        return Perms.limit(p, "sourcewarp.limit.playerwarps.", plugin.config().main().integer("limits.playerwarps-default", 0, 10_000));
    }

    /** Returns a message key describing why the name is invalid, or null when it is fine. */
    public String validateName(String name, PlayerWarp ignore) {
        var cfg = plugin.config().main();
        int max = cfg.integer("limits.warp-name-length", 3, 48);
        if (name == null || name.length() < 3) return "pwarp.name-too-short";
        if (name.length() > max) return "pwarp.name-too-long";
        if (!name.matches("[\\p{L}\\p{N}_ \\-']+")) return "pwarp.name-invalid";
        if (Text.containsBlockedWord(name, cfg.strings("limits.blocked-words"))) return "pwarp.blocked-word";
        PlayerWarp existing = byName(name);
        if (existing != null && (ignore == null || existing.id != ignore.id)) return "pwarp.name-taken";
        return null;
    }

    public String cleanName(String raw) {
        return Text.sanitize(raw, plugin.config().main().integer("limits.warp-name-length", 3, 48));
    }

    public String cleanDescription(String raw) {
        return Text.sanitize(raw, plugin.config().main().integer("limits.description-length", 0, 200));
    }

    public double minPrice() { return plugin.config().economy().number("player-warps.min-price", 0, 1e12); }
    public double maxPrice() { return plugin.config().economy().number("player-warps.max-price", 0, 1e12); }

    // ----------------------------------------------------------------- create

    /** Cost of creating a warp for this player, after bypass and discount. 0 when free. */
    public double createCost(Player p) {
        if (p.hasPermission("sourcewarp.bypass.cost") || p.hasPermission("sourcewarp.playerwarp.free")) return 0;
        double base = plugin.config().economy().number("player-warps.create-cost", 0, 1e12);
        return EconomyService.discounted(base, Perms.percent(p, plugin.config().economy().string("discount-permission-prefix")));
    }

    public double modifyCost(Player p, boolean relocate) {
        if (p.hasPermission("sourcewarp.bypass.cost")) return 0;
        double base = plugin.config().economy().number(relocate ? "player-warps.relocate-cost" : "player-warps.modify-cost", 0, 1e12);
        return EconomyService.discounted(base, Perms.percent(p, plugin.config().economy().string("discount-permission-prefix")));
    }

    /**
     * Creates a warp at the player's position. The creation fee is charged first and refunded if the insert fails
     * (duplicate name raced by another player, database down...).
     */
    public void create(Player p, String rawName, Consumer<PlayerWarp> done) {
        Messages m = plugin.messages();
        if (!p.hasPermission("sourcewarp.playerwarp.create")) { plugin.notifier().error(p, "general.no-permission"); return; }
        String name = cleanName(rawName);
        String err = validateName(name, null);
        if (err != null) { plugin.notifier().error(p, err); return; }
        if (ownedBy(p.getUniqueId()).size() >= limitFor(p)) {
            plugin.notifier().error(p, "pwarp.limit-reached", "limit", String.valueOf(limitFor(p)));
            return;
        }
        String world = p.getWorld().getName();
        if (plugin.config().main().strings("player-warps.denied-worlds").stream().anyMatch(w -> w.equalsIgnoreCase(world))) {
            plugin.notifier().error(p, "pwarp.world-denied");
            return;
        }
        if (!plugin.integrations().canEnter(p, p.getLocation())) { plugin.notifier().error(p, "teleport.region-denied"); return; }

        double cost = createCost(p);
        EconomyService.Charge charge = null;
        if (cost > 0) {
            if (!plugin.economy().available()) { plugin.notifier().error(p, "economy.unavailable"); return; }
            EconomyService.Result r = plugin.economy().charge(p.getUniqueId(), null, cost, 0, "PLAYER_WARP_CREATE", name);
            if (!r.ok()) {
                plugin.notifier().error(p, r.failure() == EconomyService.Failure.INSUFFICIENT ? "economy.insufficient" : "economy.failed",
                        "price", plugin.economy().format(cost));
                return;
            }
            charge = r.charge();
        }
        final EconomyService.Charge settled = charge;

        PlayerWarp w = new PlayerWarp();
        w.ownerUuid = p.getUniqueId();
        w.ownerName = p.getName();
        w.name = name;
        w.category = plugin.categories().defaultKey();
        w.location = SafetyChecker.toData(p.getLocation());
        w.createdAt = System.currentTimeMillis();
        w.price = Math.max(minPrice(), 0);

        plugin.storage().playerWarps.insert(w).whenComplete((saved, ex) -> plugin.sync(() -> {
            if (ex != null || saved == null) {
                if (settled != null) settled.rollback();
                plugin.notifier().error(p, "pwarp.create-failed");
                return;
            }
            if (settled != null) settled.commit();
            index(saved);
            plugin.audit(p, "PWARP_CREATE", saved.name);
            plugin.notifier().notify(p, "warp-created", "pwarp.created", "name", saved.name);
            done.accept(saved);
        }));
    }

    // ------------------------------------------------------------------- edit

    public boolean canManage(Player p, PlayerWarp w) {
        return w.ownerUuid.equals(p.getUniqueId()) || p.hasPermission("sourcewarp.admin.playerwarps");
    }

    /**
     * Applies a change to a copy of the warp, charges the fee, persists, and only then swaps the cached instance.
     * @param cost fee in money (0 = free); only charged when the actor is the owner
     */
    public void edit(Player actor, PlayerWarp target, double cost, String detail, Consumer<PlayerWarp> mutation, String okKey, Runnable done) {
        if (!canManage(actor, target)) { plugin.notifier().error(actor, "general.no-permission"); return; }
        PlayerWarp copy = target.copy();
        mutation.accept(copy);
        if (!copy.name.equals(target.name)) {
            String err = validateName(copy.name, target);
            if (err != null) { plugin.notifier().error(actor, err); return; }
        }
        boolean owner = target.ownerUuid.equals(actor.getUniqueId());
        EconomyService.Charge charge = null;
        if (cost > 0 && owner) {
            if (!plugin.economy().available()) { plugin.notifier().error(actor, "economy.unavailable"); return; }
            EconomyService.Result r = plugin.economy().charge(actor.getUniqueId(), null, cost, 0, "PLAYER_WARP_MODIFY", target.name);
            if (!r.ok()) {
                plugin.notifier().error(actor, r.failure() == EconomyService.Failure.INSUFFICIENT ? "economy.insufficient" : "economy.failed",
                        "price", plugin.economy().format(cost));
                return;
            }
            charge = r.charge();
        }
        final EconomyService.Charge settled = charge;
        plugin.storage().playerWarps.update(copy).whenComplete((v, ex) -> plugin.sync(() -> {
            if (ex != null) {
                if (settled != null) settled.rollback();
                plugin.notifier().error(actor, "pwarp.save-failed");
                return;
            }
            if (settled != null) settled.commit();
            byName.remove(Text.key(target.name));
            index(copy);
            plugin.audit(actor, "PWARP_EDIT", detail + " #" + copy.id);
            if (okKey != null) plugin.notifier().success(actor, okKey, "name", copy.name);
            if (done != null) done.run();
        }));
    }

    public void rename(Player p, PlayerWarp w, String raw, Runnable done) {
        String name = cleanName(raw);
        edit(p, w, modifyCost(p, false), "rename", c -> c.name = name, "pwarp.renamed", done);
    }

    public void describe(Player p, PlayerWarp w, String raw, Runnable done) {
        String d = cleanDescription(raw);
        if (Text.containsBlockedWord(d, plugin.config().main().strings("limits.blocked-words"))) { plugin.notifier().error(p, "pwarp.blocked-word"); return; }
        edit(p, w, modifyCost(p, false), "description", c -> c.description = d, "pwarp.described", done);
    }

    public void setIcon(Player p, PlayerWarp w, Material material, Runnable done) {
        if (material == null || !material.isItem() || material.isAir()) { plugin.notifier().error(p, "pwarp.icon-invalid"); return; }
        edit(p, w, modifyCost(p, false), "icon", c -> c.icon = material.name(), "pwarp.icon-changed", done);
    }

    public void setCategory(Player p, PlayerWarp w, String category, Runnable done) {
        if (!plugin.categories().exists(category)) { plugin.notifier().error(p, "pwarp.category-unknown"); return; }
        edit(p, w, modifyCost(p, false), "category", c -> c.category = Text.key(category), "pwarp.category-changed", done);
    }

    public void setPrice(Player p, PlayerWarp w, double price, Runnable done) {
        if (!Double.isFinite(price) || price < minPrice() || price > maxPrice()) {
            plugin.notifier().error(p, "pwarp.price-out-of-range", "min", plugin.economy().format(minPrice()), "max", plugin.economy().format(maxPrice()));
            return;
        }
        if (price > 0 && !plugin.economy().available()) { plugin.notifier().error(p, "economy.unavailable"); return; }
        double v = EconomyService.round2(price);
        edit(p, w, 0, "price", c -> c.price = v, "pwarp.price-changed", done);
    }

    public void setActive(Player p, PlayerWarp w, boolean active, Runnable done) {
        if (active && w.suspended) { plugin.notifier().error(p, "pwarp.suspended"); return; }
        edit(p, w, 0, "active", c -> c.active = active, active ? "pwarp.enabled" : "pwarp.disabled", done);
    }

    public void setPublic(Player p, PlayerWarp w, boolean pub, Runnable done) {
        edit(p, w, 0, "privacy", c -> c.publicWarp = pub, pub ? "pwarp.now-public" : "pwarp.now-private", done);
    }

    public void relocate(Player p, PlayerWarp w, Runnable done) {
        String world = p.getWorld().getName();
        if (plugin.config().main().strings("player-warps.denied-worlds").stream().anyMatch(x -> x.equalsIgnoreCase(world))) {
            plugin.notifier().error(p, "pwarp.world-denied");
            return;
        }
        var loc = SafetyChecker.toData(p.getLocation());
        edit(p, w, modifyCost(p, true), "relocate", c -> c.location = loc, "pwarp.relocated", done);
    }

    /** Staff action: suspends or releases a warp. */
    public void suspend(Player staff, PlayerWarp w, boolean suspended, Runnable done) {
        if (!staff.hasPermission("sourcewarp.admin.playerwarps")) { plugin.notifier().error(staff, "general.no-permission"); return; }
        edit(staff, w, 0, suspended ? "suspend" : "unsuspend", c -> c.suspended = suspended,
                suspended ? "admin.warp-suspended" : "admin.warp-released", done);
    }

    // ----------------------------------------------------------------- delete

    public void delete(Player actor, PlayerWarp w, Runnable done) {
        if (!canManage(actor, w)) { plugin.notifier().error(actor, "general.no-permission"); return; }
        plugin.storage().playerWarps.delete(w.id).whenComplete((v, ex) -> plugin.sync(() -> {
            if (ex != null) { plugin.notifier().error(actor, "pwarp.save-failed"); return; }
            byId.remove(w.id);
            byName.remove(Text.key(w.name));
            for (Player online : Bukkit.getOnlinePlayers()) {
                PlayerData d = plugin.players().getIfLoaded(online.getUniqueId());
                if (d != null) { d.favorites.remove(w.id); d.visitedWarps.remove(w.id); }
            }
            int refundPct = plugin.config().economy().integer("player-warps.delete-refund-percent", 0, 100);
            if (refundPct > 0 && w.ownerUuid.equals(actor.getUniqueId())) {
                double refund = EconomyService.feeOf(plugin.config().economy().number("player-warps.create-cost", 0, 1e12), refundPct);
                if (refund > 0 && plugin.economy().pay(w.ownerUuid, refund, "PLAYER_WARP_REFUND", w.name)) {
                    plugin.messages().send(actor, "pwarp.refunded", "price", plugin.economy().format(refund));
                }
            }
            plugin.audit(actor, "PWARP_DELETE", w.name + " #" + w.id);
            plugin.notifier().success(actor, "pwarp.deleted", "name", w.name);
            if (done != null) done.run();
        }));
    }

    // ------------------------------------------------------------------ visit

    /** Price a given visitor pays: owners enter their own warp for free. */
    public double entryPrice(Player p, PlayerWarp w) {
        return w.ownerUuid.equals(p.getUniqueId()) ? 0 : w.price;
    }

    public boolean canVisit(Player p, PlayerWarp w) {
        if (w.ownerUuid.equals(p.getUniqueId()) && !w.suspended) return true;
        if (p.hasPermission("sourcewarp.admin.playerwarps")) return true;
        return w.visible();
    }

    public void visit(Player p, PlayerWarp w) {
        if (!p.hasPermission("sourcewarp.playerwarp.use")) { plugin.notifier().error(p, "general.no-permission"); return; }
        if (!canVisit(p, w)) { plugin.notifier().error(p, w.suspended ? "pwarp.suspended" : "pwarp.not-available"); return; }
        double price = entryPrice(p, w);
        double commission = plugin.config().economy().number("commission-percent", 0, 100);
        long id = w.id;
        TeleportRequest r = TeleportRequest.of(p, TeleportAction.PLAYER_WARP)
                .name(w.name)
                .to(() -> {
                    PlayerWarp current = byId.get(id);
                    if (current == null || !canVisit(p, current)) return null;
                    var world = Bukkit.getWorld(current.location.world());
                    return world == null ? null : SafetyChecker.toLocation(current.location, world);
                })
                .validate(() -> {
                    PlayerWarp current = byId.get(id);
                    if (current != null && canVisit(p, current)) return true;
                    plugin.notifier().error(p, "pwarp.not-available");
                    return false;
                })
                // Discounts are deliberately not applied: the owner would receive less than the advertised price.
                .discountable(false)
                .price(price, w.ownerUuid, commission, "PLAYER_WARP_ENTRY", String.valueOf(id))
                .onPaid(charge -> { if (charge.payeeAmount() > 0) addEarnings(id, charge.payeeAmount()); })
                .onSuccess(l -> {
                    PlayerWarp current = byId.get(id);
                    if (current == null) return;
                    boolean own = current.ownerUuid.equals(p.getUniqueId());
                    if (!own || plugin.config().main().bool("player-warps.count-owner-visits")) {
                        current.visits++;
                        current.recentVisits++;
                        plugin.storage().playerWarps.addVisit(id);
                    }
                    PlayerData d = plugin.players().getIfLoaded(p.getUniqueId());
                    if (d != null && !own) d.visitedWarps.add(id);
                });
        plugin.teleport().start(r);
    }

    private void addEarnings(long id, double amount) {
        PlayerWarp w = byId.get(id);
        if (w != null) w.earnings = EconomyService.round2(w.earnings + amount);
        plugin.storage().playerWarps.addEarnings(id, amount);
    }

    // -------------------------------------------------------------- favourites

    public boolean isFavorite(Player p, PlayerWarp w) {
        PlayerData d = plugin.players().getIfLoaded(p.getUniqueId());
        return d != null && d.favorites.contains(w.id);
    }

    public void toggleFavorite(Player p, PlayerWarp w) {
        PlayerData d = plugin.players().get(p.getUniqueId());
        boolean now;
        if (d.favorites.remove(w.id)) {
            now = false;
            w.favoritesCount = Math.max(0, w.favoritesCount - 1);
        } else {
            d.favorites.add(w.id);
            now = true;
            w.favoritesCount++;
        }
        plugin.storage().playerWarps.setFavorite(p.getUniqueId(), w.id, now);
        plugin.notifier().notify(p, "favorite", now ? "pwarp.favorite-added" : "pwarp.favorite-removed", Messages.vars("name", w.name));
    }

    public Collection<PlayerWarp> favoritesOf(Player p) {
        PlayerData d = plugin.players().get(p.getUniqueId());
        List<PlayerWarp> out = new ArrayList<>();
        for (long id : d.favorites) {
            PlayerWarp w = byId.get(id);
            if (w != null) out.add(w);
        }
        return out;
    }

    // ----------------------------------------------------------------- ratings

    public void rate(Player p, PlayerWarp w, int stars) {
        if (stars < 1 || stars > 5) { plugin.notifier().error(p, "pwarp.rating-range"); return; }
        if (w.ownerUuid.equals(p.getUniqueId())) { plugin.notifier().error(p, "pwarp.rate-own"); return; }
        PlayerData d = plugin.players().get(p.getUniqueId());
        if (plugin.config().main().bool("player-warps.rating-requires-visit") && !d.visitedWarps.contains(w.id)
                && !p.hasPermission("sourcewarp.admin")) {
            plugin.notifier().error(p, "pwarp.rate-visit-first");
            return;
        }
        plugin.storage().playerWarps.rate(w.id, p.getUniqueId(), stars).whenComplete((agg, ex) -> plugin.sync(() -> {
            if (ex != null || agg == null) { plugin.notifier().error(p, "pwarp.save-failed"); return; }
            PlayerWarp cur = byId.get(w.id);
            if (cur == null) return;
            cur.ratingSum = agg[0];
            cur.ratingCount = agg[1];
            plugin.notifier().success(p, "pwarp.rated", "name", cur.name, "stars", String.valueOf(stars));
            Player owner = Bukkit.getPlayer(cur.ownerUuid);
            if (owner != null) {
                plugin.notifier().notify(owner, "rating-received", "pwarp.rating-received",
                        Messages.vars("name", cur.name, "player", p.getName(), "stars", String.valueOf(stars)));
            }
        }));
    }

    // ----------------------------------------------------------------- reports

    public void report(Player p, PlayerWarp w, String rawReason) {
        String reason = Text.sanitize(rawReason, 200);
        if (reason.length() < 3) { plugin.notifier().error(p, "report.reason-required"); return; }
        long now = System.currentTimeMillis();
        long cd = plugin.config().main().integer("limits.report-cooldown-seconds", 0, 86400) * 1000L;
        Long last = lastReport.get(p.getUniqueId());
        if (last != null && now - last < cd && !p.hasPermission("sourcewarp.bypass.cooldown")) {
            plugin.notifier().error(p, "report.cooldown");
            return;
        }
        plugin.storage().reports.hasOpenReport(w.id, p.getUniqueId()).thenCompose(has -> {
            if (has) return java.util.concurrent.CompletableFuture.<Report>completedFuture(null);
            Report r = new Report();
            r.warpId = w.id;
            r.warpName = w.name;
            r.reporterUuid = p.getUniqueId();
            r.reporterName = p.getName();
            r.reason = reason;
            r.createdAt = now;
            return plugin.storage().reports.insert(r);
        }).whenComplete((rep, ex) -> plugin.sync(() -> {
            if (ex != null) { plugin.notifier().error(p, "report.failed"); return; }
            if (rep == null) { plugin.notifier().error(p, "report.already"); return; }
            lastReport.put(p.getUniqueId(), now);
            plugin.refreshOpenReports();
            plugin.notifier().success(p, "report.sent", "name", w.name);
            for (Player staff : Bukkit.getOnlinePlayers()) {
                if (staff.hasPermission("sourcewarp.admin.reports")) {
                    plugin.messages().send(staff, "report.staff-alert", "player", p.getName(), "name", w.name, "id_safe", String.valueOf(rep.id));
                }
            }
        }));
    }

    public void forgetPlayer(UUID id) { lastReport.remove(id); }

    /** Total earnings of every warp owned by a player (from the cached counters). */
    public double earningsOf(UUID owner) {
        double sum = 0;
        for (PlayerWarp w : byId.values()) if (w.ownerUuid.equals(owner)) sum += w.earnings;
        return EconomyService.round2(sum);
    }

    public long visitsOf(UUID owner) {
        long sum = 0;
        for (PlayerWarp w : byId.values()) if (w.ownerUuid.equals(owner)) sum += w.visits;
        return sum;
    }

    /** Parses an icon name typed by a player. */
    public static Material parseMaterial(String raw) {
        if (raw == null) return null;
        return Material.matchMaterial(raw.trim().toUpperCase(Locale.ROOT).replace(' ', '_'));
    }

    void logError(Throwable t) { plugin.getLogger().log(Level.WARNING, "PlayerWarpService error", t); }
}
