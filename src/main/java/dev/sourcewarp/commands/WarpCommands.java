package dev.sourcewarp.commands;

import dev.sourcewarp.core.SourceWarpPlugin;
import dev.sourcewarp.model.ServerWarp;
import dev.sourcewarp.warps.ServerWarpService;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

/** /warp, /warps, /setwarp, /delwarp, /warpedit - official server warps. */
final class WarpCommands extends BaseCommand {
    WarpCommands(SourceWarpPlugin plugin) { super(plugin); }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        switch (cmd.getName().toLowerCase()) {
            case "warps" -> {
                Player p = player(sender);
                if (p != null && has(p, "sourcewarp.warp.use")) plugin.menus().open(p, "warps");
            }
            case "warp" -> {
                Player p = player(sender);
                if (p == null || !has(p, "sourcewarp.warp.use")) return true;
                if (args.length == 0) { plugin.menus().open(p, "warps"); return true; }
                ServerWarp w = plugin.warps().get(join(args, 0));
                if (w == null) { plugin.notifier().error(p, "warp.not-found", "name", join(args, 0)); return true; }
                plugin.warps().use(p, w);
            }
            case "setwarp" -> {
                Player p = player(sender);
                if (p == null) return true;
                if (args.length < 1) { usage(sender, "/setwarp <name>"); return true; }
                plugin.warps().create(p, args[0]);
            }
            case "delwarp" -> {
                Player p = player(sender);
                if (p == null) return true;
                if (args.length < 1) { usage(sender, "/delwarp <name>"); return true; }
                if (!confirmTwice(p, "delwarp " + args[0].toLowerCase())) return true;
                plugin.warps().delete(p, args[0]);
            }
            case "warpedit" -> {
                Player p = player(sender);
                if (p == null || !has(p, "sourcewarp.warp.edit")) return true;
                if (args.length < 3) {
                    usage(sender, "/warpedit <warp> <" + String.join("|", ServerWarpService.EDIT_PROPERTIES) + "> <value>");
                    return true;
                }
                plugin.warps().edit(p, args[0], args[1], join(args, 2));
            }
            default -> { return false; }
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] args) {
        String name = cmd.getName().toLowerCase();
        if (!(sender instanceof Player p)) return List.of();
        List<String> names = new ArrayList<>();
        switch (name) {
            case "warp" -> { if (args.length == 1) { for (ServerWarp w : plugin.warps().visibleTo(p)) names.add(w.name); return match(names, args[0]); } }
            case "delwarp" -> { if (args.length == 1) { for (ServerWarp w : plugin.warps().all()) names.add(w.name); return match(names, args[0]); } }
            case "warpedit" -> {
                if (args.length == 1) { for (ServerWarp w : plugin.warps().all()) names.add(w.name); return match(names, args[0]); }
                if (args.length == 2) return match(ServerWarpService.EDIT_PROPERTIES, args[1]);
                if (args.length == 3) {
                    switch (args[1].toLowerCase()) {
                        case "visibility" -> { return match(List.of("public", "private", "restricted"), args[2]); }
                        case "featured" -> { return match(List.of("true", "false"), args[2]); }
                        case "category" -> { return match(plugin.categories().allServer().stream().map(c -> c.key()).toList(), args[2]); }
                        case "icon" -> { return match(List.of("COMPASS", "ENDER_PEARL", "MAP", "BEACON"), args[2]); }
                        default -> { return List.of(); }
                    }
                }
            }
            default -> { }
        }
        return List.of();
    }
}
