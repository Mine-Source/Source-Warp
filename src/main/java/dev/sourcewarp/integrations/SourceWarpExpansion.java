package dev.sourcewarp.integrations;

import dev.sourcewarp.core.PlayerData;
import dev.sourcewarp.core.SourceWarpPlugin;
import dev.sourcewarp.util.Text;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Locale;

/**
 * PlaceholderAPI expansion, identifier {@code sourcewarp}. Every value comes from in-memory caches, so a request never
 * touches the database. PlaceholderAPI may call from other threads (scoreboards, tab lists); the caches used here are
 * concurrent or read-only snapshots, and any unexpected failure answers with an empty string rather than an exception.
 * <p>
 * Server-wide: warps_total, playerwarps_total, portals_total, open_reports.<br>
 * Per player: player_warps, player_warps_limit, player_homes, player_homes_limit, player_visits, player_earnings,
 * player_earnings_formatted, favorites, tpa_pending, tpa_enabled, rtp_world, rtp_remaining, back_count, language.
 */
public final class SourceWarpExpansion extends PlaceholderExpansion {
    private final SourceWarpPlugin plugin;

    public SourceWarpExpansion(SourceWarpPlugin plugin) { this.plugin = plugin; }

    @Override public @NotNull String getIdentifier() { return "sourcewarp"; }
    @Override public @NotNull String getAuthor() { return "SourceWarp"; }
    @Override public @NotNull String getVersion() { return plugin.getPluginMeta().getVersion(); }
    /** Keep the expansion registered across {@code /papi reload}. */
    @Override public boolean persist() { return true; }

    @Override
    public String onRequest(OfflinePlayer offline, @NotNull String params) {
        try {
            return resolve(offline, params.toLowerCase(Locale.ROOT));
        } catch (RuntimeException e) {
            return "";
        }
    }

    private String resolve(OfflinePlayer offline, String key) {
        // ------------------------------------------------------------ server wide
        switch (key) {
            case "warps_total" -> { return String.valueOf(plugin.warps().count()); }
            case "playerwarps_total", "player_warps_total" -> { return String.valueOf(plugin.playerWarps().count()); }
            case "portals_total" -> { return String.valueOf(plugin.portals().count()); }
            case "open_reports" -> { return String.valueOf(plugin.openReports()); }
            default -> { /* per-player placeholders below */ }
        }
        if (offline == null) return "";
        var id = offline.getUniqueId();
        Player online = offline.getPlayer();
        PlayerData data = plugin.players().getIfLoaded(id);
        switch (key) {
            case "player_warps" -> { return String.valueOf(plugin.playerWarps().ownedBy(id).size()); }
            case "player_visits" -> { return Text.formatNumber(plugin.playerWarps().visitsOf(id)); }
            case "player_earnings" -> { return String.valueOf(plugin.playerWarps().earningsOf(id)); }
            case "player_earnings_formatted" -> { return plugin.economy().format(plugin.playerWarps().earningsOf(id)); }
            case "player_homes" -> { return data == null ? "0" : String.valueOf(data.homes.size()); }
            case "favorites" -> { return data == null ? "0" : String.valueOf(data.favorites.size()); }
            case "tpa_enabled" -> { return String.valueOf(data == null || data.tpEnabled); }
            case "back_count" -> { return data == null ? "0" : String.valueOf(data.back.size()); }
            case "language" -> { return data != null && data.language != null ? data.language : plugin.messages().defaultLanguage(); }
            default -> { /* needs an online player */ }
        }
        if (online == null) return "";
        switch (key) {
            case "player_warps_limit" -> { return limit(plugin.playerWarps().limitFor(online)); }
            case "player_homes_limit" -> { return limit(plugin.homes().limitFor(online)); }
            case "tpa_pending" -> { return String.valueOf(plugin.tpa().pendingCount(online)); }
            case "rtp_world" -> { return rtpWorld(online); }
            case "rtp_remaining" -> {
                int left = plugin.rtp().remainingToday(online);
                return left < 0 ? "∞" : String.valueOf(left);
            }
            default -> { return null; } // null = unknown placeholder, PlaceholderAPI leaves the text unchanged
        }
    }

    private String rtpWorld(Player p) {
        List<String> worlds = plugin.rtp().enabledWorlds();
        for (String w : worlds) if (w.equalsIgnoreCase(p.getWorld().getName())) return w;
        return worlds.isEmpty() ? "-" : worlds.get(0);
    }

    private static String limit(int v) { return v == Integer.MAX_VALUE ? "∞" : String.valueOf(v); }
}
