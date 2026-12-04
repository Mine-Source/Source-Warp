package dev.sourcewarp.integrations;

import dev.sourcewarp.core.SourceWarpPlugin;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.server.ServerLoadEvent;

/** Resolves command conflicts once every plugin is enabled, then reports what overlaps with SourceWarp. */
public final class IntegrationListener implements Listener {
    private final SourceWarpPlugin plugin;

    public IntegrationListener(SourceWarpPlugin plugin) { this.plugin = plugin; }

    @EventHandler
    public void onServerLoad(ServerLoadEvent e) { plugin.resolveConflicts(); }
}
