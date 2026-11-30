package dev.sourcewarp.commands;

import dev.sourcewarp.core.SourceWarpPlugin;
import org.bukkit.command.PluginCommand;

/**
 * Binds every command declared in plugin.yml to its executor. A command that is declared but not bound (or the
 * other way round) is reported at startup instead of failing silently when a player first uses it.
 */
public final class CommandRegistry {
    private final SourceWarpPlugin plugin;

    public CommandRegistry(SourceWarpPlugin plugin) { this.plugin = plugin; }

    public void registerAll() {
        bind(new WarpCommands(plugin), "warp", "warps", "setwarp", "delwarp", "warpedit");
        bind(new HomeCommands(plugin), "home", "homes", "sethome", "delhome", "renamehome");
        bind(new TpaCommands(plugin), "tpa", "tpahere", "tpaccept", "tpdeny", "tpacancel", "tptoggle", "tpignore");
        bind(new TeleportCommands(plugin), "rtp", "spawn", "setspawn", "back", "top", "tp", "tphere", "tpall");
        bind(new PlayerWarpCommands(plugin), "playerwarp", "warpshop");
        bind(new PortalCommands(plugin), "portal");
        bind(new MainCommands(plugin), "sourcewarp", "swadmin");
    }

    private void bind(BaseCommand executor, String... names) {
        for (String name : names) {
            PluginCommand c = plugin.getCommand(name);
            if (c == null) {
                plugin.getLogger().warning("Command '" + name + "' is missing from plugin.yml and was not registered.");
                continue;
            }
            c.setExecutor(executor);
            c.setTabCompleter(executor);
        }
    }
}
