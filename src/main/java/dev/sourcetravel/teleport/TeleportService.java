package dev.sourcetravel.teleport;

import dev.sourcetravel.util.Messages;
import dev.sourcetravel.util.Perms;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

/**
 * Motor central de teletransportación. Todas las funciones (warps, homes, spawn...)
 * pasan por aquí para compartir cuenta regresiva, cancelaciones y cooldowns.
 * Solo se usa desde el hilo principal.
 */
public final class TeleportService {

    private static final long TICK = 20L;

    private final JavaPlugin plugin;
    private final Messages messages;
    private final Map<UUID, Pending> pending = new HashMap<>();
    private final Map<String, Long> cooldownUntil = new HashMap<>();

    public TeleportService(JavaPlugin plugin, Messages messages) {
        this.plugin = plugin;
        this.messages = messages;
    }

    public boolean cancelOnMove() {
        return plugin.getConfig().getBoolean("teleport.cancel-on-move", true);
    }

    /**
     * Solicita un teletransporte. Aplica cooldown, cuenta regresiva y ejecuta onArrive al llegar.
     *
     * @param category clave de cooldown en config.yml (warp, home, spawn)
     */
    public void request(Player player, Location destination, String category, Runnable onArrive) {
        UUID id = player.getUniqueId();
        if (pending.containsKey(id)) {
            messages.send(player, "teleport.already-pending");
            return;
        }
        if (!player.hasPermission(Perms.BYPASS_COOLDOWN)) {
            long leftMillis = cooldownLeftMillis(id, category);
            if (leftMillis > 0) {
                messages.send(player, "teleport.cooldown", "time", ((leftMillis + 999) / 1000) + "s");
                return;
            }
        }
        int delay = player.hasPermission(Perms.BYPASS_DELAY)
                ? 0
                : plugin.getConfig().getInt("teleport.delay-seconds", 3);
        if (delay <= 0) {
            complete(player, destination, category, onArrive);
            return;
        }

        Pending entry = new Pending(destination, category, onArrive);
        pending.put(id, entry);
        entry.task = new BukkitRunnable() {
            private int remaining = delay;

            @Override
            public void run() {
                if (pending.get(id) != entry) {
                    this.cancel();
                    return;
                }
                Player online = plugin.getServer().getPlayer(id);
                if (online == null) {
                    this.cancel();
                    pending.remove(id);
                    return;
                }
                if (remaining <= 0) {
                    this.cancel();
                    pending.remove(id);
                    complete(online, destination, category, onArrive);
                    return;
                }
                messages.actionBar(online, "teleport.countdown", "seconds", String.valueOf(remaining));
                remaining--;
            }
        }.runTaskTimer(plugin, 0L, TICK);
    }

    /** Cancela un teletransporte pendiente y avisa al jugador con el mensaje indicado. */
    public void cancel(UUID id, String messageKey) {
        Pending entry = pending.remove(id);
        if (entry == null) {
            return;
        }
        entry.task.cancel();
        Player player = plugin.getServer().getPlayer(id);
        if (player != null) {
            messages.send(player, messageKey);
        }
    }

    /** Descarta un teletransporte pendiente sin mensajes (por ejemplo, al desconectarse). */
    public void forget(UUID id) {
        Pending entry = pending.remove(id);
        if (entry != null) {
            entry.task.cancel();
        }
    }

    public void shutdown() {
        pending.values().forEach(entry -> entry.task.cancel());
        pending.clear();
    }

    private void complete(Player player, Location destination, String category, Runnable onArrive) {
        World world = destination.getWorld();
        if (world == null || plugin.getServer().getWorld(world.getName()) != world) {
            messages.send(player, "world-unavailable");
            return;
        }
        if (!player.teleport(destination)) {
            messages.send(player, "teleport.failed");
            return;
        }
        int seconds = plugin.getConfig().getInt("cooldowns." + category, 0);
        if (seconds > 0) {
            cooldownUntil.put(key(player.getUniqueId(), category), System.currentTimeMillis() + seconds * 1000L);
        }
        onArrive.run();
    }

    private long cooldownLeftMillis(UUID id, String category) {
        Long until = cooldownUntil.get(key(id, category));
        return until == null ? 0L : Math.max(0L, until - System.currentTimeMillis());
    }

    private static String key(UUID id, String category) {
        return id + ":" + category;
    }

    private static final class Pending {
        final Location destination;
        final String category;
        final Runnable onArrive;
        BukkitTask task;

        Pending(Location destination, String category, Runnable onArrive) {
            this.destination = destination;
            this.category = category;
            this.onArrive = onArrive;
        }
    }
}
