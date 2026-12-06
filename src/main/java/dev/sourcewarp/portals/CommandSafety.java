package dev.sourcewarp.portals;

import dev.sourcewarp.model.PortalCommand;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Security gate for portal commands. Pure logic (no Bukkit) so it is unit tested.
 * <p>
 * Threat model: an administrator with portal permission can already change the world, but portal commands are
 * executed later by <i>other</i> players walking through, so a command configured once runs with the privileges of
 * the console or of a temporary operator. The gates are therefore layered:
 * <ol>
 *   <li>PLAYER and MESSAGE commands cannot escalate and are always allowed (when the feature is enabled).</li>
 *   <li>CONSOLE and OP need a dedicated permission, an explicit config switch (OP is off by default) and a command
 *       that is not on the blocklist (op, stop, execute, permission plugins...).</li>
 *   <li>Placeholders are a closed set; the player name is validated, so a chat-controlled string never reaches the console.</li>
 *   <li>No control characters, bounded length and bounded count.</li>
 * </ol>
 */
public final class CommandSafety {
    private CommandSafety() { }

    /** Roots that never run as console or operator, whatever the config says (the config can only add to it). */
    public static final Set<String> ALWAYS_BLOCKED = Set.of(
            "op", "deop", "stop", "restart", "reload", "rl", "ban", "ban-ip", "pardon", "pardon-ip", "whitelist",
            "execute", "lp", "luckperms", "pex", "permissions", "perms", "manuadd", "manudel", "sudo", "plugman", "plugin",
            "rcon", "save-off", "swadmin", "sourcewarp", "portal", "minecraft:op", "minecraft:deop", "minecraft:stop");

    private static final Pattern CONTROL = Pattern.compile("[\\p{Cntrl}\\u2028\\u2029]");
    private static final Pattern SAFE_NAME = Pattern.compile("[A-Za-z0-9_.\\-]{1,24}");

    /** Reasons, also used as message keys suffix: portal.cmd.error.&lt;reason&gt;. */
    public static final String TOO_LONG = "too-long", BAD_CHARS = "bad-chars", EMPTY = "empty", CONSOLE_OFF = "console-disabled",
            OP_OFF = "op-disabled", BLOCKED = "blocked", TOO_MANY = "too-many";

    public record Settings(boolean enabled, boolean allowConsole, boolean allowOp, Set<String> extraBlocked) {
        public static Settings defaults() { return new Settings(true, true, false, Set.of()); }
    }

    /** Returns null when the command may be stored for this type, otherwise a reason code. */
    public static String check(PortalCommand c, Settings s) {
        if (c == null || c.command() == null || c.command().isBlank()) return EMPTY;
        String cmd = c.command();
        if (cmd.length() > PortalCommand.MAX_LENGTH) return TOO_LONG;
        if (CONTROL.matcher(cmd).find()) return BAD_CHARS;
        switch (c.type()) {
            case PLAYER, MESSAGE -> { return null; }
            case CONSOLE -> { if (!s.allowConsole()) return CONSOLE_OFF; }
            case OP -> { if (!s.allowOp()) return OP_OFF; }
        }
        return blocked(cmd, s.extraBlocked()) ? BLOCKED : null;
    }

    /** True when the command root (or any chained root after a namespace) is on a blocklist. */
    public static boolean blocked(String command, Set<String> extra) {
        String root = command.trim().toLowerCase(Locale.ROOT);
        // Normalize every leading slash; old database rows may predate current input normalization.
        while (root.startsWith("/")) root = root.substring(1);
        int sp = root.indexOf(' ');
        if (sp > 0) root = root.substring(0, sp);
        String bare = root.contains(":") ? root.substring(root.indexOf(':') + 1) : root;
        for (String r : new String[]{root, bare}) {
            if (ALWAYS_BLOCKED.contains(r)) return true;
            if (extra != null && extra.contains(r)) return true;
        }
        return false;
    }

    /**
     * Replaces the closed set of placeholders. Values come from the server (never from chat), the player name is
     * validated and anything unexpected aborts with null so nothing half-substituted is executed.
     */
    public static String expand(String command, String playerName, String uuid, String world, String portal, int x, int y, int z) {
        if (!SAFE_NAME.matcher(playerName).matches() || !SAFE_NAME.matcher(world).matches() || !SAFE_NAME.matcher(portal).matches()) return null;
        Map<String, String> v = new LinkedHashMap<>();
        v.put("<player>", playerName);
        v.put("<uuid>", uuid);
        v.put("<world>", world);
        v.put("<portal>", portal);
        v.put("<x>", String.valueOf(x));
        v.put("<y>", String.valueOf(y));
        v.put("<z>", String.valueOf(z));
        String out = command;
        for (var e : v.entrySet()) out = out.replace(e.getKey(), e.getValue());
        return out;
    }
}
