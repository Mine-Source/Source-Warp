package dev.sourcewarp.teleport;

import dev.sourcewarp.config.Cfg;
import dev.sourcewarp.config.ConfigManager;
import dev.sourcewarp.economy.EconomyService;
import dev.sourcewarp.integrations.Integrations;
import dev.sourcewarp.messages.Messages;
import dev.sourcewarp.messages.Notifier;
import dev.sourcewarp.permissions.Perms;
import dev.sourcewarp.util.CooldownTracker;
import dev.sourcewarp.util.RegistryLookup;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Registry;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;

/**
 * The single entry point every module uses to move a player. One pipeline, always in this order:
 * <ol>
 *   <li>anti-spam, duplicate (already pending) and cooldown checks</li>
 *   <li>destination resolution (world must exist and be allowed) and WorldGuard entry check</li>
 *   <li>cost pre-check (no money is touched yet)</li>
 *   <li>warmup (cancelled by move / damage / attack / world change / quit, each configurable)</li>
 *   <li>at the end of the warmup: chunk load, safe-spot search, caller validation</li>
 *   <li>charge (transactional) &rarr; {@code teleportAsync} &rarr; commit on success, rollback on failure</li>
 * </ol>
 * All methods must be called on the main thread. A player can have at most one teleport in flight.
 */
public final class TeleportService implements Listener {

    /** State of one in-flight teleport (warmup or chunk loading). */
    private final class Pending {
        final TeleportRequest req;
        final Location start;
        final String startWorld;
        BukkitTask task;
        BukkitTask chunkTimeout;
        BossBar bar;
        int secondsLeft;
        int totalSeconds;
        boolean finishing;
        boolean teleportStarted;

        Pending(TeleportRequest req) {
            this.req = req;
            this.start = req.player.getLocation().clone();
            this.startWorld = req.player.getWorld().getName();
        }
    }

    private final JavaPlugin plugin;
    private final ConfigManager config;
    private final Messages messages;
    private final Notifier notifier;
    private final EconomyService economy;
    private final SafetyChecker safety;
    private final BackManager back;
    private final Integrations integrations;
    private final CooldownTracker cooldowns = new CooldownTracker();
    private final Map<UUID, Pending> pending = new HashMap<>();
    private final Map<UUID, Long> lastCommand = new HashMap<>();
    private final RegistryLookup<Particle> particles = new RegistryLookup<>(Registry.PARTICLE_TYPE);

    public TeleportService(JavaPlugin plugin, ConfigManager config, Messages messages, Notifier notifier,
                           EconomyService economy, SafetyChecker safety, BackManager back, Integrations integrations) {
        this.plugin = plugin;
        this.config = config;
        this.messages = messages;
        this.notifier = notifier;
        this.economy = economy;
        this.safety = safety;
        this.back = back;
        this.integrations = integrations;
    }

    public boolean hasPending(Player p) { return pending.containsKey(p.getUniqueId()); }

    public CooldownTracker cooldowns() { return cooldowns; }

    /** Seconds left on the cooldown of an action key for a player (0 if none). */
    public long cooldownRemainingSeconds(Player p, String key) {
        return (cooldowns.remaining(p.getUniqueId(), key, System.currentTimeMillis()) + 999) / 1000;
    }

    // ------------------------------------------------------------------ start

    /** Runs the whole pipeline. Never throws; failures are reported to the player and to {@code onFailure}. */
    public void start(TeleportRequest r) {
        Player p = r.player;
        UUID id = p.getUniqueId();
        Cfg t = config.teleport();
        long now = System.currentTimeMillis();

        long spamMs = t.integer("protection.command-spam-ms", 0, 10_000);
        Long last = lastCommand.put(id, now);
        if (last != null && now - last < spamMs && !p.hasPermission("sourcewarp.bypass.spam")) {
            fail(r, "teleport.spam");
            return;
        }
        if (pending.containsKey(id)) { fail(r, "teleport.already-pending"); return; }

        String srcWorld = p.getWorld().getName();
        if (safety.isSourceForbidden(srcWorld) && !p.hasPermission("sourcewarp.bypass.world")) {
            fail(r, "teleport.source-forbidden");
            return;
        }

        String ck = cooldownKey(r);
        long rem = cooldowns.remaining(id, ck, now);
        if (rem > 0 && !r.skipCooldown && !p.hasPermission("sourcewarp.bypass.cooldown")) {
            fail(r, "teleport.cooldown", "time", dev.sourcewarp.util.Text.formatDuration((rem + 999) / 1000));
            return;
        }

        Location dest = resolveDestination(r);
        if (dest == null) { fail(r, "teleport.world-missing"); return; }
        String worldName = dest.getWorld().getName();
        if (safety.isWorldBlocked(worldName) && !p.hasPermission("sourcewarp.bypass.world")) {
            fail(r, "teleport.world-blocked", "world", worldName);
            return;
        }
        if (!integrations.canEnter(p, dest)) { fail(r, "teleport.region-denied"); return; }

        double price = effectivePrice(r);
        if (price > 0) {
            if (!economy.available()) { fail(r, "economy.unavailable"); return; }
            if (!economy.canAfford(id, price)) {
                fail(r, "economy.insufficient", "price", economy.format(price));
                return;
            }
        }

        int warmup = warmupSeconds(r);
        Pending pd = new Pending(r);
        pending.put(id, pd);
        if (warmup <= 0) {
            finish(pd);
            return;
        }
        beginWarmup(pd, warmup);
    }

    private String cooldownKey(TeleportRequest r) { return r.cooldownKey != null ? r.cooldownKey : r.action.configKey(); }

    private int warmupSeconds(TeleportRequest r) {
        Player p = r.player;
        if (r.skipWarmup || p.hasPermission("sourcewarp.bypass.warmup")) return 0;
        return config.teleport().integer("actions." + r.action.configKey() + ".warmup", 0, 120);
    }

    private int cooldownSecondsOf(TeleportRequest r) {
        if (r.cooldownSeconds >= 0) return r.cooldownSeconds;
        return config.teleport().integer("actions." + r.action.configKey() + ".cooldown", 0, 86400 * 30);
    }

    /** Price after bypass and permission discount. */
    private double effectivePrice(TeleportRequest r) {
        if (r.price <= 0 || r.player.hasPermission("sourcewarp.bypass.cost")) return 0;
        double p = r.price;
        if (r.discountable) {
            String prefix = config.economy().string("discount-permission-prefix");
            p = EconomyService.discounted(p, Perms.percent(r.player, prefix));
        }
        return EconomyService.round2(p);
    }

    private Location resolveDestination(TeleportRequest r) {
        Location l = null;
        if (r.destination != null) {
            l = r.destination.get();
        } else if (r.staticDestination != null) {
            World w = Bukkit.getWorld(r.staticDestination.world());
            if (w == null && integrations.tryLoadWorld(r.staticDestination.world())) w = Bukkit.getWorld(r.staticDestination.world());
            if (w != null) l = SafetyChecker.toLocation(r.staticDestination, w);
        }
        if (l == null || l.getWorld() == null || !Double.isFinite(l.getX()) || !Double.isFinite(l.getY()) || !Double.isFinite(l.getZ())) return null;
        // never trust positions outside the world border (also blocks absurd coordinates)
        if (!l.getWorld().getWorldBorder().isInside(l)) return null;
        return l;
    }

    // ----------------------------------------------------------------- warmup

    private void beginWarmup(Pending pd, int seconds) {
        Player p = pd.req.player;
        Cfg t = config.teleport();
        pd.secondsLeft = seconds;
        pd.totalSeconds = seconds;
        if (t.bool("warmup.bossbar")) {
            BossBar.Color color;
            try { color = BossBar.Color.valueOf(t.string("warmup.bossbar-color").toUpperCase(Locale.ROOT)); }
            catch (IllegalArgumentException e) { color = BossBar.Color.BLUE; }
            pd.bar = BossBar.bossBar(messages.render(p, "teleport.bossbar", "seconds", String.valueOf(seconds)), 1f, color, overlay(t.string("warmup.bossbar-style")));
            p.showBossBar(pd.bar);
        }
        messages.send(p, "teleport.warmup-start", "seconds", String.valueOf(seconds), "name", pd.req.destinationName);
        pd.task = Bukkit.getScheduler().runTaskTimer(plugin, () -> tick(pd), 20L, 20L);
    }

    private static BossBar.Overlay overlay(String style) {
        return switch (style == null ? "" : style.toUpperCase(Locale.ROOT)) {
            case "SEGMENTED_6" -> BossBar.Overlay.NOTCHED_6;
            case "SEGMENTED_10" -> BossBar.Overlay.NOTCHED_10;
            case "SEGMENTED_12" -> BossBar.Overlay.NOTCHED_12;
            case "SEGMENTED_20" -> BossBar.Overlay.NOTCHED_20;
            default -> BossBar.Overlay.PROGRESS;
        };
    }

    private void tick(Pending pd) {
        Player p = pd.req.player;
        if (!p.isOnline()) { cancel(p.getUniqueId(), null); return; }
        pd.secondsLeft--;
        if (pd.secondsLeft <= 0) {
            stopTask(pd);
            finish(pd);
            return;
        }
        Cfg t = config.teleport();
        String secs = String.valueOf(pd.secondsLeft);
        if (pd.bar != null) {
            pd.bar.name(messages.render(p, "teleport.bossbar", "seconds", secs));
            pd.bar.progress(Math.max(0f, Math.min(1f, (float) pd.secondsLeft / pd.totalSeconds)));
        }
        if (t.bool("warmup.actionbar")) p.sendActionBar(messages.render(p, "teleport.warmup-tick", "seconds", secs));
        if (t.bool("warmup.chat-progress")) messages.send(p, "teleport.warmup-tick", "seconds", secs);
        notifier.sounds().play(p, "warmup-tick");
    }

    private void cancelChunkTimeout(Pending pd) {
        if (pd.chunkTimeout != null) { pd.chunkTimeout.cancel(); pd.chunkTimeout = null; }
    }

    private void stopTask(Pending pd) {
        if (pd.task != null) { pd.task.cancel(); pd.task = null; }
        cancelChunkTimeout(pd);
        if (pd.bar != null) { pd.req.player.hideBossBar(pd.bar); pd.bar = null; }
    }

    /**
     * Cancels the teleport of a player, if any.
     * @param reasonKey message key explaining why, or null for a silent cancel (quit)
     * @return true if something was cancelled
     */
    public boolean cancel(UUID id, String reasonKey) {
        Pending pd = pending.get(id);
        if (pd == null || pd.finishing) return false; // once money is moving the teleport can no longer be cancelled
        pending.remove(id);
        stopTask(pd);
        Player p = pd.req.player;
        if (reasonKey != null && p.isOnline()) {
            notifier.notify(p, "teleport-cancelled", reasonKey, Map.of());
        }
        runSafely(pd.req.onFailure);
        return true;
    }

    public void cancelAll() {
        for (UUID id : new java.util.ArrayList<>(pending.keySet())) cancel(id, null);
    }

    // ----------------------------------------------------------------- finish

    private void finish(Pending pd) {
        TeleportRequest r = pd.req;
        Player p = r.player;
        UUID id = p.getUniqueId();
        if (!p.isOnline()) { pending.remove(id); runSafely(r.onFailure); return; }

        Location dest = resolveDestination(r);
        if (dest == null) { abort(pd, "teleport.world-missing"); return; }
        pd.finishing = true;
        // A stalled chunk future must not leave a player permanently marked as teleporting.
        int timeoutSeconds = config.teleport().integer("teleport.chunk-load-timeout-seconds", 3, 120);
        pd.chunkTimeout = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (pending.get(id) == pd) abort(pd, "teleport.failed");
        }, timeoutSeconds * 20L);
        // Chunk loads asynchronously on Paper; the continuation runs on the main thread.
        dest.getWorld().getChunkAtAsync(dest).whenComplete((chunk, err) ->
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (pending.get(id) != pd) return;
                    cancelChunkTimeout(pd);
                    if (err != null || chunk == null) { abort(pd, "teleport.failed"); return; }
                    complete(pd);
                }));
    }

    private void complete(Pending pd) {
        TeleportRequest r = pd.req;
        Player p = r.player;
        UUID id = p.getUniqueId();
        if (!p.isOnline()) { pending.remove(id); runSafely(r.onFailure); return; }

        // Resolve again: the target (home deleted, player moved, world unloaded) may have changed during the warmup.
        Location dest = resolveDestination(r);
        if (dest == null) { abort(pd, "teleport.world-missing"); return; }
        if (!integrations.canEnter(p, dest)) { abort(pd, "teleport.region-denied"); return; }
        if (!r.skipSafety && !p.hasPermission("sourcewarp.bypass.safety")) {
            Location safe = safety.resolve(dest);
            if (safe == null) { abort(pd, "teleport.unsafe"); return; }
            dest = safe;
        }
        boolean ok;
        try { ok = r.validator.getAsBoolean(); } catch (RuntimeException e) { logError(e); ok = false; }
        if (!ok) { pending.remove(id); runSafely(r.onFailure); return; } // validator already told the player why

        double price = effectivePrice(r);
        EconomyService.Charge charge = null;
        if (price > 0) {
            EconomyService.Result res = economy.charge(id, r.payee, price, r.feePercent, r.txType, r.txRef);
            if (!res.ok()) {
                abort(pd, res.failure() == EconomyService.Failure.INSUFFICIENT ? "economy.insufficient" : "economy.failed",
                        "price", economy.format(price));
                return;
            }
            charge = res.charge();
        }

        final EconomyService.Charge settled = charge;
        final Location target = dest;
        final Location from = p.getLocation().clone();
        try {
            pd.teleportStarted = true;
            p.teleportAsync(target).whenComplete((success, err) -> Bukkit.getScheduler().runTask(plugin, () -> {
                pending.remove(id);
                if (err != null || success == null || !success) {
                    if (settled != null) settled.rollback();
                    if (err != null) logError(err);
                    if (p.isOnline()) notifier.error(p, "teleport.failed");
                    runSafely(r.onFailure);
                    return;
                }
                if (settled != null) {
                    settled.commit();
                    messages.send(p, "economy.paid", "price", economy.format(settled.amount()));
                    try { r.onPaid.accept(settled); } catch (RuntimeException e) { logError(e); }
                }
                afterSuccess(r, from, target);
            }));
        } catch (RuntimeException e) {
            pending.remove(id);
            if (settled != null) settled.rollback();
            logError(e);
            notifier.error(p, "teleport.failed");
            runSafely(r.onFailure);
        }
    }

    private void afterSuccess(TeleportRequest r, Location from, Location target) {
        Player p = r.player;
        back.record(p, from, BackManager.REASON_TELEPORT);
        int cd = cooldownSecondsOf(r);
        if (!r.skipCooldown && !p.hasPermission("sourcewarp.bypass.cooldown")) {
            cooldowns.set(p.getUniqueId(), cooldownKey(r), cd * 1000L, System.currentTimeMillis());
        }
        effects(from, target);
        if (!r.silentSuccess) {
            notifier.notify(p, "teleport-success", "teleport.success", Messages.vars("name", r.destinationName));
        }
        notifier.sounds().play(p, "teleport");
        try { r.onSuccess.accept(target); } catch (RuntimeException e) { logError(e); }
    }

    private void effects(Location from, Location to) {
        Cfg t = config.teleport();
        int count = t.integer("effects.particle-count", 0, 500);
        if (count > 0) {
            spawn(t.string("effects.departure-particle"), from, count);
            spawn(t.string("effects.arrival-particle"), to, count);
        }
    }

    private void spawn(String name, Location at, int count) {
        Particle particle = particles.find(name);
        if (particle == null || at.getWorld() == null) return;
        try {
            at.getWorld().spawnParticle(particle, at.clone().add(0, 1, 0), count, 0.3, 0.5, 0.3, 0.05);
        } catch (IllegalArgumentException ignored) {
            // particle that needs extra data (dust, block...): not usable as a plain effect
        }
    }

    private void abort(Pending pd, String key, Object... kv) {
        pending.remove(pd.req.player.getUniqueId());
        stopTask(pd);
        if (pd.req.player.isOnline()) notifier.error(pd.req.player, key, kv);
        runSafely(pd.req.onFailure);
    }

    private void fail(TeleportRequest r, String key, Object... kv) {
        notifier.error(r.player, key, kv);
        runSafely(r.onFailure);
    }

    private void runSafely(Runnable r) {
        try { r.run(); } catch (RuntimeException e) { logError(e); }
    }

    private void logError(Throwable e) { plugin.getLogger().log(Level.WARNING, "Teleport pipeline error", e); }

    // -------------------------------------------------------------- listeners

    @EventHandler(ignoreCancelled = true, priority = EventPriority.MONITOR)
    public void onMove(PlayerMoveEvent e) {
        if (pending.isEmpty() || !e.hasChangedPosition()) return;
        Pending pd = pending.get(e.getPlayer().getUniqueId());
        if (pd == null || pd.finishing) return;
        Cfg t = config.teleport();
        if (!t.bool("warmup.cancel-on-move")) return;
        double tol = t.number("warmup.move-tolerance", 0, 10);
        Location to = e.getTo();
        if (to.getWorld() != pd.start.getWorld() || to.distanceSquared(pd.start) > tol * tol) {
            cancel(e.getPlayer().getUniqueId(), "teleport.cancelled-moved");
        }
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.MONITOR)
    public void onDamage(EntityDamageEvent e) {
        if (pending.isEmpty() || !(e.getEntity() instanceof Player p)) return;
        if (config.teleport().bool("warmup.cancel-on-damage")) cancel(p.getUniqueId(), "teleport.cancelled-damage");
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.MONITOR)
    public void onAttack(EntityDamageByEntityEvent e) {
        if (pending.isEmpty() || !(e.getDamager() instanceof Player p)) return;
        if (config.teleport().bool("warmup.cancel-on-attack")) cancel(p.getUniqueId(), "teleport.cancelled-attack");
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent e) {
        Pending pd = pending.get(e.getPlayer().getUniqueId());
        if (pd == null || pd.finishing) return;
        if (config.teleport().bool("warmup.cancel-on-world-change")) cancel(e.getPlayer().getUniqueId(), "teleport.cancelled-world");
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        Pending pd = pending.get(id);
        if (pd != null) {
            // Before teleportAsync starts there is no charge to settle, so release the pending slot on quit.
            // Once teleportAsync has started, its callback owns commit/rollback of any economy charge.
            stopTask(pd);
            if (!pd.teleportStarted) { pending.remove(id); runSafely(pd.req.onFailure); }
        }
        lastCommand.remove(id);
    }

    /** Drops expired cooldowns; called periodically (every few minutes) by the plugin. */
    public void purge() {
        cooldowns.purge(System.currentTimeMillis());
        long cutoff = System.currentTimeMillis() - 60_000;
        lastCommand.values().removeIf(v -> v < cutoff);
    }
}
