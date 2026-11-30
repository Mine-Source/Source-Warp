package dev.sourcewarp.commands;

import dev.sourcewarp.core.SourceWarpPlugin;
import dev.sourcewarp.model.PlayerWarp;
import dev.sourcewarp.util.Text;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * /sourcewarp (player entry point: menu, language, info) and /swadmin (staff tools: reload, diagnostics, moderation,
 * category and limit management). Every /swadmin sub-command checks its own permission node.
 */
final class MainCommands extends BaseCommand {
    private static final List<String> PLAYER_SUBS = List.of("help", "menu", "lang", "info", "reload");
    private static final List<String> ADMIN_SUBS = List.of("menu", "reload", "info", "integrations", "db", "stats", "reports",
            "transactions", "activity", "warps", "homes", "portals", "spawn", "suspend", "release", "limit", "limits", "category");
    private static final List<String> CATEGORY_SUBS = List.of("list", "add", "remove", "shop", "icon");

    MainCommands(SourceWarpPlugin plugin) { super(plugin); }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (cmd.getName().equalsIgnoreCase("swadmin")) admin(sender, args);
        else main(sender, args);
        return true;
    }

    // ------------------------------------------------------------ /sourcewarp

    private void main(CommandSender sender, String[] args) {
        String sub = args.length == 0 ? "menu" : args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "help", "?" -> plugin.messages().send(sender, "main.help");
            case "info", "version" -> info(sender);
            case "reload" -> reload(sender);
            case "lang", "language" -> {
                Player p = player(sender);
                if (p == null) return;
                if (args.length < 2) { plugin.menus().open(p, "settings"); return; }
                if (plugin.setPlayerLanguage(p, args[1])) plugin.notifier().success(p, "general.language-set", "language", args[1].toLowerCase(Locale.ROOT));
                else plugin.notifier().error(p, "general.unknown-language", "language", args[1]);
            }
            case "menu" -> {
                Player p = player(sender);
                if (p == null || !has(p, "sourcewarp.menu")) return;
                String menu = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "main";
                if (!plugin.menus().has(menu)) { plugin.notifier().error(p, "menu.not-found", "menu", menu); return; }
                plugin.menus().open(p, menu);
            }
            default -> usage(sender, "/sourcewarp [help|menu|lang|info|reload]");
        }
    }

    private void info(CommandSender s) {
        plugin.messages().send(s, "main.info",
                "version", plugin.getPluginMeta().getVersion(),
                "language", plugin.messages().defaultLanguage(),
                "database", plugin.storage().db.type().name() + " (schema v" + plugin.storage().schemaVersion() + ")",
                "integrations", integrationsLine());
    }

    private String integrationsLine() {
        List<String> on = new ArrayList<>();
        for (Map.Entry<String, String> e : plugin.integrations().status().entrySet()) {
            if (e.getValue().startsWith("enabled")) on.add(e.getKey());
        }
        return on.isEmpty() ? "-" : String.join(", ", on);
    }

    private void reload(CommandSender s) {
        if (!has(s, "sourcewarp.admin.reload")) return;
        plugin.reloadAll();
        if (s instanceof Player p) plugin.audit(p, "RELOAD", "");
        plugin.messages().send(s, "admin.reloaded");
    }

    // --------------------------------------------------------------- /swadmin

    private void admin(CommandSender sender, String[] args) {
        String sub = args.length == 0 ? "menu" : args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "menu", "gui" -> openMenu(sender, "sourcewarp.admin.info", "admin");
            case "reload" -> reload(sender);
            case "info", "integrations" -> integrations(sender);
            case "db", "database" -> database(sender);
            case "stats" -> stats(sender);
            case "reports" -> openMenu(sender, "sourcewarp.admin.reports", "admin-reports");
            case "transactions", "tx" -> {
                Player p = player(sender);
                if (p == null || !has(p, "sourcewarp.admin.transactions")) return;
                plugin.menus().open(p, "admin-transactions", args.length > 1 && args[1].equalsIgnoreCase("all") ? "all" : "own");
            }
            case "activity", "logs" -> openMenu(sender, "sourcewarp.admin.logs", "admin-activity");
            case "warps" -> openMenu(sender, "sourcewarp.admin.playerwarps", "admin-warps");
            case "portals" -> openMenu(sender, "sourcewarp.portal.admin", "portals");
            case "spawn", "rtp" -> openMenu(sender, "sourcewarp.admin.spawn", "spawn-rtp");
            case "homes" -> {
                Player p = player(sender);
                if (p == null || !has(p, "sourcewarp.admin.homes")) return;
                if (args.length < 2) { usage(p, "/swadmin homes <player>"); return; }
                Player t = online(p, args[1]);
                if (t != null) plugin.menus().open(p, "admin-homes", t.getUniqueId().toString());
            }
            case "suspend", "release" -> moderate(sender, args, sub.equals("suspend"));
            case "limit" -> setLimit(sender, args);
            case "limits" -> showLimits(sender, args);
            case "category", "categories" -> category(sender, args);
            default -> usage(sender, "/swadmin <" + String.join("|", ADMIN_SUBS) + ">");
        }
    }

    private void openMenu(CommandSender sender, String permission, String menu) {
        Player p = player(sender);
        if (p == null || !has(p, permission)) return;
        plugin.menus().open(p, menu);
    }

    private void integrations(CommandSender s) {
        if (!has(s, "sourcewarp.admin.info")) return;
        plugin.messages().send(s, "admin.integrations-header");
        for (Map.Entry<String, String> e : plugin.integrations().status().entrySet()) {
            plugin.messages().send(s, "admin.integration-line", "name", e.getKey(), "status", e.getValue(),
                    "on", String.valueOf(e.getValue().startsWith("enabled")));
        }
    }

    private void database(CommandSender s) {
        if (!has(s, "sourcewarp.admin.info")) return;
        var db = plugin.storage().db;
        long start = System.nanoTime();
        db.supply(c -> c.isValid(2)).whenComplete((ok, ex) -> plugin.sync(() -> {
            long ms = (System.nanoTime() - start) / 1_000_000;
            boolean healthy = ex == null && Boolean.TRUE.equals(ok);
            String size = "-";
            if (db.isSqlite()) {
                File dir = new File(plugin.getDataFolder(), "database");
                File f = new File(dir, plugin.config().main().string("database.sqlite-file"));
                if (f.exists()) size = Text.formatNumber(f.length() / 1024.0) + " KiB";
            }
            plugin.messages().send(s, "admin.db-status", "type", db.type().name(), "schema", String.valueOf(plugin.storage().schemaVersion()),
                    "ping", String.valueOf(ms), "size", size, "healthy", String.valueOf(healthy));
        }));
    }

    private void stats(CommandSender s) {
        if (!has(s, "sourcewarp.admin.info")) return;
        int hidden = 0;
        for (PlayerWarp w : plugin.playerWarps().all()) if (!w.visible()) hidden++;
        Map<String, String> v = new LinkedHashMap<>();
        v.put("server_warps", String.valueOf(plugin.warps().count()));
        v.put("player_warps", String.valueOf(plugin.playerWarps().count()));
        v.put("hidden_warps", String.valueOf(hidden));
        v.put("portals", String.valueOf(plugin.portals().count()));
        v.put("spawns", String.valueOf(plugin.spawns().all().size()));
        v.put("online_data", String.valueOf(plugin.players().size()));
        v.put("pending_tpa", String.valueOf(plugin.tpa().totalPending()));
        v.put("open_reports", String.valueOf(plugin.openReports()));
        plugin.storage().homes.countAll().whenComplete((homes, ex) -> plugin.sync(() -> {
            v.put("homes", ex != null || homes == null ? "?" : String.valueOf(homes));
            plugin.messages().sendVars(s, "admin.stats", v);
        }));
    }

    private void moderate(CommandSender sender, String[] args, boolean suspend) {
        Player p = player(sender);
        if (p == null || !has(p, "sourcewarp.admin.playerwarps")) return;
        if (args.length < 2) { usage(p, "/swadmin " + args[0] + " <warp>"); return; }
        String token = String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length)).trim();
        PlayerWarp w = token.startsWith("#") ? plugin.playerWarps().byId(Text.parseLong(token.substring(1), -1))
                : plugin.playerWarps().byName(spaced(token));
        if (w == null) { plugin.notifier().error(p, "pwarp.not-found", "name", token); return; }
        plugin.playerWarps().suspend(p, w, suspend, null);
    }

    private void setLimit(CommandSender s, String[] args) {
        if (!has(s, "sourcewarp.admin.limits")) return;
        if (args.length < 3) { usage(s, "/swadmin limit <playerwarps|homes> <number>"); return; }
        String path = switch (args[1].toLowerCase(Locale.ROOT)) {
            case "playerwarps", "pwarps" -> "limits.playerwarps-default";
            case "homes" -> "limits.homes-default";
            default -> null;
        };
        int n = Text.parseInt(args[2], -1);
        if (path == null || n < 0 || n > 10_000) { usage(s, "/swadmin limit <playerwarps|homes> <0-10000>"); return; }
        if (plugin.config().main().setAndSave(path, n)) {
            if (s instanceof Player p) plugin.audit(p, "LIMIT", path + "=" + n);
            plugin.messages().send(s, "admin.limit-set", "limit", args[1].toLowerCase(Locale.ROOT), "value", String.valueOf(n));
        } else {
            plugin.messages().send(s, "admin.config-save-failed");
        }
    }

    private void showLimits(CommandSender s, String[] args) {
        if (!has(s, "sourcewarp.admin.limits")) return;
        Player target = null;
        if (args.length > 1) {
            target = online(s, args[1]);
            if (target == null) return;
        } else if (s instanceof Player p) {
            target = p;
        }
        var cfg = plugin.config().main();
        String pw = String.valueOf(cfg.integer("limits.playerwarps-default", 0, 10_000));
        String hm = String.valueOf(cfg.integer("limits.homes-default", 0, 10_000));
        if (target != null) {
            pw = fmt(plugin.playerWarps().limitFor(target));
            hm = fmt(plugin.homes().limitFor(target));
        }
        plugin.messages().send(s, "admin.limits", "player", target == null ? "-" : target.getName(), "playerwarps", pw, "homes", hm);
    }

    private static String fmt(int limit) { return limit == Integer.MAX_VALUE ? "∞" : String.valueOf(limit); }

    // ------------------------------------------------------------- categories

    private void category(CommandSender s, String[] args) {
        if (!has(s, "sourcewarp.admin.categories")) return;
        String sub = args.length < 2 ? "list" : args[1].toLowerCase(Locale.ROOT);
        var cfg = plugin.config().categories();
        switch (sub) {
            case "list" -> {
                plugin.messages().send(s, "admin.category-header");
                String lang = plugin.messages().languageOf(s);
                for (var c : plugin.categories().allPlayer()) {
                    plugin.messages().send(s, "admin.category-line", "key", c.key(), "icon", c.icon(), "shop", String.valueOf(c.shop()),
                            "name_mm", c.name(lang));
                }
            }
            case "add" -> {
                if (args.length < 3) { usage(s, "/swadmin category add <key> [icon] [shop]"); return; }
                String key = Text.key(Text.safeToken(args[2]));
                if (key.isEmpty() || key.length() > 24) { plugin.messages().send(s, "admin.category-invalid"); return; }
                if (plugin.categories().exists(key)) { plugin.messages().send(s, "admin.category-exists", "key", key); return; }
                Material icon = args.length > 3 ? Material.matchMaterial(args[3].toUpperCase(Locale.ROOT)) : Material.ENDER_PEARL;
                if (icon == null || !icon.isItem() || icon.isAir()) { plugin.messages().send(s, "pwarp.icon-invalid"); return; }
                boolean shop = args.length > 4 && args[4].equalsIgnoreCase("shop");
                String base = "categories." + key;
                String display = key.substring(0, 1).toUpperCase(Locale.ROOT) + key.substring(1);
                boolean ok = cfg.setAndSave(base + ".icon", icon.name()) && cfg.setAndSave(base + ".shop", shop)
                        && cfg.setAndSave(base + ".name", "<#5B86E5>" + display);
                done(s, ok, "category-added", key);
            }
            case "remove" -> {
                if (args.length < 3) { usage(s, "/swadmin category remove <key>"); return; }
                String key = Text.key(args[2]);
                if (key.equals(plugin.categories().defaultKey())) { plugin.messages().send(s, "admin.category-default"); return; }
                if (!plugin.categories().exists(key)) { plugin.messages().send(s, "admin.category-missing", "key", key); return; }
                done(s, cfg.setAndSave("categories." + key, null), "category-removed", key);
            }
            case "shop" -> {
                if (args.length < 3) { usage(s, "/swadmin category shop <key>"); return; }
                var c = plugin.categories().player(args[2]);
                if (c == null) { plugin.messages().send(s, "admin.category-missing", "key", args[2]); return; }
                done(s, cfg.setAndSave("categories." + c.key() + ".shop", !c.shop()), "category-updated", c.key());
            }
            case "icon" -> {
                if (args.length < 4) { usage(s, "/swadmin category icon <key> <material>"); return; }
                var c = plugin.categories().player(args[2]);
                Material icon = Material.matchMaterial(args[3].toUpperCase(Locale.ROOT));
                if (c == null) { plugin.messages().send(s, "admin.category-missing", "key", args[2]); return; }
                if (icon == null || !icon.isItem() || icon.isAir()) { plugin.messages().send(s, "pwarp.icon-invalid"); return; }
                done(s, cfg.setAndSave("categories." + c.key() + ".icon", icon.name()), "category-updated", c.key());
            }
            default -> usage(s, "/swadmin category <" + String.join("|", CATEGORY_SUBS) + ">");
        }
    }

    private void done(CommandSender s, boolean ok, String messageSuffix, String key) {
        if (!ok) { plugin.messages().send(s, "admin.config-save-failed"); return; }
        plugin.reloadCategories();
        if (s instanceof Player p) plugin.audit(p, "CATEGORY", messageSuffix + " " + key);
        plugin.messages().send(s, "admin." + messageSuffix, "key", key);
    }

    // -------------------------------------------------------------------- tab

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] args) {
        boolean admin = cmd.getName().equalsIgnoreCase("swadmin");
        if (args.length == 1) return match(admin ? ADMIN_SUBS : PLAYER_SUBS, args[0]);
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (!admin) {
            if (args.length == 2 && sub.equals("lang")) return match(plugin.messages().availableLanguages(), args[1]);
            if (args.length == 2 && sub.equals("menu")) return match(plugin.menus().names(), args[1]);
            return List.of();
        }
        if (args.length == 2) {
            switch (sub) {
                case "homes", "limits" -> { return playerNames(sender, args[1]); }
                case "limit" -> { return match(List.of("playerwarps", "homes"), args[1]); }
                case "transactions", "tx" -> { return match(List.of("all"), args[1]); }
                case "category", "categories" -> { return match(CATEGORY_SUBS, args[1]); }
                case "suspend", "release" -> {
                    List<String> names = new ArrayList<>();
                    for (PlayerWarp w : plugin.playerWarps().all()) names.add(underscored(w.name));
                    return match(names, args[1]);
                }
                default -> { return List.of(); }
            }
        }
        if (args.length == 3 && sub.startsWith("categor")) {
            if (List.of("remove", "shop", "icon").contains(args[1].toLowerCase(Locale.ROOT))) {
                return match(plugin.categories().allPlayer().stream().map(c -> c.key()).toList(), args[2]);
            }
        }
        if (args.length == 3 && sub.equals("limit")) return match(List.of("1", "3", "5", "10", "25"), args[2]);
        if (args.length == 4 && sub.startsWith("categor") && args[1].equalsIgnoreCase("add")) {
            return match(List.of("DIAMOND", "EMERALD", "CHEST", "ENDER_PEARL", "BEACON"), args[3]);
        }
        if (args.length == 5 && sub.startsWith("categor") && args[1].equalsIgnoreCase("add")) return match(List.of("shop"), args[4]);
        return List.of();
    }
}
