package dev.sourcewarp.portals;

import dev.sourcewarp.core.SourceWarpPlugin;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockPhysicsEvent;
import org.bukkit.event.entity.EntityPortalEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

/**
 * Keeps vanilla mechanics from interfering with portals that hold a fill:
 * water/lava must not flow out of (or into) the region, nether portal panes must not pop for lack of an obsidian
 * frame, and standing in a fake nether/end portal must not start the real dimension trip.
 */
public final class PortalListener implements Listener {
    private final SourceWarpPlugin plugin;

    public PortalListener(SourceWarpPlugin plugin) { this.plugin = plugin; }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onFlow(BlockFromToEvent e) {
        if (plugin.portals().count() == 0) return;
        Block from = e.getBlock(), to = e.getToBlock();
        String w = from.getWorld().getName();
        if (plugin.portals().inFill(w, from.getX(), from.getY(), from.getZ()) || plugin.portals().inFill(w, to.getX(), to.getY(), to.getZ())) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPhysics(BlockPhysicsEvent e) {
        if (plugin.portals().count() == 0) return;
        Block b = e.getBlock();
        switch (b.getType()) {
            case NETHER_PORTAL, END_PORTAL, END_GATEWAY, WATER, LAVA, COBWEB -> {
                if (plugin.portals().inFill(b.getWorld().getName(), b.getX(), b.getY(), b.getZ())) e.setCancelled(true);
            }
            default -> { }
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlayerPortal(PlayerPortalEvent e) {
        var cause = e.getCause();
        if (cause != PlayerTeleportEvent.TeleportCause.NETHER_PORTAL && cause != PlayerTeleportEvent.TeleportCause.END_PORTAL
                && cause != PlayerTeleportEvent.TeleportCause.END_GATEWAY) return;
        if (plugin.portals().count() == 0) return;
        if (inside(e.getFrom())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onEntityPortal(EntityPortalEvent e) {
        if (plugin.portals().count() == 0) return;
        if (inside(e.getFrom())) e.setCancelled(true);
    }

    private boolean inside(Location l) {
        return l != null && l.getWorld() != null && plugin.portals().inVanillaFill(l);
    }
}
