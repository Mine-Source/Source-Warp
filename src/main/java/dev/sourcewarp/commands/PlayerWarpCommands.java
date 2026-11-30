package dev.sourcewarp.commands;

import dev.sourcewarp.core.SourceWarpPlugin;
import dev.sourcewarp.model.PlayerWarp;
import dev.sourcewarp.playerwarps.PlayerWarpService;
import dev.sourcewarp.playerwarps.WarpQuery;
import dev.sourcewarp.util.Text;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * /playerwarp (/pwarp), /warpshop. Every sub-command maps to the same service call a menu button uses, so rules
 * (limits, costs, ownership, blocked words) are identical from commands and from the GUI.
 * <p>
 * Warp names may contain spaces: in commands write them with underscores ({@code My_Shop}) or use the id ({@code #12}).
 */
final class PlayerWarpCommands extends BaseCommand {
    private static final List<String> SUBS = List.of("create", "go", "info", "manage", "delete", "rename", "describe", "price",
            "category", "icon", "relocate", "enable", "disable", "public", "private", "rate", "report", "favorite", "search",
            "list", "mine", "favorites", "popular", "recent", "top", "shops", "stats", "suspend", "release", "help");

    PlayerWarpCommands(SourceWarpPlugin plugin) { super(plugin); }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        Player p = player(sender);
        if (p == null) return true;
        if (!has(p, "sourcewarp.playerwarp.use")) return true;
        if (cmd.getName().equalsIgnoreCase("warpshop")) { plugin.menus().open(p, "shops"); return true; }
        if (args.length == 0) { plugin.menus().open(p, "player-warps"); return true; }

        PlayerWarpService svc = plugin.playerWarps();
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "help", "?" -> plugin.messages().send(p, "pwarp.help");
            case "list", "browse", "all" -> plugin.menus().open(p, "player-warps");
            case "mine", "my" -> plugin.menus().open(p, "my-warps");
            case "favorites", "favs" -> plugin.menus().open(p, "favorites");
            case "popular" -> plugin.menus().open(p, "popular");
            case "recent", "new" -> plugin.menus().open(p, "recent");
            case "top", "rated" -> plugin.menus().open(p, "rated");
            case "shops", "shop" -> plugin.menus().open(p, "shops");
            case "search" -> {
                if (args.length < 2) { usage(p, "/pwarp search <text>"); return true; }
                String text = Text.sanitize(join(args, 1), 40);
                plugin.menus().openWithQuery(p, "player-warps", q -> q.search = text);
            }
            case "stats" -> stats(p);
            case "create" -> {
                if (args.length < 2) { usage(p, "/pwarp create <name>"); return true; }
                svc.create(p, join(args, 1), w -> { });
            }
            case "go", "visit", "tp" -> {
                if (args.length < 2) { usage(p, "/pwarp go <name>"); return true; }
                PlayerWarp w = find(p, join(args, 1));
                if (w != null) svc.visit(p, w);
            }
            case "info", "view" -> {
                if (args.length < 2) { usage(p, "/pwarp info <name>"); return true; }
                PlayerWarp w = find(p, join(args, 1));
                if (w != null) plugin.menus().open(p, "warp-view", String.valueOf(w.id));
            }
            case "manage", "edit" -> {
                if (args.length < 2) { usage(p, "/pwarp manage <name>"); return true; }
                PlayerWarp w = find(p, join(args, 1));
                if (w != null && svc.canManage(p, w)) plugin.menus().open(p, "warp-manage", String.valueOf(w.id));
                else if (w != null) plugin.messages().send(p, "general.no-permission");
            }
            case "delete", "remove" -> delete(p, args);
            case "rename" -> {
                if (args.length < 3) { usage(p, "/pwarp rename <name> <new name>"); return true; }
                PlayerWarp w = find(p, args[1]);
                if (w != null) svc.rename(p, w, join(args, 2), null);
            }
            case "describe", "description" -> {
                if (args.length < 3) { usage(p, "/pwarp describe <name> <text>"); return true; }
                PlayerWarp w = find(p, args[1]);
                if (w != null) svc.describe(p, w, join(args, 2), null);
            }
            case "price" -> {
                if (args.length < 3) { usage(p, "/pwarp price <name> <amount>"); return true; }
                PlayerWarp w = find(p, args[1]);
                if (w == null) return true;
                double price = Text.parseDouble(args[2], -1);
                if (price < 0) { plugin.notifier().error(p, "warp.invalid-value", "property", "price"); return true; }
                svc.setPrice(p, w, price, null);
            }
            case "category" -> {
                if (args.length < 3) { usage(p, "/pwarp category <name> <category>"); return true; }
                PlayerWarp w = find(p, args[1]);
                if (w != null) svc.setCategory(p, w, args[2], null);
            }
            case "icon" -> {
                if (args.length < 2) { usage(p, "/pwarp icon <name> [material]"); return true; }
                PlayerWarp w = find(p, args[1]);
                if (w == null) return true;
                Material m = args.length > 2 ? PlayerWarpService.parseMaterial(args[2]) : p.getInventory().getItemInMainHand().getType();
                if (m == null || m.isAir()) { plugin.notifier().error(p, "menu.hold-item"); return true; }
                svc.setIcon(p, w, m, null);
            }
            case "relocate", "move" -> {
                if (args.length < 2) { usage(p, "/pwarp relocate <name>"); return true; }
                PlayerWarp w = find(p, join(args, 1));
                if (w != null) svc.relocate(p, w, null);
            }
            case "enable", "disable" -> {
                if (args.length < 2) { usage(p, "/pwarp " + sub + " <name>"); return true; }
                PlayerWarp w = find(p, join(args, 1));
                if (w != null) svc.setActive(p, w, sub.equals("enable"), null);
            }
            case "public", "private" -> {
                if (args.length < 2) { usage(p, "/pwarp " + sub + " <name>"); return true; }
                PlayerWarp w = find(p, join(args, 1));
                if (w != null) svc.setPublic(p, w, sub.equals("public"), null);
            }
            case "rate" -> {
                if (!has(p, "sourcewarp.playerwarp.rate")) return true;
                if (args.length < 3) { usage(p, "/pwarp rate <name> <1-5>"); return true; }
                PlayerWarp w = find(p, args[1]);
                if (w != null) svc.rate(p, w, Text.parseInt(args[2], 0));
            }
            case "report" -> {
                if (!has(p, "sourcewarp.playerwarp.report")) return true;
                if (args.length < 3) { usage(p, "/pwarp report <name> <reason>"); return true; }
                PlayerWarp w = find(p, args[1]);
                if (w != null) svc.report(p, w, join(args, 2));
            }
            case "favorite", "fav" -> {
                if (!has(p, "sourcewarp.playerwarp.favorite")) return true;
                if (args.length < 2) { usage(p, "/pwarp favorite <name>"); return true; }
                PlayerWarp w = find(p, join(args, 1));
                if (w != null) svc.toggleFavorite(p, w);
            }
            case "suspend", "release" -> {
                if (!has(p, "sourcewarp.admin.playerwarps")) return true;
                if (args.length < 2) { usage(p, "/pwarp " + sub + " <name>"); return true; }
                PlayerWarp w = find(p, join(args, 1));
                if (w != null) svc.suspend(p, w, sub.equals("suspend"), null);
            }
            default -> { usage(p, "/pwarp help"); }
        }
        return true;
    }

    private void delete(Player p, String[] args) {
        if (args.length < 2) { usage(p, "/pwarp delete <name>"); return; }
        boolean confirmed = args.length > 2 && args[args.length - 1].equalsIgnoreCase("confirm");
        String token = confirmed ? String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length - 1)) : join(args, 1);
        PlayerWarp w = find(p, token);
        if (w == null) return;
        if (!plugin.playerWarps().canManage(p, w)) { plugin.messages().send(p, "general.no-permission"); return; }
        if (!confirmed) {
            plugin.messages().send(p, "pwarp.delete-confirm", "name", w.name, "id_safe", String.valueOf(w.id));
            return;
        }
        plugin.playerWarps().delete(p, w, () -> { });
    }

    private void stats(Player p) {
        var svc = plugin.playerWarps();
        plugin.messages().send(p, "pwarp.stats",
                "count", String.valueOf(svc.ownedBy(p.getUniqueId()).size()),
                "limit", svc.limitFor(p) == Integer.MAX_VALUE ? "∞" : String.valueOf(svc.limitFor(p)),
                "visits", Text.formatNumber(svc.visitsOf(p.getUniqueId())),
                "earnings", plugin.economy().format(svc.earningsOf(p.getUniqueId())));
    }

    /** Resolves "#id" or a name (underscores = spaces). Tells the player when nothing matches. */
    private PlayerWarp find(Player p, String token) {
        PlayerWarp w = null;
        String t = token.trim();
        if (t.startsWith("#")) w = plugin.playerWarps().byId(Text.parseLong(t.substring(1), -1));
        if (w == null) w = plugin.playerWarps().byName(spaced(t));
        if (w == null) plugin.notifier().error(p, "pwarp.not-found", "name", t);
        return w;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p) || cmd.getName().equalsIgnoreCase("warpshop")) return List.of();
        if (args.length == 1) return match(SUBS, args[0]);
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 2) {
            switch (sub) {
                case "go", "visit", "tp", "info", "view", "rate", "report", "favorite", "fav" -> { return match(names(p, false), args[1]); }
                case "manage", "edit", "delete", "remove", "rename", "describe", "description", "price", "category", "icon",
                     "relocate", "move", "enable", "disable", "public", "private" -> { return match(names(p, true), args[1]); }
                case "suspend", "release" -> { return p.hasPermission("sourcewarp.admin.playerwarps") ? match(names(p, false), args[1]) : List.of(); }
                default -> { return List.of(); }
            }
        }
        if (args.length == 3) {
            switch (sub) {
                case "category" -> { return match(plugin.categories().allPlayer().stream().map(c -> c.key()).toList(), args[2]); }
                case "rate" -> { return match(List.of("1", "2", "3", "4", "5"), args[2]); }
                case "icon" -> { return match(List.of("DIAMOND", "EMERALD", "CHEST", "ENDER_PEARL", "BEACON", "RED_BED"), args[2]); }
                case "price" -> { return match(List.of("0", "10", "100", "1000"), args[2]); }
                case "delete", "remove" -> { return match(List.of("confirm"), args[2]); }
                default -> { return List.of(); }
            }
        }
        return List.of();
    }

    /** Warp names as command tokens; own warps only when {@code ownOnly}. */
    private List<String> names(Player p, boolean ownOnly) {
        List<String> out = new ArrayList<>();
        if (ownOnly && !p.hasPermission("sourcewarp.admin.playerwarps")) {
            for (PlayerWarp w : plugin.playerWarps().ownedBy(p.getUniqueId())) out.add(underscored(w.name));
        } else {
            WarpQuery q = plugin.playerWarps().newQuery();
            for (PlayerWarp w : plugin.playerWarps().run(p, q)) out.add(underscored(w.name));
        }
        return out;
    }
}
