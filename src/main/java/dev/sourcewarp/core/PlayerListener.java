package dev.sourcewarp.core;

import dev.sourcewarp.teleport.BackManager;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.EquipmentSlot;

import java.util.Locale;

/** Player lifecycle: data loading, join/respawn spawn handling, /back on death, portal triggers and the portal wand. */
public final class PlayerListener implements Listener {
    private final SourceWarpPlugin plugin;

    public PlayerListener(SourceWarpPlugin plugin) { this.plugin = plugin; }

    /** Runs off the main thread, so blocking on the database here never stalls the server. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onPreLogin(AsyncPlayerPreLoginEvent e) {
        if (e.getLoginResult() != AsyncPlayerPreLoginEvent.Result.ALLOWED) return;
        plugin.players().loadBlocking(e.getUniqueId(), e.getName());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        var cfg = plugin.config().teleport();
        boolean first = !p.hasPlayedBefore();
        if ((first && cfg.bool("spawn.teleport-on-first-join")) || cfg.bool("spawn.teleport-on-join")) {
            // one tick later so the join finishes before we move the player
            org.bukkit.Bukkit.getScheduler().runTask(plugin, () -> { if (p.isOnline()) plugin.spawns().teleportOnJoin(p); });
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent e) {
        var id = e.getPlayer().getUniqueId();
        plugin.tpa().onQuit(id);
        plugin.rtp().onQuit(id);
        plugin.portals().forget(id);
        plugin.playerWarps().forgetPlayer(id);
        plugin.menus().forget(id);
        plugin.players().unload(id);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent e) {
        Player p = e.getEntity();
        if (!p.hasPermission("sourcewarp.back.use")) return;
        if (plugin.config().teleport().bool("back.death-requires-permission") && !p.hasPermission("sourcewarp.back.death")) return;
        plugin.back().record(p, p.getLocation(), BackManager.REASON_DEATH);
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent e) {
        var cfg = plugin.config().teleport();
        if (!cfg.bool("spawn.respawn-at-spawn")) return;
        boolean hasBed = e.isBedSpawn() || e.isAnchorSpawn();
        if (hasBed && !cfg.bool("spawn.force-respawn-at-spawn")) return;
        Location l = plugin.spawns().respawnLocation(e.getPlayer());
        if (l != null) e.setRespawnLocation(l);
    }

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (plugin.portals().count() == 0 || !e.hasChangedBlock()) return;
        plugin.portals().check(e.getPlayer(), e.getTo());
    }

    /** Portal wand: left click = position 1, right click = position 2. Only for players who may manage portals. */
    @EventHandler
    public void onWand(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || e.getClickedBlock() == null) return;
        Player p = e.getPlayer();
        Material wand = Material.matchMaterial(plugin.config().teleport().string("portals.wand-material").toUpperCase(Locale.ROOT));
        if (wand == null || p.getInventory().getItemInMainHand().getType() != wand) return;
        if (!p.hasPermission("sourcewarp.portal.admin")) return;
        if (e.getAction() == Action.LEFT_CLICK_BLOCK) {
            e.setCancelled(true);
            plugin.portals().select(p, true, e.getClickedBlock().getLocation());
        } else if (e.getAction() == Action.RIGHT_CLICK_BLOCK) {
            e.setCancelled(true);
            plugin.portals().select(p, false, e.getClickedBlock().getLocation());
        }
    }
}
