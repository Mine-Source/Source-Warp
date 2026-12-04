package dev.sourcewarp.commands;

import dev.sourcewarp.core.SourceWarpPlugin;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

/** Shared helpers for command executors. */
abstract class BaseCommand implements TabExecutor {
    protected final SourceWarpPlugin plugin;

    BaseCommand(SourceWarpPlugin plugin) { this.plugin = plugin; }

    /** The sender as a player, or null after telling the console that the command needs a player. */
    protected Player player(CommandSender s) {
        if (s instanceof Player p) return p;
        plugin.messages().send(s, "general.players-only");
        return null;
    }

    protected boolean has(CommandSender s, String node) {
        if (s.hasPermission(node)) return true;
        plugin.messages().send(s, "general.no-permission");
        return false;
    }

    private static final java.util.Map<String, Long> ARMED = new java.util.concurrent.ConcurrentHashMap<>();
    private static final long CONFIRM_WINDOW_MS = 15_000;

    /**
     * Poka-yoke for destructive commands: the first call only warns; the identical command repeated within 15 s runs.
     * Returns true when the action may proceed.
     */
    protected boolean confirmTwice(CommandSender who, String action) {
        long now = System.currentTimeMillis();
        ARMED.values().removeIf(t -> t < now);
        String key = who.getName() + "|" + action;
        Long until = ARMED.remove(key);
        if (until != null && until >= now) return true;
        ARMED.put(key, now + CONFIRM_WINDOW_MS);
        plugin.messages().send(who, "general.confirm-again", "seconds", String.valueOf(CONFIRM_WINDOW_MS / 1000));
        return false;
    }

    protected void usage(CommandSender s, String usage) {
        plugin.messages().send(s, "general.usage", "usage", usage);
    }

    protected static String join(String[] args, int from) {
        return from >= args.length ? "" : String.join(" ", java.util.Arrays.copyOfRange(args, from, args.length));
    }

    protected Player online(CommandSender s, String name) {
        Player t = Bukkit.getPlayerExact(name);
        if (t == null) plugin.messages().send(s, "general.player-offline", "player", name);
        return t;
    }

    protected static List<String> match(Collection<String> options, String prefix) {
        String p = prefix == null ? "" : prefix.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String o : options) if (o.toLowerCase(Locale.ROOT).startsWith(p)) out.add(o);
        java.util.Collections.sort(out);
        return out;
    }

    protected static List<String> playerNames(CommandSender viewer, String prefix) {
        List<String> names = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (viewer instanceof Player v && !v.canSee(p)) continue;
            names.add(p.getName());
        }
        return match(names, prefix);
    }

    /** Warp names may contain spaces; in commands underscores stand for spaces. */
    protected static String spaced(String arg) { return arg.replace('_', ' '); }

    protected static String underscored(String name) { return name.replace(' ', '_'); }
}
