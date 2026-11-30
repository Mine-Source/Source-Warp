package dev.sourcewarp.permissions;

import org.bukkit.entity.Player;
import org.bukkit.permissions.PermissionAttachmentInfo;

import java.util.ArrayList;
import java.util.List;

/** Bukkit-facing helpers on top of the pure {@link Limits} logic. */
public final class Perms {
    public static final String ADMIN = "sourcewarp.admin";

    private Perms() { }

    /** Nodes the player effectively has set to true (includes wildcard-expanded children registered in plugin.yml). */
    public static List<String> granted(Player p) {
        List<String> out = new ArrayList<>();
        for (PermissionAttachmentInfo i : p.getEffectivePermissions()) {
            if (i.getValue()) out.add(i.getPermission());
        }
        return out;
    }

    public static int limit(Player p, String prefix, int defaultValue) {
        return Limits.resolve(granted(p), prefix, defaultValue);
    }

    public static int percent(Player p, String prefix) {
        return Limits.resolvePercent(granted(p), prefix);
    }

    public static boolean isAdmin(Player p) { return p.hasPermission(ADMIN); }
}
