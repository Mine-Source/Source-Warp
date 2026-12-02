package dev.sourcewarp.menus;

import dev.sourcewarp.core.SourceWarpPlugin;
import dev.sourcewarp.messages.Categories;
import dev.sourcewarp.messages.Messages;
import dev.sourcewarp.model.Home;
import dev.sourcewarp.model.PlayerWarp;
import dev.sourcewarp.model.Portal;
import dev.sourcewarp.model.Report;
import dev.sourcewarp.model.ServerWarp;
import dev.sourcewarp.model.Transaction;
import dev.sourcewarp.tpa.TpaService;
import dev.sourcewarp.util.Text;
import org.bukkit.entity.Player;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/**
 * Builds the placeholder maps that menu items can use ({@code <warp_name>}, {@code <price>}...).
 * <ul>
 *   <li>plain keys hold USER content (names, descriptions, player names) and are always inserted as literal text;</li>
 *   <li>keys ending in {@code _mm} hold trusted text from config/language files and may contain MiniMessage.</li>
 * </ul>
 */
public final class MenuVars {
    private final SourceWarpPlugin plugin;

    public MenuVars(SourceWarpPlugin plugin) { this.plugin = plugin; }

    private String tr(Player viewer, String key) {
        String v = plugin.messages().raw(viewer, key);
        return v == null ? key : v;
    }

    private String lang(Player viewer) { return plugin.messages().languageOf(viewer); }

    private String date(long ts) {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.format(new Date(ts));
    }

    private String money(double v) { return plugin.economy().format(v); }

    private String priceLabel(Player viewer, double price) {
        return price <= 0 ? tr(viewer, "menu.free") : money(price);
    }

    private String yesNo(Player viewer, boolean v) {
        return tr(viewer, v ? "menu.status.yes" : "menu.status.no");
    }

    /** Variables available in every menu. */
    public Map<String, String> base(Player p) {
        Map<String, String> m = new HashMap<>();
        m.put("player", p.getName());
        m.put("player_uuid", p.getUniqueId().toString());
        m.put("world", p.getWorld().getName());
        m.put("language", lang(p));
        var d = plugin.players().getIfLoaded(p.getUniqueId());
        m.put("homes_count", String.valueOf(d == null ? 0 : d.homes.size()));
        m.put("homes_limit", limit(plugin.homes().limitFor(p)));
        m.put("pwarps_count", String.valueOf(plugin.playerWarps().ownedBy(p.getUniqueId()).size()));
        m.put("pwarps_limit", limit(plugin.playerWarps().limitFor(p)));
        m.put("tpa_pending", String.valueOf(plugin.tpa().pendingCount(p)));
        m.put("tp_status_mm", tr(p, d != null && !d.tpEnabled ? "menu.status.disabled" : "menu.status.enabled"));
        m.put("economy_status_mm", tr(p, plugin.economy().available() ? "menu.status.enabled" : "menu.status.disabled"));
        m.put("stat_server_warps", String.valueOf(plugin.warps().count()));
        m.put("stat_player_warps", String.valueOf(plugin.playerWarps().count()));
        m.put("stat_portals", String.valueOf(plugin.portals().count()));
        m.put("stat_spawns", String.valueOf(plugin.spawns().all().size()));
        m.put("stat_players_cached", String.valueOf(plugin.players().size()));
        m.put("stat_open_reports", String.valueOf(plugin.openReports()));
        m.put("stat_db_type", plugin.storage().db.type().name());
        m.put("stat_schema", String.valueOf(plugin.storage().schemaVersion()));
        m.put("stat_vault", plugin.integrations().vault() ? "yes" : "no");
        m.put("stat_papi", plugin.integrations().placeholderApi() ? "yes" : "no");
        m.put("stat_worldguard", plugin.integrations().worldGuard() != null ? "yes" : "no");
        m.put("stat_multiverse", plugin.integrations().multiverse() ? "yes" : "no");
        return m;
    }

    private String limit(int v) { return v == Integer.MAX_VALUE ? "∞" : String.valueOf(v); }

    public Map<String, String> playerWarp(Player viewer, PlayerWarp w) {
        Map<String, String> m = new HashMap<>();
        Categories.Category c = plugin.categories().playerOrDefault(w.category);
        m.put("warp_id", String.valueOf(w.id));
        m.put("warp_name", w.name);
        m.put("warp_description", w.description.isBlank() ? "-" : w.description);
        m.put("warp_owner", w.ownerName == null ? "?" : w.ownerName);
        m.put("owner_uuid", w.ownerUuid.toString());
        m.put("icon", w.icon);
        m.put("category_key", c.key());
        m.put("category_name_mm", c.name(lang(viewer)));
        m.put("category_icon", c.icon());
        m.put("price", priceLabel(viewer, w.price));
        m.put("price_raw", String.valueOf(w.price));
        m.put("visits", Text.formatNumber(w.visits));
        m.put("earnings", money(w.earnings));
        m.put("rating", w.ratingCount == 0 ? "-" : String.format(Locale.ROOT, "%.1f", w.rating()));
        m.put("rating_stars", Text.stars(w.rating(), 5));
        m.put("rating_count", String.valueOf(w.ratingCount));
        m.put("favorites", String.valueOf(w.favoritesCount));
        m.put("created", date(w.createdAt));
        m.put("location", w.location == null ? "?" : w.location.shortText());
        m.put("status_mm", tr(viewer, w.suspended ? "menu.status.suspended" : w.active ? "menu.status.active" : "menu.status.inactive"));
        m.put("privacy_mm", tr(viewer, w.publicWarp ? "menu.status.public" : "menu.status.private"));
        m.put("active", String.valueOf(w.active));
        m.put("public", String.valueOf(w.publicWarp));
        m.put("suspended", String.valueOf(w.suspended));
        m.put("is_owner", String.valueOf(w.ownerUuid.equals(viewer.getUniqueId())));
        m.put("is_favorite", String.valueOf(plugin.playerWarps().isFavorite(viewer, w)));
        m.put("favorite_mm", tr(viewer, plugin.playerWarps().isFavorite(viewer, w) ? "menu.favorite.yes" : "menu.favorite.no"));
        return m;
    }

    public Map<String, String> home(Player viewer, Home h) {
        Map<String, String> m = new HashMap<>();
        m.put("home_name", h.name);
        m.put("home_id", String.valueOf(h.id));
        m.put("home_description", h.description == null || h.description.isBlank() ? "-" : h.description);
        m.put("icon", h.icon);
        m.put("location", h.location == null ? "?" : h.location.shortText());
        m.put("home_world", h.location == null ? "?" : h.location.world());
        m.put("is_favorite", String.valueOf(h.favorite));
        m.put("favorite_mm", tr(viewer, h.favorite ? "menu.favorite.yes" : "menu.favorite.no"));
        m.put("created", date(h.createdAt));
        return m;
    }

    public Map<String, String> serverWarp(Player viewer, ServerWarp w) {
        Map<String, String> m = new HashMap<>();
        m.put("swarp_key", w.name);
        m.put("swarp_name", w.displayName == null ? w.name : w.displayName);
        m.put("swarp_description", w.description.isBlank() ? "-" : w.description);
        m.put("icon", w.icon);
        m.put("price", priceLabel(viewer, w.cost));
        m.put("visits", Text.formatNumber(w.visits));
        m.put("location", w.location == null ? "?" : w.location.shortText());
        m.put("featured_mm", w.featured ? tr(viewer, "menu.featured") : "");
        m.put("is_featured", String.valueOf(w.featured));
        m.put("access_mm", tr(viewer, plugin.warps().canUse(viewer, w) ? "menu.access.yes" : "menu.access.no"));
        m.put("can_use", String.valueOf(plugin.warps().canUse(viewer, w)));
        m.put("category_key", w.category);
        var cat = plugin.categories().server(w.category);
        m.put("category_name_mm", cat == null ? w.category : cat.name(lang(viewer)));
        m.put("cooldown", w.cooldownSeconds > 0 ? Text.formatDuration(w.cooldownSeconds) : "-");
        m.put("max_uses", w.maxUses > 0 ? String.valueOf(w.maxUses) : "∞");
        return m;
    }

    public Map<String, String> portal(Player viewer, Portal p) {
        Map<String, String> m = new HashMap<>();
        m.put("portal_name", p.name);
        m.put("portal_world", p.world);
        m.put("portal_region", p.minX + "," + p.minY + "," + p.minZ + " → " + p.maxX + "," + p.maxY + "," + p.maxZ);
        m.put("portal_dest", p.destType + (p.destRef == null || p.destRef.isBlank() ? "" : ":" + p.destRef));
        m.put("portal_cost", priceLabel(viewer, p.cost));
        m.put("portal_cooldown", p.cooldownSeconds + "s");
        m.put("portal_permission", p.permission == null || p.permission.isBlank() ? "-" : p.permission);
        m.put("status_mm", tr(viewer, p.enabled ? "menu.status.enabled" : "menu.status.disabled"));
        m.put("enabled", String.valueOf(p.enabled));
        m.put("particles_mm", tr(viewer, p.particles ? "menu.status.enabled" : "menu.status.disabled"));
        m.put("portal_size", (p.maxX - p.minX + 1) + "×" + (p.maxY - p.minY + 1) + "×" + (p.maxZ - p.minZ + 1));
        m.put("portal_insecure_mm", tr(viewer, p.insecure ? "menu.status.enabled" : "menu.status.disabled"));
        m.put("portal_fill", p.fill.name());
        m.put("portal_fill_mm", tr(viewer, "menu.portal.fill." + p.fill.name().toLowerCase(Locale.ROOT)));
        m.put("portal_particle", p.particle == null || p.particle.isBlank() ? "default" : p.particle);
        m.put("portal_particle_mode", p.particleMode.name());
        m.put("portal_particle_mode_mm", tr(viewer, "menu.portal.mode." + p.particleMode.name().toLowerCase(Locale.ROOT)));
        m.put("portal_particle_count", String.valueOf(p.particleCount));
        m.put("portal_sound_enter", p.soundEnter == null || p.soundEnter.isBlank() ? "-" : p.soundEnter);
        m.put("portal_sound_arrive", p.soundArrive == null || p.soundArrive.isBlank() ? "default" : p.soundArrive);
        m.put("portal_sound_volume", String.valueOf(p.soundVolume));
        m.put("portal_sound_pitch", String.valueOf(p.soundPitch));
        m.put("portal_cmd_count", String.valueOf(p.commands.size()));
        return m;
    }

    public Map<String, String> tpa(Player viewer, TpaService.Request r) {
        Map<String, String> m = new HashMap<>();
        m.put("from_name", r.fromName);
        m.put("from_uuid", r.from.toString());
        m.put("to_name", r.toName);
        m.put("tpa_type_mm", tr(viewer, r.here ? "menu.tpa.here" : "menu.tpa.to"));
        m.put("seconds_left", String.valueOf(Math.max(0, (r.expiresAt - System.currentTimeMillis()) / 1000)));
        return m;
    }

    public Map<String, String> category(Player viewer, Categories.Category c) {
        Map<String, String> m = new HashMap<>();
        m.put("category_key", c.key());
        m.put("category_name_mm", c.name(lang(viewer)));
        m.put("category_description_mm", c.description(lang(viewer)));
        m.put("icon", c.icon());
        int count = 0;
        for (PlayerWarp w : plugin.playerWarps().all()) if (w.visible() && Text.key(w.category).equals(c.key())) count++;
        m.put("category_count", String.valueOf(count));
        return m;
    }

    public Map<String, String> report(Player viewer, Report r) {
        Map<String, String> m = new HashMap<>();
        m.put("report_id", String.valueOf(r.id));
        m.put("report_warp_id", String.valueOf(r.warpId));
        m.put("report_warp", r.warpName == null ? "?" : r.warpName);
        m.put("report_reporter", r.reporterName == null ? "?" : r.reporterName);
        m.put("report_reason", r.reason == null ? "" : r.reason);
        m.put("report_date", date(r.createdAt));
        m.put("report_status", r.status.name());
        return m;
    }

    public Map<String, String> transaction(Player viewer, Transaction t) {
        Map<String, String> m = new HashMap<>();
        m.put("tx_id", String.valueOf(t.id()));
        m.put("tx_type", t.type());
        m.put("tx_amount", money(t.amount()));
        m.put("tx_fee", money(t.fee()));
        m.put("tx_ref", t.ref() == null ? "" : t.ref());
        m.put("tx_status", t.status());
        m.put("tx_date", date(t.timestamp()));
        m.put("tx_payer", name(t.payer()));
        m.put("tx_payee", name(t.payee()));
        return m;
    }

    private String name(java.util.UUID id) {
        if (id == null) return "-";
        String n = plugin.getServer().getOfflinePlayer(id).getName();
        return n == null ? id.toString().substring(0, 8) : n;
    }

    /** Merges maps, later ones win. */
    @SafeVarargs
    public static Map<String, String> merge(Map<String, String>... maps) {
        Map<String, String> out = new HashMap<>();
        for (Map<String, String> m : maps) if (m != null) out.putAll(m);
        return out;
    }

    /** Convenience for the few places that need to build a variable map from pairs. */
    public static Map<String, String> of(Object... kv) { return Messages.vars(kv); }
}
