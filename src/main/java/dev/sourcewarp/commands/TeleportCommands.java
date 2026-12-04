package dev.sourcewarp.commands;

import dev.sourcewarp.core.SourceWarpPlugin;
import dev.sourcewarp.model.LocationData;
import dev.sourcewarp.spawn.SpawnService;
import dev.sourcewarp.teleport.BackTeleport;
import dev.sourcewarp.teleport.TeleportAction;
import dev.sourcewarp.teleport.TeleportRequest;
import dev.sourcewarp.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

/** /rtp, /spawn, /setspawn, /back, /top, /tp, /tphere, /tpall. */
final class TeleportCommands extends BaseCommand {
    TeleportCommands(SourceWarpPlugin plugin) { super(plugin); }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        switch (cmd.getName().toLowerCase()) {
            case "rtp" -> {
                Player p = player(sender);
                if (p == null) return true;
                if (args.length > 0 && args[0].equalsIgnoreCase("cancel")) { plugin.rtp().cancel(p); return true; }
                plugin.rtp().start(p, args.length > 0 ? args[0] : null);
            }
            case "spawn" -> { Player p = player(sender); if (p != null) plugin.spawns().teleport(p); }
            case "setspawn" -> setSpawn(sender, args);
            case "back" -> back(sender, args);
            case "top" -> top(sender);
            case "tp" -> tp(sender, args);
            case "tphere" -> {
                Player p = player(sender);
                if (p == null || !has(p, "sourcewarp.admin.tp")) return true;
                if (args.length < 1) { usage(p, "/tphere <player>"); return true; }
                Player t = online(p, args[0]);
                if (t != null) adminTeleport(p, t, () -> p.getLocation(), p.getName());
            }
            case "tpall" -> {
                Player p = player(sender);
                if (p == null || !has(p, "sourcewarp.admin.tpall")) return true;
                if (!confirmTwice(p, "tpall")) return true;
                int n = 0;
                for (Player t : Bukkit.getOnlinePlayers()) {
                    if (t.equals(p)) continue;
                    adminTeleport(p, t, () -> p.getLocation(), p.getName());
                    n++;
                }
                plugin.audit(p, "TPALL", n + " players");
                plugin.messages().send(p, "admin.tpall-done", "count", String.valueOf(n));
            }
            default -> { return false; }
        }
        return true;
    }

    // ------------------------------------------------------------------ spawn

    private void setSpawn(CommandSender sender, String[] args) {
        Player p = player(sender);
        if (p == null || !has(p, "sourcewarp.spawn.set")) return;
        if (args.length == 0) { plugin.spawns().set(p, "global"); return; }
        switch (args[0].toLowerCase()) {
            case "global" -> plugin.spawns().set(p, "global");
            case "world" -> plugin.spawns().set(p, SpawnService.worldKey(args.length > 1 ? args[1] : p.getWorld().getName()));
            case "group" -> {
                if (args.length < 2) { usage(p, "/setspawn group <name>"); return; }
                plugin.spawns().set(p, SpawnService.groupKey(Text.sanitize(args[1], 24)));
            }
            case "remove" -> {
                if (args.length < 2) { usage(p, "/setspawn remove <global|world:<name>|group:<name>>"); return; }
                plugin.spawns().remove(p, args[1].toLowerCase());
            }
            case "gui" -> plugin.menus().open(p, "spawn-rtp");
            default -> usage(p, "/setspawn [global|world [name]|group <name>|remove <key>|gui]");
        }
    }

    // ------------------------------------------------------------------- back

    private void back(CommandSender sender, String[] args) {
        Player p = player(sender);
        if (p == null) return;
        if (args.length > 0 && args[0].equalsIgnoreCase("list")) {
            if (has(p, "sourcewarp.back.use")) plugin.menus().open(p, "back");
            return;
        }
        int index = 0;
        if (args.length > 0) {
            index = Text.parseInt(args[0], -1) - 1;
            if (index < 0) { usage(p, "/back [list|number]"); return; }
        }
        BackTeleport.go(plugin, p, index);
    }

    // -------------------------------------------------------------------- top

    private void top(CommandSender sender) {
        Player p = player(sender);
        if (p == null || !has(p, "sourcewarp.top.use")) return;
        plugin.teleport().start(TeleportRequest.of(p, TeleportAction.ADMIN).name("top").to(() -> {
            Location l = p.getLocation();
            World w = l.getWorld();
            if (w == null) return null;
            int y = w.getHighestBlockYAt(l.getBlockX(), l.getBlockZ()) + 1;
            return new Location(w, l.getBlockX() + 0.5, y, l.getBlockZ() + 0.5, l.getYaw(), l.getPitch());
        }));
    }

    // --------------------------------------------------------------------- tp

    private void adminTeleport(Player actor, Player who, java.util.function.Supplier<Location> dest, String destName) {
        plugin.teleport().start(TeleportRequest.of(who, TeleportAction.ADMIN).name(destName).to(dest).skipCooldown()
                .validate(() -> who.isOnline()));
        plugin.audit(actor, "ADMIN_TP", who.getName() + " -> " + destName);
    }

    private void tp(CommandSender sender, String[] args) {
        Player p = player(sender);
        if (p == null || !has(p, "sourcewarp.admin.tp")) return;
        if (args.length == 1) {
            Player t = online(p, args[0]);
            if (t != null) adminTeleport(p, p, () -> t.getLocation(), t.getName());
        } else if (args.length == 2) {
            Player a = online(p, args[0]);
            Player b = a == null ? null : online(p, args[1]);
            if (a != null && b != null) adminTeleport(p, a, () -> b.getLocation(), b.getName());
        } else if (args.length >= 3) {
            Location base = p.getLocation();
            Double x = coord(args[0], base.getX()), y = coord(args[1], base.getY()), z = coord(args[2], base.getZ());
            if (x == null || y == null || z == null) { usage(p, "/tp <x> <y> <z> [world]"); return; }
            String worldName = args.length > 3 ? args[3] : p.getWorld().getName();
            LocationData d = new LocationData(worldName, x, y, z, base.getYaw(), base.getPitch());
            plugin.teleport().start(TeleportRequest.of(p, TeleportAction.ADMIN).name(d.shortText()).to(d).skipCooldown());
            plugin.audit(p, "ADMIN_TP_COORDS", d.shortText());
        } else {
            usage(p, "/tp <player> | /tp <player> <target> | /tp <x> <y> <z> [world]");
        }
    }

    /** Absolute or relative (~, ~5) coordinate; null when not a number. */
    private static Double coord(String s, double current) {
        try {
            double v = s.startsWith("~") ? current + (s.length() == 1 ? 0 : Double.parseDouble(s.substring(1))) : Double.parseDouble(s);
            return Double.isFinite(v) && Math.abs(v) < 3.0e7 ? v : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // -------------------------------------------------------------------- tab

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] args) {
        switch (cmd.getName().toLowerCase()) {
            case "rtp" -> {
                if (args.length == 1) {
                    List<String> opts = new ArrayList<>(plugin.rtp().enabledWorlds());
                    opts.add("cancel");
                    return match(opts, args[0]);
                }
            }
            case "setspawn" -> {
                if (args.length == 1) return match(List.of("global", "world", "group", "remove", "gui"), args[0]);
                if (args.length == 2 && args[0].equalsIgnoreCase("world")) return match(Bukkit.getWorlds().stream().map(World::getName).toList(), args[1]);
                if (args.length == 2 && args[0].equalsIgnoreCase("remove")) return match(plugin.spawns().all().keySet(), args[1]);
            }
            case "back" -> {
                if (args.length == 1) return match(List.of("list", "1", "2", "3"), args[0]);
            }
            case "tp" -> {
                if (args.length <= 2) return playerNames(sender, args[args.length - 1]);
                if (args.length == 4) return match(Bukkit.getWorlds().stream().map(World::getName).toList(), args[3]);
            }
            case "tphere" -> { if (args.length == 1) return playerNames(sender, args[0]); }
            default -> { }
        }
        return List.of();
    }
}
