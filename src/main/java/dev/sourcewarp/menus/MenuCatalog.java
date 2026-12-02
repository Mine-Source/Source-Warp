package dev.sourcewarp.menus;

import java.util.List;
import java.util.Set;

/** Bukkit-free constants describing the bundled menus and the action tags the menu engine understands. */
public final class MenuCatalog {
    private MenuCatalog() { }

    /** Menus shipped in the JAR; each one is copied to plugins/SourceWarp/menus/ when missing. */
    public static final List<String> DEFAULT_MENUS = List.of(
            "admin", "admin-activity", "admin-categories", "admin-homes", "admin-info", "admin-players",
            "admin-reports", "admin-transactions", "admin-warps", "back", "categories", "confirm", "favorites",
            "filters", "home-manage", "homes", "main", "my-warps", "player-warps", "players",
            "portal-commands", "portal-effects", "portal-fill", "portal-manage", "portal-particles", "portal-sounds", "portals", "rated", "recent", "rtp-worlds", "search", "settings",
            "sort", "spawn-rtp", "tpa", "warp-category", "warp-create", "warp-edit",
            "warp-manage", "warp-rate", "warp-stats", "warp-view", "warps");

    /** Action tags (the text inside [BRACKETS]) that {@link MenuActions} implements. */
    public static final Set<String> KNOWN_ACTIONS = Set.of("OPEN_MENU", "CLOSE_MENU", "BACK", "REFRESH_MENU", "NEXT_PAGE", "PREVIOUS_PAGE",
            "RUN_COMMAND", "PLAYER_COMMAND", "CONSOLE_COMMAND", "TELEPORT", "PLAY_SOUND", "MESSAGE", "SET_FILTER", "SET_SORT", "ASK_CONFIRM",
            "CONFIRM", "CANCEL", "PROMPT", "TOGGLE_FAVORITE", "PURCHASE", "PWARP_VISIT", "PWARP_TOGGLE_ACTIVE", "PWARP_TOGGLE_PRIVACY",
            "PWARP_RELOCATE", "PWARP_SET_CATEGORY", "PWARP_SET_ICON", "PWARP_DELETE", "PWARP_RATE", "PWARP_SUSPEND", "PWARP_RELEASE",
            "PWARP_ADMIN_TELEPORT", "USE_WARP", "USE_HOME", "HOME_DELETE", "HOME_RELOCATE", "HOME_SET_ICON", "ADMIN_HOME_TELEPORT",
            "PORTAL_TOGGLE", "PORTAL_SET", "PORTAL_SHOW", "PORTAL_PARTICLES", "PORTAL_SET_DEST", "PORTAL_DELETE", "PORTAL_TELEPORT", "TPA_SEND", "TPA_SEND_HERE",
            "TPA_ACCEPT", "TPA_DENY", "TPA_DENY_ALL", "TPA_CANCEL", "TPA_TOGGLE", "TPA_IGNORE", "SPAWN_GO", "SPAWN_SET", "SPAWN_REMOVE",
            "RTP_GO", "RTP_TOGGLE_WORLD", "BACK_GO", "SET_LANGUAGE", "RELOAD", "REPORT_RESOLVE", "REPORT_DISMISS");
}
