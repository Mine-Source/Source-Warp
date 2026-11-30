package dev.sourcewarp.commands;

import dev.sourcewarp.core.SourceWarpPlugin;
import dev.sourcewarp.model.LocationData;
import dev.sourcewarp.model.Portal;
import dev.sourcewarp.teleport.TeleportAction;
import dev.sourcewarp.teleport.TeleportRequest;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * /portal: wand-based region selection (no WorldEdit needed), creation, editing and management. All sub-commands need
 * {@code sourcewarp.portal.admin}; the service layer checks it again so menus cannot bypass it.
 */
final class PortalCommands extends BaseCommand {
    static final List<String> EDIT_PROPERTIES = List.of("enabled", "toggle", "particles", "cooldown", "cost", "permission",
            "dest-warp", "dest-playerwarp", "dest-spawn", "dest-world", "dest-here");
    private static final List<String> SUBS = List.of("wand", "pos1", "pos2", "create", "delete", "list", "info", "edit",
            "toggle", "tp", "gui", "help");

    PortalCommands(SourceWarpPlugin plugin) { super(plugin); }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        Player p = player(sender);
        if (p == null || !has(p, "sourcewarp.portal.admin")) return true;
        if (args.length == 0) { plugin.menus().open(p, "portals"); return true; }
        var portals = plugin.portals();
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "help", "?" -> plugin.messages().send(p, "portal.help");
            case "wand" -> giveWand(p);
            case "pos1" -> portals.select(p, true, p.getLocation().getBlock().getLocation());
            case "pos2" -> portals.select(p, false, p.getLocation().getBlock().getLocation());
            case "create" -> {
                if (args.length < 2) { usage(p, "/portal create <name>"); return true; }
                portals.create(p, args[1]);
            }
            case "delete", "remove" -> {
                if (args.length < 2) { usage(p, "/portal delete <name>"); return true; }
                portals.delete(p, args[1]);
            }
            case "list" -> plugin.menus().open(p, "portals");
            case "gui", "menu" -> {
                if (args.length < 2) plugin.menus().open(p, "portals");
                else if (existing(p, args[1]) != null) plugin.menus().open(p, "portal-manage", args[1]);
            }
            case "info" -> {
                if (args.length < 2) { usage(p, "/portal info <name>"); return true; }
                Portal x = existing(p, args[1]);
                if (x != null) info(p, x);
            }
            case "toggle" -> {
                if (args.length < 2) { usage(p, "/portal toggle <name>"); return true; }
                portals.edit(p, args[1], "toggle", "");
            }
            case "edit" -> {
                if (args.length < 3) { usage(p, "/portal edit <name> <" + String.join("|", EDIT_PROPERTIES) + "> [value]"); return true; }
                portals.edit(p, args[1], args[2], join(args, 3));
            }
            case "tp" -> {
                if (args.length < 2) { usage(p, "/portal tp <name>"); return true; }
                Portal x = existing(p, args[1]);
                if (x == null) return true;
                if (org.bukkit.Bukkit.getWorld(x.world) == null) { plugin.notifier().error(p, "teleport.world-missing"); return true; }
                LocationData d = new LocationData(x.world, (x.minX + x.maxX) / 2.0 + 0.5, x.minY, (x.minZ + x.maxZ) / 2.0 + 0.5,
                        p.getLocation().getYaw(), 0f);
                plugin.teleport().start(TeleportRequest.of(p, TeleportAction.ADMIN).name(x.name).to(d));
            }
            default -> usage(p, "/portal help");
        }
        return true;
    }

    private Portal existing(Player p, String name) {
        Portal x = plugin.portals().get(name);
        if (x == null) plugin.notifier().error(p, "portal.not-found", "name", name);
        return x;
    }

    private void giveWand(Player p) {
        Material m = Material.matchMaterial(plugin.config().teleport().string("portals.wand-material").toUpperCase(Locale.ROOT));
        if (m == null || !m.isItem() || m.isAir()) m = Material.BLAZE_ROD;
        ItemStack wand = new ItemStack(m);
        ItemMeta meta = wand.getItemMeta();
        meta.displayName(plugin.messages().render(p, "portal.wand-name", Map.of()).decoration(TextDecoration.ITALIC, false));
        List<Component> lore = new ArrayList<>();
        String raw = plugin.messages().raw(p, "portal.wand-lore");
        if (raw != null) {
            for (String line : raw.split("\n")) {
                lore.add(plugin.messages().renderText(plugin.messages().languageOf(p), line, Map.of()).decoration(TextDecoration.ITALIC, false));
            }
        }
        meta.lore(lore);
        wand.setItemMeta(meta);
        var leftover = p.getInventory().addItem(wand);
        if (!leftover.isEmpty()) p.getWorld().dropItemNaturally(p.getLocation(), wand);
        plugin.messages().send(p, "portal.wand-given");
    }

    private void info(Player p, Portal x) {
        var vars = plugin.menus().variables().portal(p, x);
        plugin.messages().sendVars(p, "portal.info", vars);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] args) {
        if (!sender.hasPermission("sourcewarp.portal.admin")) return List.of();
        if (args.length == 1) return match(SUBS, args[0]);
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 2) {
            switch (sub) {
                case "delete", "remove", "info", "toggle", "edit", "tp", "gui", "menu" -> {
                    return match(plugin.portals().all().stream().map(x -> x.name).toList(), args[1]);
                }
                default -> { return List.of(); }
            }
        }
        if (args.length == 3 && sub.equals("edit")) return match(EDIT_PROPERTIES, args[2]);
        if (args.length == 4 && sub.equals("edit")) {
            switch (args[2].toLowerCase(Locale.ROOT)) {
                case "enabled", "particles" -> { return match(List.of("true", "false"), args[3]); }
                case "dest-warp" -> { return match(plugin.warps().all().stream().map(w -> w.name).toList(), args[3]); }
                case "dest-world" -> { return match(org.bukkit.Bukkit.getWorlds().stream().map(org.bukkit.World::getName).toList(), args[3]); }
                case "permission" -> { return match(List.of("none"), args[3]); }
                default -> { return List.of(); }
            }
        }
        return List.of();
    }
}
