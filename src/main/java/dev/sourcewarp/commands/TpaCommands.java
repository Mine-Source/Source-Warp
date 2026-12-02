package dev.sourcewarp.commands;

import dev.sourcewarp.core.PlayerData;
import dev.sourcewarp.core.SourceWarpPlugin;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** /tpa, /tpahere, /tpaccept, /tpdeny, /tpacancel, /tptoggle, /tpignore. */
final class TpaCommands extends BaseCommand {
    TpaCommands(SourceWarpPlugin plugin) { super(plugin); }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        Player p = player(sender);
        if (p == null) return true;
        switch (cmd.getName().toLowerCase()) {
            case "tpa", "tpahere" -> {
                if (!has(p, "sourcewarp.tpa.use")) return true;
                boolean here = cmd.getName().equalsIgnoreCase("tpahere");
                if (args.length == 0) { plugin.menus().open(p, "tpa"); return true; }
                if (args[0].equalsIgnoreCase("requests") || args[0].equalsIgnoreCase("list")) { plugin.menus().open(p, "tpa"); return true; }
                Player target = online(p, args[0]);
                if (target != null) plugin.tpa().send(p, target, here);
            }
            case "tpaccept" -> plugin.tpa().accept(p, args.length > 0 ? args[0] : null);
            case "tpdeny" -> {
                if (args.length > 0 && args[0].equalsIgnoreCase("all")) plugin.tpa().denyAll(p);
                else plugin.tpa().deny(p, args.length > 0 ? args[0] : null);
            }
            case "tpacancel" -> plugin.tpa().cancel(p);
            case "tptoggle" -> plugin.tpa().toggle(p);
            case "tpignore" -> ignore(p, args);
            default -> { return false; }
        }
        return true;
    }

    private void ignore(Player p, String[] args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("list")) {
            PlayerData d = plugin.players().get(p.getUniqueId());
            if (d.ignored.isEmpty()) { plugin.messages().send(p, "tpa.ignore-empty"); return; }
            List<String> names = new ArrayList<>();
            for (UUID id : d.ignored) {
                String n = Bukkit.getOfflinePlayer(id).getName();
                names.add(n == null ? id.toString().substring(0, 8) : n);
            }
            plugin.messages().send(p, "tpa.ignore-list", "players", String.join(", ", names));
            return;
        }
        boolean remove = args.length > 1 && (args[1].equalsIgnoreCase("remove") || args[1].equalsIgnoreCase("off"));
        Player online = Bukkit.getPlayerExact(args[0]);
        if (online != null) {
            plugin.tpa().ignore(p, online.getUniqueId(), online.getName(), !remove);
            return;
        }
        // offline: resolve through the ignore list or the players table (off the main thread)
        PlayerData d = plugin.players().get(p.getUniqueId());
        for (UUID id : d.ignored) {
            OfflinePlayer o = Bukkit.getOfflinePlayer(id);
            if (o.getName() != null && o.getName().equalsIgnoreCase(args[0])) {
                plugin.tpa().ignore(p, id, o.getName(), !remove);
                return;
            }
        }
        plugin.storage().players.findByName(args[0]).whenComplete((id, ex) -> plugin.sync(() -> {
            if (!p.isOnline()) return;
            if (ex != null || id == null) { plugin.messages().send(p, "general.player-unknown", "player", args[0]); return; }
            plugin.tpa().ignore(p, id, args[0], !remove);
        }));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] args) {
        String n = cmd.getName().toLowerCase();
        if (args.length == 1 && (n.equals("tpa") || n.equals("tpahere") || n.equals("tpignore"))) return playerNames(sender, args[0]);
        if (args.length == 1 && (n.equals("tpaccept") || n.equals("tpdeny")) && sender instanceof Player p) {
            List<String> names = new ArrayList<>();
            for (var r : plugin.tpa().incomingFor(p)) names.add(r.fromName);
            if (n.equals("tpdeny")) names.add("all");
            return match(names, args[0]);
        }
        if (args.length == 2 && n.equals("tpignore")) return match(List.of("remove"), args[1]);
        return List.of();
    }
}
