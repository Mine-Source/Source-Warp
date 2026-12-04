package dev.sourcewarp.menus;

import dev.sourcewarp.core.PlayerData;
import dev.sourcewarp.core.SourceWarpPlugin;
import dev.sourcewarp.model.Home;
import dev.sourcewarp.model.LocationData;
import dev.sourcewarp.model.PlayerWarp;
import dev.sourcewarp.playerwarps.WarpQuery;
import dev.sourcewarp.spawn.SpawnService;
import dev.sourcewarp.teleport.BackTeleport;
import dev.sourcewarp.teleport.TeleportAction;
import dev.sourcewarp.teleport.TeleportRequest;
import dev.sourcewarp.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Executes the {@code [ACTION] argument} lines of menu items. Unknown actions are reported and skipped; an exception in
 * one action never breaks the menu. Security model:
 * <ul>
 *   <li>PLAYER_COMMAND / RUN_COMMAND run as the clicking player, so they can never exceed that player's permissions;</li>
 *   <li>CONSOLE_COMMAND is disabled unless {@code menus.allow-console-actions} is true, rejects a short list of
 *       dangerous commands, and only receives placeholder values stripped to [A-Za-z0-9_.-];</li>
 *   <li>entity actions (rename, delete, suspend...) go through the same services as the commands, which re-check
 *       permissions and ownership.</li>
 * </ul>
 */
public final class MenuActions {
    private record Pending(List<String> actions, Map<String, String> vars) { }

    private record Prompt(String kind, Map<String, String> vars, MenuSession.Frame returnTo) { }

    private static final Set<String> FORBIDDEN_CONSOLE = Set.of("op", "deop", "stop", "restart", "reload", "rl", "minecraft:op",
            "minecraft:deop", "minecraft:stop", "bukkit:reload", "execute", "ban-ip", "whitelist");

    private final SourceWarpPlugin plugin;
    private final MenuManager manager;
    private final Map<UUID, Pending> confirms = new HashMap<>();
    private final Map<UUID, Prompt> prompts = new HashMap<>();

    MenuActions(SourceWarpPlugin plugin, MenuManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    void forget(UUID id) {
        confirms.remove(id);
        prompts.remove(id);
    }

    boolean hasPrompt(UUID id) { return prompts.containsKey(id); }

    // --------------------------------------------------------------------- run

    void runClick(MenuSession s, MenuDefinition.ItemDef item, List<String> list, Map<String, String> vars) {
        run(s, item, list, vars);
    }

    void run(MenuSession s, List<String> list, Map<String, String> vars) { run(s, null, list, vars); }

    private void run(MenuSession s, MenuDefinition.ItemDef item, List<String> list, Map<String, String> vars) {
        for (String raw : list) {
            if (raw == null || raw.isBlank()) continue;
            String line = raw.trim();
            int end = line.indexOf(']');
            if (!line.startsWith("[") || end < 0) {
                plugin.getLogger().warning("Menu '" + s.def.name + "': malformed action '" + raw + "' (expected [ACTION] argument)");
                continue;
            }
            String tag = line.substring(1, end).trim().toUpperCase(Locale.ROOT);
            String arg = line.substring(end + 1).trim();
            boolean next;
            try {
                next = exec(s, item, tag, arg, vars);
            } catch (RuntimeException e) {
                plugin.getLogger().log(java.util.logging.Level.WARNING, "Menu '" + s.def.name + "': action '" + raw + "' failed", e);
                next = false;
            }
            if (!next) return;
        }
    }

    private static Map<String, String> sanitized(Map<String, String> vars) {
        Map<String, String> m = new HashMap<>();
        for (Map.Entry<String, String> e : vars.entrySet()) m.put(e.getKey(), Text.safeToken(e.getValue()));
        return m;
    }

    private void refresh(MenuSession s) {
        if (manager.current(s.player) == s) manager.render(s);
    }

    /** @return false to stop executing the remaining actions of the list (used after navigation). */
    private boolean exec(MenuSession s, MenuDefinition.ItemDef item, String tag, String arg, Map<String, String> v) {
        Player p = s.player;
        String a = Text.replace(arg, v);
        switch (tag) {
            // ----------------------------------------------------- navigation
            case "OPEN_MENU" -> {
                String[] parts = a.split("\\s+");
                if (parts.length == 0 || parts[0].isBlank()) return true;
                manager.navigate(p, parts[0], new ArrayList<>(Arrays.asList(parts).subList(1, parts.length)));
                return false;
            }
            case "CLOSE_MENU" -> { p.closeInventory(); return false; }
            case "BACK" -> { manager.back(p); return false; }
            case "REFRESH_MENU" -> {
                s.asyncData = null;
                s.asyncRequested = false;
                refresh(s);
            }
            case "NEXT_PAGE" -> {
                if (s.page + 1 < s.pages) { s.page++; plugin.notifier().sounds().play(p, "page-change"); refresh(s); }
            }
            case "PREVIOUS_PAGE" -> {
                if (s.page > 0) { s.page--; plugin.notifier().sounds().play(p, "page-change"); refresh(s); }
            }
            // -------------------------------------------------------- generic
            case "RUN_COMMAND", "PLAYER_COMMAND" -> {
                String cmd = Text.replace(arg, sanitized(v)).trim();
                if (cmd.startsWith("/")) cmd = cmd.substring(1);
                if (!cmd.isBlank()) p.performCommand(cmd);
            }
            case "CONSOLE_COMMAND" -> {
                if (!plugin.config().main().bool("menus.allow-console-actions")) {
                    plugin.getLogger().warning("Menu '" + s.def.name + "': CONSOLE_COMMAND ignored (menus.allow-console-actions is false)");
                    return true;
                }
                String cmd = Text.replace(arg, sanitized(v)).trim();
                if (cmd.startsWith("/")) cmd = cmd.substring(1);
                String first = cmd.split("\\s+", 2)[0].toLowerCase(Locale.ROOT);
                if (cmd.isBlank() || FORBIDDEN_CONSOLE.contains(first)) {
                    plugin.getLogger().warning("Menu '" + s.def.name + "': console command '" + first + "' is not allowed from menus");
                    return true;
                }
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
            }
            case "TELEPORT" -> teleportTo(p, a);
            case "PLAY_SOUND" -> plugin.notifier().sounds().playSpec(p, a);
            case "MESSAGE" -> {
                if (arg.startsWith("@")) plugin.messages().sendVars(p, arg.substring(1), v);
                else p.sendMessage(plugin.messages().renderText(plugin.messages().languageOf(p), arg, v));
            }
            // --------------------------------------------- filters / sorting
            case "SET_FILTER" -> setFilter(s, a);
            case "SET_SORT" -> setSort(s, a);
            // ------------------------------------------------ confirmations
            case "ASK_CONFIRM" -> {
                if (item == null || item.confirmActions.isEmpty()) return true;
                Map<String, String> pv = new HashMap<>(v);
                String cm = item.confirmMessage == null ? "" : item.confirmMessage;
                if (cm.startsWith("@")) { // language reference -> trusted text from the language file (shown as MiniMessage)
                    String resolved = plugin.messages().raw(p, cm.substring(1));
                    cm = resolved == null ? "" : resolved.replace("\n", "<newline>");
                }
                pv.put("confirm_message", item.confirmMessage);
                pv.put("confirm_message_mm", cm);
                confirms.put(p.getUniqueId(), new Pending(new ArrayList<>(item.confirmActions), pv));
                manager.navigate(p, "confirm", List.of());
                return false;
            }
            case "CONFIRM" -> {
                Pending pend = confirms.remove(p.getUniqueId());
                if (pend == null) { manager.back(p); return false; }
                plugin.notifier().sounds().play(p, "confirm");
                run(s, null, pend.actions(), pend.vars());
                return false;
            }
            case "CANCEL" -> {
                confirms.remove(p.getUniqueId());
                manager.back(p);
                return false;
            }
            case "PROMPT" -> { startPrompt(s, a.toLowerCase(Locale.ROOT), v); return false; }
            // ----------------------------------------------- player warps
            case "TOGGLE_FAVORITE" -> toggleFavorite(s, v);
            case "PURCHASE", "PWARP_VISIT" -> {
                PlayerWarp w = warp(s, v);
                if (w != null && askPaid(s, v, plugin.playerWarps().entryPrice(p, w), "PWARP_VISIT")) return false;
                if (w != null) { p.closeInventory(); plugin.playerWarps().visit(p, w); return false; }
            }
            case "PWARP_TOGGLE_ACTIVE" -> { PlayerWarp w = warp(s, v); if (w != null) plugin.playerWarps().setActive(p, w, !w.active, () -> refresh(s)); }
            case "PWARP_TOGGLE_PRIVACY" -> { PlayerWarp w = warp(s, v); if (w != null) plugin.playerWarps().setPublic(p, w, !w.publicWarp, () -> refresh(s)); }
            case "PWARP_RELOCATE" -> { PlayerWarp w = warp(s, v); if (w != null) plugin.playerWarps().relocate(p, w, () -> refresh(s)); }
            case "PWARP_SET_CATEGORY" -> {
                PlayerWarp w = warp(s, v);
                if (w != null) plugin.playerWarps().setCategory(p, w, a, () -> refresh(s));
            }
            case "PWARP_SET_ICON" -> {
                PlayerWarp w = warp(s, v);
                if (w == null) return true;
                Material hand = p.getInventory().getItemInMainHand().getType();
                if (hand.isAir()) { plugin.notifier().error(p, "menu.hold-item"); return true; }
                plugin.playerWarps().setIcon(p, w, hand, () -> refresh(s));
            }
            case "PWARP_DELETE" -> {
                PlayerWarp w = warp(s, v);
                if (w == null) return true;
                final String after = a.isBlank() ? "my-warps" : a;
                plugin.playerWarps().delete(p, w, () -> manager.open(p, after));
                return false;
            }
            case "PWARP_RATE" -> {
                PlayerWarp w = warp(s, v);
                if (w != null) { plugin.playerWarps().rate(p, w, Text.parseInt(a, 0)); refresh(s); }
            }
            case "PWARP_SUSPEND" -> { PlayerWarp w = warp(s, v); if (w != null) plugin.playerWarps().suspend(p, w, true, () -> refresh(s)); }
            case "PWARP_RELEASE" -> { PlayerWarp w = warp(s, v); if (w != null) plugin.playerWarps().suspend(p, w, false, () -> refresh(s)); }
            case "PWARP_ADMIN_TELEPORT" -> {
                PlayerWarp w = warp(s, v);
                if (w == null || w.location == null) return true;
                if (!p.hasPermission("sourcewarp.admin.tp")) { plugin.notifier().error(p, "general.no-permission"); return true; }
                p.closeInventory();
                plugin.teleport().start(TeleportRequest.of(p, TeleportAction.ADMIN).name(w.name).to(w.location));
                plugin.audit(p, "ADMIN_TP_PWARP", w.name);
                return false;
            }
            case "USE_WARP" -> {
                var w = plugin.warps().get(a.isBlank() ? v.get("swarp_key") : a);
                if (w == null) { plugin.notifier().error(p, "warp.not-found", "name", a); return true; }
                if (plugin.warps().canUse(p, w) && askPaid(s, v, p.hasPermission("sourcewarp.bypass.cost") ? 0 : w.cost, "USE_WARP " + w.name)) return false;
                p.closeInventory();
                plugin.warps().use(p, w);
                return false;
            }
            // ------------------------------------------------------- homes
            case "USE_HOME" -> {
                Home h = home(s, v);
                if (h != null) { p.closeInventory(); plugin.homes().teleport(p, h); return false; }
            }
            case "HOME_DELETE" -> {
                Home h = home(s, v);
                if (h == null) return true;
                final String after = a.isBlank() ? "homes" : a;
                plugin.homes().delete(p, h, () -> manager.open(p, after));
                return false;
            }
            case "HOME_RELOCATE" -> { Home h = home(s, v); if (h != null) plugin.homes().relocate(p, h, () -> refresh(s)); }
            case "HOME_SET_ICON" -> {
                Home h = home(s, v);
                if (h == null) return true;
                Material hand = p.getInventory().getItemInMainHand().getType();
                if (hand.isAir()) { plugin.notifier().error(p, "menu.hold-item"); return true; }
                plugin.homes().setIcon(p, h, hand, () -> refresh(s));
            }
            case "ADMIN_HOME_TELEPORT" -> {
                if (!p.hasPermission("sourcewarp.admin.homes")) { plugin.notifier().error(p, "general.no-permission"); return true; }
                Player owner = ownerOf(v.get("home_owner_uuid"));
                if (owner == null) return true;
                Home h = plugin.homes().find(owner, v.get("home_name"));
                if (h == null) return true;
                p.closeInventory();
                plugin.teleport().start(TeleportRequest.of(p, TeleportAction.ADMIN).name(h.name).to(h.location));
                plugin.audit(p, "ADMIN_TP_HOME", owner.getName() + ":" + h.name);
                return false;
            }
            // ------------------------------------------------------ portals
            case "PORTAL_TOGGLE" -> { if (plugin.portals().edit(p, v.getOrDefault("portal_name", a), "toggle", "")) refreshLater(s); }
            case "PORTAL_PARTICLES" -> {
                var portal = plugin.portals().get(v.get("portal_name"));
                if (portal != null && plugin.portals().edit(p, portal.name, "particles", String.valueOf(!portal.particles))) refreshLater(s);
            }
            case "PORTAL_SET" -> {
                String prop = a.split("\\s+")[0];
                String val = a.contains(" ") ? a.substring(a.indexOf(' ') + 1) : "";
                plugin.portals().edit(p, v.get("portal_name"), prop, val, () -> refresh(s));
            }
            case "PORTAL_SHOW" -> {
                var portal = plugin.portals().get(v.get("portal_name"));
                if (portal == null) return true;
                p.closeInventory();
                plugin.portals().highlight(p, portal, 20);
                return false;
            }
            case "PORTAL_SET_DEST" -> { if (plugin.portals().edit(p, v.get("portal_name"), a.split("\\s+")[0], a.contains(" ") ? a.substring(a.indexOf(' ') + 1) : "")) refreshLater(s); }
            case "PORTAL_DELETE" -> {
                final String after = a.isBlank() ? "portals" : a;
                plugin.portals().delete(p, v.get("portal_name"));
                Bukkit.getScheduler().runTaskLater(plugin, () -> { if (p.isOnline()) manager.open(p, after); }, 10L);
                return false;
            }
            case "PORTAL_TELEPORT" -> {
                var portal = plugin.portals().get(v.get("portal_name"));
                if (portal == null || !p.hasPermission("sourcewarp.admin.tp")) return true;
                var w = Bukkit.getWorld(portal.world);
                if (w == null) return true;
                LocationData loc = new LocationData(portal.world, (portal.minX + portal.maxX) / 2.0 + 0.5, portal.minY,
                        (portal.minZ + portal.maxZ) / 2.0 + 0.5, p.getLocation().getYaw(), 0f);
                p.closeInventory();
                plugin.teleport().start(TeleportRequest.of(p, TeleportAction.ADMIN).name(portal.name).to(loc));
                return false;
            }
            // --------------------------------------------------------- TPA
            case "TPA_SEND" -> {
                Player target = Bukkit.getPlayerExact(a.isBlank() ? v.getOrDefault("target_name", "") : a);
                if (target == null) { plugin.notifier().error(p, "general.player-offline", "player", a); return true; }
                p.closeInventory();
                plugin.tpa().send(p, target, false);
                return false;
            }
            case "TPA_SEND_HERE" -> {
                Player target = Bukkit.getPlayerExact(a.isBlank() ? v.getOrDefault("target_name", "") : a);
                if (target == null) { plugin.notifier().error(p, "general.player-offline", "player", a); return true; }
                p.closeInventory();
                plugin.tpa().send(p, target, true);
                return false;
            }
            case "TPA_ACCEPT" -> { plugin.tpa().accept(p, a.isBlank() ? v.get("from_name") : a); refreshLater(s); }
            case "TPA_DENY" -> { plugin.tpa().deny(p, a.isBlank() ? v.get("from_name") : a); refreshLater(s); }
            case "TPA_DENY_ALL" -> { plugin.tpa().denyAll(p); refreshLater(s); }
            case "TPA_CANCEL" -> { plugin.tpa().cancel(p); refreshLater(s); }
            case "TPA_TOGGLE" -> { plugin.tpa().toggle(p); refreshLater(s); }
            case "TPA_IGNORE" -> {
                UUID target = parseUuid(v.get("from_uuid"));
                if (target != null) { plugin.tpa().ignore(p, target, v.getOrDefault("from_name", "?"), true); plugin.tpa().deny(p, v.get("from_name")); refreshLater(s); }
            }
            // ----------------------------------------------- spawn / rtp / back
            case "SPAWN_GO" -> { p.closeInventory(); plugin.spawns().teleport(p); return false; }
            case "SPAWN_SET" -> {
                String key = a.equalsIgnoreCase("world") ? SpawnService.worldKey(p.getWorld().getName()) : a.isBlank() ? "global" : a;
                plugin.spawns().set(p, key);
                refreshLater(s);
            }
            case "SPAWN_REMOVE" -> { plugin.spawns().remove(p, a.isBlank() ? v.getOrDefault("spawn_key", "") : a); refreshLater(s); }
            case "RTP_GO" -> {
                p.closeInventory();
                plugin.rtp().start(p, a.isBlank() ? null : a);
                return false;
            }
            case "RTP_TOGGLE_WORLD" -> rtpToggleWorld(s, a.isBlank() ? v.getOrDefault("rtp_world", "") : a);
            case "BACK_GO" -> { p.closeInventory(); BackTeleport.go(plugin, p, Text.parseInt(a, 1) - 1); return false; }
            // ------------------------------------------------------- settings / admin
            case "SET_LANGUAGE" -> setLanguage(s, a.isBlank() ? v.getOrDefault("lang_code", "") : a);
            case "RELOAD" -> {
                if (!p.hasPermission("sourcewarp.admin.reload")) { plugin.notifier().error(p, "general.no-permission"); return true; }
                plugin.reloadAll();
                plugin.messages().send(p, "admin.reloaded");
                return false;
            }
            default -> plugin.getLogger().warning("Menu '" + s.def.name + "': unknown action [" + tag + "]");
        }
        return true;
    }

    /** For operations whose effect lands after a database round trip: redraw a moment later. */
    private void refreshLater(MenuSession s) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            s.asyncData = null;
            s.asyncRequested = false;
            refresh(s);
        }, 4L);
    }

    // ------------------------------------------------------------------ helpers

    /**
     * Poka-yoke for paid teleports: when something costs money the player must confirm once, seeing the price first.
     * Returns true when the confirmation screen was opened (the caller must stop); false when it can proceed.
     */
    private boolean askPaid(MenuSession s, Map<String, String> v, double price, String confirmedAction) {
        if (price <= 0 || "true".equals(v.get("paid_ok")) || !plugin.config().economy().bool("confirm-paid-teleports")) return false;
        Player p = s.player;
        Map<String, String> pv = new HashMap<>(v);
        pv.put("paid_ok", "true");
        pv.put("price", plugin.economy().format(price));
        String raw = plugin.messages().raw(p, "gui.confirm.paid-teleport");
        String name = v.containsKey("warp_name") ? "warp_name" : "swarp_name";
        pv.put("confirm_message_mm", raw == null ? "" : raw.replace("\n", "<newline>"));
        pv.put("confirm_name", v.getOrDefault(name, ""));
        confirms.put(p.getUniqueId(), new Pending(List.of("[" + confirmedAction.split(" ")[0] + "]" + (confirmedAction.contains(" ") ? confirmedAction.substring(confirmedAction.indexOf(' ')) : "")), pv));
        manager.navigate(p, "confirm", List.of());
        return true;
    }

    private PlayerWarp warp(MenuSession s, Map<String, String> v) {
        PlayerWarp w = plugin.playerWarps().byId(Text.parseLong(v.getOrDefault("warp_id", ""), -1));
        if (w == null) {
            plugin.notifier().error(s.player, "menu.entity-missing");
            manager.back(s.player);
        }
        return w;
    }

    private Home home(MenuSession s, Map<String, String> v) {
        Home h = plugin.homes().find(s.player, v.getOrDefault("home_name", ""));
        if (h == null) {
            plugin.notifier().error(s.player, "menu.entity-missing");
            manager.back(s.player);
        }
        return h;
    }

    private static UUID parseUuid(String s) {
        try { return s == null ? null : UUID.fromString(s); } catch (IllegalArgumentException e) { return null; }
    }

    private Player ownerOf(String uuid) {
        UUID id = parseUuid(uuid);
        return id == null ? null : Bukkit.getPlayer(id);
    }

    private void toggleFavorite(MenuSession s, Map<String, String> v) {
        Player p = s.player;
        if (v.containsKey("warp_id")) {
            PlayerWarp w = warp(s, v);
            if (w == null) return;
            if (!p.hasPermission("sourcewarp.playerwarp.favorite")) { plugin.notifier().error(p, "general.no-permission"); return; }
            plugin.playerWarps().toggleFavorite(p, w);
            refresh(s);
        } else if (v.containsKey("swarp_key")) {
            var w = plugin.warps().get(v.get("swarp_key"));
            if (w != null) { plugin.warps().toggleFavorite(p, w); refresh(s); }
        } else if (v.containsKey("home_name")) {
            Home h = home(s, v);
            if (h != null) plugin.homes().toggleFavorite(p, h, () -> refresh(s));
        }
    }

    private void teleportTo(Player p, String spec) {
        String[] f = spec.split(";");
        if (f.length < 4) {
            plugin.getLogger().warning("TELEPORT action needs 'world;x;y;z[;yaw;pitch]', got '" + spec + "'");
            return;
        }
        LocationData d = new LocationData(f[0].trim(), Text.parseDouble(f[1], 0), Text.parseDouble(f[2], 64), Text.parseDouble(f[3], 0),
                f.length > 4 ? (float) Text.parseDouble(f[4], 0) : 0f, f.length > 5 ? (float) Text.parseDouble(f[5], 0) : 0f);
        p.closeInventory();
        plugin.teleport().start(TeleportRequest.of(p, TeleportAction.WARP).name(d.world()).to(d));
    }

    private void setLanguage(MenuSession s, String code) {
        Player p = s.player;
        code = code.toLowerCase(Locale.ROOT);
        if (!plugin.setPlayerLanguage(p, code)) { plugin.notifier().error(p, "general.unknown-language", "language", code); return; }
        plugin.notifier().success(p, "general.language-set", "language", code);
        refresh(s);
    }

    private void rtpToggleWorld(MenuSession s, String world) {
        Player p = s.player;
        if (!p.hasPermission("sourcewarp.admin.rtp")) { plugin.notifier().error(p, "general.no-permission"); return; }
        if (Bukkit.getWorld(world) == null) { plugin.notifier().error(p, "teleport.world-missing"); return; }
        List<String> list = new ArrayList<>(plugin.rtp().enabledWorlds());
        if (!list.removeIf(w -> w.equalsIgnoreCase(world))) list.add(world);
        if (plugin.config().teleport().setAndSave("rtp.enabled-worlds", list)) {
            plugin.audit(p, "RTP_WORLDS", String.join(",", list));
            refresh(s);
        } else {
            plugin.notifier().error(p, "admin.config-save-failed");
        }
    }

    // ----------------------------------------------------------- filters / sort

    private void setFilter(MenuSession s, String a) {
        Player p = s.player;
        WarpQuery q = manager.queryOf(p);
        String[] parts = a.split("\\s+", 2);
        String kind = parts[0].toLowerCase(Locale.ROOT);
        String value = parts.length > 1 ? parts[1].trim() : "";
        switch (kind) {
            case "category" -> q.category = value.equalsIgnoreCase("all") || value.isBlank() ? "" : Text.key(value);
            case "stars" -> q.minStars = value.equalsIgnoreCase("next") ? (q.minStars + 1) % 6
                    : value.equalsIgnoreCase("all") || value.isBlank() ? 0 : Math.max(0, Math.min(5, Text.parseInt(value, 0)));
            case "price" -> applyPrice(q, value);
            case "owner" -> {
                if (value.equalsIgnoreCase("all") || value.isBlank()) { q.ownerName = ""; q.owner = null; }
                else if (value.equalsIgnoreCase("me")) { q.owner = p.getUniqueId(); q.ownerName = ""; }
                else { q.ownerName = Text.sanitize(value, 16); q.owner = null; }
            }
            case "favorites" -> {
                boolean serverList = s.def.content != null && "SERVER_WARPS".equals(s.def.content.source);
                var data = plugin.players().get(p.getUniqueId());
                boolean cur = serverList ? data.serverFavoritesOnly : q.favoritesOnly;
                boolean next = value.equalsIgnoreCase("on") || (!value.equalsIgnoreCase("off") && !cur);
                if (serverList) data.serverFavoritesOnly = next; else q.favoritesOnly = next;
            }
            case "search" -> q.search = value.equals("-") ? "" : Text.sanitize(value, 40);
            case "clear" -> {
                q.search = ""; q.category = ""; q.freeOnly = false; q.minStars = 0; q.minPrice = 0; q.maxPrice = Double.MAX_VALUE; q.favoritesOnly = false;
                plugin.players().get(p.getUniqueId()).serverFavoritesOnly = false;
                if (!s.def.mode.equalsIgnoreCase("mine")) { q.owner = null; }
                q.ownerName = "";
            }
            default -> { plugin.getLogger().warning("Menu '" + s.def.name + "': unknown filter '" + kind + "'"); return; }
        }
        s.page = 0;
        plugin.notifier().sounds().play(p, "select-category");
        refresh(s);
    }

    private static void applyPrice(WarpQuery q, String value) {
        q.freeOnly = false; q.minPrice = 0; q.maxPrice = Double.MAX_VALUE;
        String v = value.toLowerCase(Locale.ROOT).trim();
        if (v.isEmpty() || v.equals("all")) return;
        if (v.equals("free")) { q.freeOnly = true; return; }
        if (v.equals("paid")) { q.minPrice = 0.01; return; }
        int dash = v.indexOf('-');
        if (dash > 0) {
            q.minPrice = Math.max(0, Text.parseDouble(v.substring(0, dash), 0));
            String hi = v.substring(dash + 1).trim();
            q.maxPrice = hi.isEmpty() ? Double.MAX_VALUE : Text.parseDouble(hi, Double.MAX_VALUE);
        } else {
            q.maxPrice = Text.parseDouble(v, Double.MAX_VALUE);
        }
    }

    private void setSort(MenuSession s, String a) {
        WarpQuery q = manager.queryOf(s.player);
        String v = a.trim().toLowerCase(Locale.ROOT);
        switch (v) {
            case "toggle-order", "order" -> q.ascending = !q.ascending;
            case "next" -> q.sort = q.sort.next();
            default -> {
                WarpQuery.Sort sort = WarpQuery.Sort.parse(v, null);
                if (sort == null) { plugin.getLogger().warning("Menu '" + s.def.name + "': unknown sort '" + a + "'"); return; }
                if (sort == q.sort) q.ascending = !q.ascending; else { q.sort = sort; q.ascending = false; }
            }
        }
        s.page = 0;
        plugin.notifier().sounds().play(s.player, "click");
        refresh(s);
    }

    // ------------------------------------------------------------------ prompts

    private void startPrompt(MenuSession s, String kind, Map<String, String> v) {
        Player p = s.player;
        UUID id = p.getUniqueId();
        Prompt prompt = new Prompt(kind, new HashMap<>(v), manager.frameOf(s));
        prompts.put(id, prompt);
        s.keepHistory = true;
        p.closeInventory();
        String key = "prompt." + kind;
        plugin.messages().sendVars(p, plugin.messages().raw(p, key) != null ? key : "prompt.generic", v);
        plugin.messages().send(p, "prompt.cancel-hint");
        int seconds = plugin.config().main().integer("menus.prompt-timeout-seconds", 5, 300);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (prompts.get(id) != prompt) return;
            prompts.remove(id);
            if (p.isOnline()) {
                plugin.messages().send(p, "prompt.timeout");
                manager.reopen(p, prompt.returnTo());
            }
        }, seconds * 20L);
    }

    /** Runs on the main thread with the text the player typed. */
    void completePrompt(Player p, String text) {
        Prompt pr = prompts.remove(p.getUniqueId());
        if (pr == null || !p.isOnline()) return;
        String t = text.trim();
        Runnable back = () -> { if (p.isOnline()) manager.reopen(p, pr.returnTo()); };
        if (t.isEmpty() || t.equalsIgnoreCase("cancel") || t.equalsIgnoreCase("cancelar")) {
            plugin.messages().send(p, "prompt.cancelled");
            back.run();
            return;
        }
        Map<String, String> v = pr.vars();
        switch (pr.kind()) {
            case "pwarp-create" -> plugin.playerWarps().create(p, t, w -> manager.open(p, "warp-manage", String.valueOf(w.id)));
            case "pwarp-rename" -> withWarp(p, v, back, w -> plugin.playerWarps().rename(p, w, t, back));
            case "pwarp-describe" -> withWarp(p, v, back, w -> plugin.playerWarps().describe(p, w, t, back));
            case "pwarp-price" -> withWarp(p, v, back, w -> {
                double price = Text.parseDouble(t, -1);
                if (price < 0) { plugin.notifier().error(p, "warp.invalid-value", "property", "price"); back.run(); return; }
                plugin.playerWarps().setPrice(p, w, price, back);
            });
            case "home-create" -> plugin.homes().set(p, t, h -> manager.open(p, "home-manage", h.name));
            case "home-rename" -> {
                Home h = plugin.homes().find(p, v.getOrDefault("home_name", ""));
                if (h == null) { plugin.notifier().error(p, "menu.entity-missing"); back.run(); }
                else plugin.homes().rename(p, h, t, () -> manager.open(p, "home-manage", plugin.homes().cleanName(t)));
            }
            case "home-describe" -> {
                Home h = plugin.homes().find(p, v.getOrDefault("home_name", ""));
                if (h == null) { plugin.notifier().error(p, "menu.entity-missing"); back.run(); }
                else plugin.homes().describe(p, h, t, back);
            }
            case "search" -> { WarpQuery q = manager.queryOf(p); q.search = t.equals("-") ? "" : Text.sanitize(t, 40); back.run(); }
            case "owner" -> {
                WarpQuery q = manager.queryOf(p);
                q.ownerName = t.equals("-") ? "" : Text.sanitize(t, 16);
                q.owner = null;
                back.run();
            }
            case "price" -> { applyPrice(manager.queryOf(p), t); back.run(); }
            case "spawn-group" -> { plugin.spawns().set(p, SpawnService.groupKey(Text.sanitize(t, 24))); back.run(); }
            case "rtp-min", "rtp-max" -> {
                if (!p.hasPermission("sourcewarp.admin.rtp")) { plugin.notifier().error(p, "general.no-permission"); back.run(); return; }
                int n = Text.parseInt(t, -1);
                String world = v.getOrDefault("rtp_world", "");
                if (n < 0 || n > 1_000_000 || Bukkit.getWorld(world) == null) { plugin.notifier().error(p, "warp.invalid-value", "property", pr.kind()); back.run(); return; }
                var cur = plugin.rtp().settings(Bukkit.getWorld(world));
                if (pr.kind().equals("rtp-min") ? n >= cur.max() : n <= cur.min()) { // min must stay below max
                    plugin.notifier().error(p, "rtp.radius-order", "min", String.valueOf(pr.kind().equals("rtp-min") ? n : cur.min()), "max", String.valueOf(pr.kind().equals("rtp-min") ? cur.max() : n));
                    back.run();
                    return;
                }
                String path = "rtp.worlds." + world + (pr.kind().equals("rtp-min") ? ".min-radius" : ".max-radius");
                if (plugin.config().teleport().setAndSave(path, n)) plugin.audit(p, "RTP_RADIUS", path + "=" + n);
                else plugin.notifier().error(p, "admin.config-save-failed");
                back.run();
            }
            default -> {
                if (pr.kind().startsWith("portal-")) { portalPrompt(p, pr.kind(), v, t, back); return; }
                plugin.getLogger().warning("Unknown prompt kind '" + pr.kind() + "'");
                back.run();
            }
        }
    }

    /** portal-&lt;property&gt; prompts: the typed text becomes the value of that portal property (validated by the service). */
    private void portalPrompt(Player p, String kind, Map<String, String> v, String text, Runnable back) {
        String prop = kind.substring("portal-".length());
        String value = text;
        if (prop.startsWith("cmd-add-")) { // portal-cmd-add-console etc.: the button fixes the command type
            value = prop.substring("cmd-add-".length()).toUpperCase(Locale.ROOT) + " " + text;
            prop = "cmd-add";
        }
        if (!plugin.portals().edit(p, v.getOrDefault("portal_name", ""), prop, value, back)) back.run();
    }

    private void withWarp(Player p, Map<String, String> v, Runnable back, java.util.function.Consumer<PlayerWarp> then) {
        PlayerWarp w = plugin.playerWarps().byId(Text.parseLong(v.getOrDefault("warp_id", ""), -1));
        if (w == null) { plugin.notifier().error(p, "menu.entity-missing"); back.run(); return; }
        then.accept(w);
    }

    /** Used by the unit tests and tooling: the action tags this executor understands. */
    public static final Set<String> KNOWN_ACTIONS = MenuCatalog.KNOWN_ACTIONS;
}
