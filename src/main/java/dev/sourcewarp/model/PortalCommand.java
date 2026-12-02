package dev.sourcewarp.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * One command a portal runs. Stored as {@code TYPE|command} lines. Bukkit-free so the parsing is unit tested.
 * <ul>
 *   <li>PLAYER: the player runs it, so it can never exceed their own permissions (safe).</li>
 *   <li>MESSAGE: a MiniMessage-free plain text sent to the player (safe).</li>
 *   <li>CONSOLE: runs as the console (powerful, gated by permission + config + blocklist).</li>
 *   <li>OP: runs as the player with temporary operator status (most dangerous, off by default).</li>
 * </ul>
 */
public record PortalCommand(Type type, String command) {
    public enum Type {
        PLAYER, MESSAGE, CONSOLE, OP;

        public static Type parse(String s) {
            if (s == null) return null;
            try { return valueOf(s.trim().toUpperCase(Locale.ROOT)); } catch (IllegalArgumentException e) { return null; }
        }
    }

    public static final int MAX_LENGTH = 256;
    public static final int MAX_PER_PORTAL = 10;

    /** Parses {@code "TYPE command"} (as typed in chat or the menu). A missing type means PLAYER. */
    public static PortalCommand parseInput(String input) {
        if (input == null) return null;
        String t = input.trim();
        if (t.isEmpty()) return null;
        if (Type.parse(t) != null) return null; // only a type word, no command
        int sp = t.indexOf(' ');
        Type type = sp > 0 ? Type.parse(t.substring(0, sp)) : null;
        String cmd = type != null ? t.substring(sp + 1).trim() : t;
        if (type == null) type = Type.PLAYER;
        if (cmd.startsWith("/")) cmd = cmd.substring(1).trim();
        if (cmd.isEmpty()) return null;
        return new PortalCommand(type, cmd);
    }

    public static String serialize(List<PortalCommand> list) {
        StringBuilder sb = new StringBuilder();
        for (PortalCommand c : list) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(c.type.name()).append('|').append(c.command);
        }
        return sb.toString();
    }

    public static List<PortalCommand> deserialize(String raw) {
        List<PortalCommand> out = new ArrayList<>();
        if (raw == null || raw.isBlank()) return out;
        for (String line : raw.split("\n")) {
            int bar = line.indexOf('|');
            if (bar <= 0) continue;
            Type type = Type.parse(line.substring(0, bar));
            String cmd = line.substring(bar + 1).trim();
            if (type != null && !cmd.isEmpty()) out.add(new PortalCommand(type, cmd));
        }
        return out;
    }
}
