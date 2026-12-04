package dev.sourcewarp.commands;

import dev.sourcewarp.core.SourceWarpPlugin;
import dev.sourcewarp.model.Home;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

/** /home, /homes, /sethome, /delhome, /renamehome. */
final class HomeCommands extends BaseCommand {
    HomeCommands(SourceWarpPlugin plugin) { super(plugin); }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        Player p = player(sender);
        if (p == null) return true;
        switch (cmd.getName().toLowerCase()) {
            case "homes" -> { if (has(p, "sourcewarp.home.use")) plugin.menus().open(p, "homes"); }
            case "home" -> {
                if (!has(p, "sourcewarp.home.use")) return true;
                if (args.length == 0) {
                    Home def = plugin.homes().defaultHome(p);
                    if (def == null) plugin.menus().open(p, "homes");
                    else plugin.homes().teleport(p, def);
                    return true;
                }
                Home h = plugin.homes().find(p, args[0]);
                if (h == null) { plugin.notifier().error(p, "home.not-found", "name", args[0]); return true; }
                plugin.homes().teleport(p, h);
            }
            case "sethome" -> plugin.homes().set(p, args.length == 0 ? "home" : args[0], null);
            case "delhome" -> {
                if (args.length < 1) { usage(p, "/delhome <name>"); return true; }
                Home h = plugin.homes().find(p, args[0]);
                if (h == null) { plugin.notifier().error(p, "home.not-found", "name", args[0]); return true; }
                if (!confirmTwice(p, "delhome " + h.name.toLowerCase())) return true;
                plugin.homes().delete(p, h, null);
            }
            case "renamehome" -> {
                if (args.length < 2) { usage(p, "/renamehome <old> <new>"); return true; }
                Home h = plugin.homes().find(p, args[0]);
                if (h == null) { plugin.notifier().error(p, "home.not-found", "name", args[0]); return true; }
                plugin.homes().rename(p, h, args[1], null);
            }
            default -> { return false; }
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p) || args.length != 1) return List.of();
        String n = cmd.getName().toLowerCase();
        if (n.equals("home") || n.equals("delhome") || n.equals("renamehome")) {
            List<String> names = new ArrayList<>();
            for (Home h : plugin.homes().homesOf(p)) names.add(h.name);
            return match(names, args[0]);
        }
        return List.of();
    }
}
