package dev.sourcetravel.teleport;

import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/** Cancela teletransportes pendientes según las acciones del jugador. */
public final class TeleportListener implements Listener {

    private final TeleportService teleports;

    public TeleportListener(TeleportService teleports) {
        this.teleports = teleports;
    }

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (!teleports.cancelOnMove() || !changedBlock(event.getFrom(), event.getTo())) {
            return;
        }
        teleports.cancel(event.getPlayer().getUniqueId(), "teleport.cancelled-move");
    }

    /** Solo cuenta como movimiento un cambio de bloque, no girar la cabeza. */
    private static boolean changedBlock(Location from, Location to) {
        if (from == null || to == null) {
            return false;
        }
        return from.getBlockX() != to.getBlockX()
                || from.getBlockY() != to.getBlockY()
                || from.getBlockZ() != to.getBlockZ();
    }

    @EventHandler(ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player player) {
            teleports.cancel(player.getUniqueId(), "teleport.cancelled-damage");
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onAttack(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Player attacker) {
            teleports.cancel(attacker.getUniqueId(), "teleport.cancelled-attack");
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        teleports.forget(event.getPlayer().getUniqueId());
    }
}
