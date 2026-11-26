package dev.sourcetravel.command;

import dev.sourcetravel.model.Home;
import dev.sourcetravel.model.Place;
import dev.sourcetravel.model.Warp;
import dev.sourcetravel.service.HomeService;
import dev.sourcetravel.service.WarpService;
import dev.sourcetravel.teleport.TeleportService;
import dev.sourcetravel.util.Messages;
import dev.sourcetravel.util.Names;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

/** Ejecutor único para todos los comandos de warps, spawn y homes. */
public final class TravelCommand implements CommandExecutor, TabCompleter {

    private static final String DEFAULT_HOME = "home";

    private final Messages messages;
    private final WarpService warps;
    private final HomeService homes;
    private final TeleportService teleports;

    public TravelCommand(Messages messages, WarpService warps, HomeService homes, TeleportService teleports) {
        this.messages = messages;
        this.warps = warps;
        this.homes = homes;
        this.teleports = teleports;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            messages.send(sender, "player-only");
            return true;
        }
        switch (command.getName().toLowerCase(Locale.ROOT)) {
            case "warp" -> warp(player, args);
            case "setwarp" -> setWarp(player, args);
            case "delwarp" -> delWarp(player, args);
            case "warps" -> listWarps(player);
            case "setspawn" -> setSpawn(player);
            case "spawn" -> spawn(player);
            case "sethome" -> setHome(player, args);
            case "home" -> home(player, args);
            case "delhome" -> delHome(player, args);
            case "homes" -> listHomes(player);
            default -> {
                return false;
            }
        }
        return true;
    }

    private void warp(Player player, String[] args) {
        if (args.length < 1) {
            messages.send(player, "usage", "usage", "/warp <nombre>");
            return;
        }
        Optional<Warp> found = warps.find(args[0]);
        if (found.isEmpty()) {
            messages.send(player, "warp.not-found", "name", Names.normalize(args[0]));
            return;
        }
        Warp warp = found.get();
        if (!warps.canUse(player, warp)) {
            messages.send(player, "warp.no-access");
            return;
        }
        Optional<Location> destination = warp.place().resolve();
        if (destination.isEmpty()) {
            messages.send(player, "world-unavailable");
            return;
        }
        teleports.request(player, destination.get(), "warp", () -> warps.recordVisit(warp.name()));
    }

    private void setWarp(Player player, String[] args) {
        if (args.length < 1) {
            messages.send(player, "usage", "usage", "/setwarp <nombre> [public|private]");
            return;
        }
        boolean isPublic = args.length < 2 || !args[1].equalsIgnoreCase("private");
        String name = Names.normalize(args[0]);
        switch (warps.set(player, args[0], Place.of(player.getLocation()), isPublic)) {
            case CREATED -> messages.send(player, "warp.created", "name", name);
            case UPDATED -> messages.send(player, "warp.updated", "name", name);
            case INVALID_NAME -> messages.send(player, "invalid-name");
            case RESERVED -> messages.send(player, "warp.reserved");
            case NOT_OWNER -> messages.send(player, "warp.not-owner");
        }
    }

    private void delWarp(Player player, String[] args) {
        if (args.length < 1) {
            messages.send(player, "usage", "usage", "/delwarp <nombre>");
            return;
        }
        String name = Names.normalize(args[0]);
        switch (warps.delete(player, args[0])) {
            case OK -> messages.send(player, "warp.deleted", "name", name);
            case NOT_FOUND -> messages.send(player, "warp.not-found", "name", name);
            case NOT_OWNER -> messages.send(player, "warp.not-owner");
        }
    }

    private void listWarps(Player player) {
        List<String> names = warps.usableBy(player).stream().map(Warp::name).toList();
        if (names.isEmpty()) {
            messages.send(player, "warp.none");
        } else {
            messages.send(player, "warp.list", "list", String.join(", ", names));
        }
    }

    private void setSpawn(Player player) {
        warps.setSpawn(Place.of(player.getLocation()));
        messages.send(player, "spawn.set");
    }

    private void spawn(Player player) {
        Optional<Warp> spawn = warps.find(WarpService.SPAWN);
        if (spawn.isEmpty()) {
            messages.send(player, "spawn.not-set");
            return;
        }
        Optional<Location> destination = spawn.get().place().resolve();
        if (destination.isEmpty()) {
            messages.send(player, "world-unavailable");
            return;
        }
        teleports.request(player, destination.get(), "spawn", () -> { });
    }

    private void setHome(Player player, String[] args) {
        String name = args.length > 0 ? args[0] : DEFAULT_HOME;
        boolean overwrite = args.length > 1 && args[1].equalsIgnoreCase("confirm");
        String shown = Names.normalize(name);
        switch (homes.set(player, name, Place.of(player.getLocation()), overwrite)) {
            case CREATED -> messages.send(player, "home.created", "name", shown);
            case UPDATED -> messages.send(player, "home.updated", "name", shown);
            case INVALID_NAME -> messages.send(player, "invalid-name");
            case LIMIT_REACHED -> messages.send(player, "home.limit");
            case EXISTS -> messages.send(player, "home.exists", "name", shown);
        }
    }

    private void home(Player player, String[] args) {
        String name = args.length > 0 ? args[0] : DEFAULT_HOME;
        Optional<Home> found = homes.find(player.getUniqueId(), name);
        if (found.isEmpty()) {
            messages.send(player, "home.not-found", "name", Names.normalize(name));
            return;
        }
        Optional<Location> destination = found.get().place().resolve();
        if (destination.isEmpty()) {
            messages.send(player, "world-unavailable");
            return;
        }
        teleports.request(player, destination.get(), "home", () -> { });
    }

    private void delHome(Player player, String[] args) {
        if (args.length < 1) {
            messages.send(player, "usage", "usage", "/delhome <nombre>");
            return;
        }
        String name = Names.normalize(args[0]);
        if (homes.delete(player.getUniqueId(), args[0]) == HomeService.DeleteResult.OK) {
            messages.send(player, "home.deleted", "name", name);
        } else {
            messages.send(player, "home.not-found", "name", name);
        }
    }

    private void listHomes(Player player) {
        List<String> names = homes.homesOf(player.getUniqueId()).stream().map(Home::name).toList();
        if (names.isEmpty()) {
            messages.send(player, "home.none");
        } else {
            messages.send(player, "home.list", "list", String.join(", ", names));
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!(sender instanceof Player player) || args.length != 1) {
            return List.of();
        }
        String typed = args[0].toLowerCase(Locale.ROOT);
        List<String> options = switch (command.getName().toLowerCase(Locale.ROOT)) {
            case "warp", "delwarp" -> warps.usableBy(player).stream().map(Warp::name).toList();
            case "home", "delhome" -> homes.homesOf(player.getUniqueId()).stream().map(Home::name).toList();
            default -> List.of();
        };
        return options.stream().filter(name -> name.startsWith(typed)).toList();
    }
}
