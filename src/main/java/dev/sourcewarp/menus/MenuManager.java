package dev.sourcewarp.menus;

import dev.sourcewarp.core.SourceWarpPlugin;
import dev.sourcewarp.integrations.PapiBridge;
import dev.sourcewarp.messages.Categories;
import dev.sourcewarp.model.Home;
import dev.sourcewarp.model.PlayerWarp;
import dev.sourcewarp.model.ServerWarp;
import dev.sourcewarp.playerwarps.PlayerWarpService;
import dev.sourcewarp.playerwarps.WarpQuery;
import dev.sourcewarp.util.Conditions;
import dev.sourcewarp.util.Text;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Loads menu definitions from {@code plugins/SourceWarp/menus/*.yml}, renders them into inventories and routes clicks
 * to {@link MenuActions}. All of this runs on the main thread; database-backed sources (reports, transactions, activity)
 * load asynchronously and show the menu's "loading" item meanwhile. Everything else comes from in-memory caches, so
 * opening a menu never touches the database.
 */
public final class MenuManager implements Listener {
    /** Menus shipped in the jar. Missing files are copied to disk on load so admins can edit them. */
    public static final List<String> DEFAULT_MENUS = MenuCatalog.DEFAULT_MENUS;

    private static final int MAX_HISTORY = 20;
    private static final long CLICK_GAP_MS = 120;

    final SourceWarpPlugin plugin;
    final MenuVars vars;
    final MenuActions actions;

    private volatile Map<String, MenuDefinition> menus = Map.of();
    private final Map<UUID, MenuSession> open = new HashMap<>();
    private final Map<UUID, Deque<MenuSession.Frame>> history = new HashMap<>();
    private final Map<UUID, WarpQuery> queries = new HashMap<>();
    private final Map<UUID, Long> lastClick = new HashMap<>();
    private final Set<String> warned = new HashSet<>();

    public MenuManager(SourceWarpPlugin plugin) {
        this.plugin = plugin;
        this.vars = new MenuVars(plugin);
        this.actions = new MenuActions(plugin, this);
    }

    // ------------------------------------------------------------------ loading

    /** Reads every menu file. If none parses, the previous set stays active. A broken file only loses that menu. */
    public void load() {
        File dir = new File(plugin.getDataFolder(), "menus");
        if (!dir.exists() && !dir.mkdirs()) plugin.getLogger().warning("Could not create the menus folder");
        for (String n : DEFAULT_MENUS) {
            if (!new File(dir, n + ".yml").exists()) plugin.saveResource("menus/" + n + ".yml", false);
        }
        File[] files = dir.listFiles((d, n) -> n.endsWith(".yml"));
        Map<String, YamlConfiguration> raw = new LinkedHashMap<>();
        if (files != null) {
            java.util.Arrays.sort(files);
            for (File f : files) {
                YamlConfiguration y = new YamlConfiguration();
                try {
                    y.load(f);
                    raw.put(f.getName().substring(0, f.getName().length() - 4), y);
                } catch (Exception e) {
                    plugin.getLogger().severe("menus/" + f.getName() + " is not valid YAML and was skipped: " + e.getMessage());
                }
            }
        }
        Map<String, MenuDefinition> parsed = new HashMap<>();
        for (String name : raw.keySet()) resolve(name, raw, parsed, new HashSet<>());
        if (parsed.isEmpty()) {
            plugin.getLogger().severe("No menu could be loaded; keeping the previous menus.");
            return;
        }
        closeAll();
        menus = parsed;
        int problems = 0;
        for (MenuDefinition d : parsed.values()) {
            for (String p : d.problems) { plugin.getLogger().warning("menus/" + d.name + ".yml: " + p); problems++; }
        }
        plugin.getLogger().info("Loaded " + parsed.size() + " menus" + (problems > 0 ? " (" + problems + " warnings)" : "") + ".");
    }

    private MenuDefinition resolve(String name, Map<String, YamlConfiguration> raw, Map<String, MenuDefinition> parsed, Set<String> chain) {
        MenuDefinition done = parsed.get(name);
        if (done != null) return done;
        YamlConfiguration y = raw.get(name);
        if (y == null) return null;
        if (!chain.add(name)) {
            plugin.getLogger().warning("menus/" + name + ".yml: circular 'extends' chain; ignoring the inheritance");
            return null;
        }
        MenuDefinition parent = null;
        String ext = y.getString("extends");
        if (ext != null && !ext.isBlank()) {
            parent = resolve(ext.trim(), raw, parsed, chain);
            if (parent == null) plugin.getLogger().warning("menus/" + name + ".yml: 'extends: " + ext + "' not found");
        }
        MenuDefinition def = MenuDefinition.parse(name, y, parent);
        parsed.put(name, def);
        chain.remove(name);
        return def;
    }

    public boolean has(String name) { return menus.containsKey(name); }
    public List<String> names() { return new ArrayList<>(menus.keySet()); }
    public MenuSession current(Player p) { return open.get(p.getUniqueId()); }
    /** Placeholder maps for entities (used by chat messages that show the same data as a menu). */
    public MenuVars variables() { return vars; }

    /** Closes every open menu (reload / disable). */
    public void closeAll() {
        for (MenuSession s : new ArrayList<>(open.values())) {
            s.replaced = true; // no close-actions while shutting down
            cancelAnimation(s);
            if (s.player.isOnline()) s.player.closeInventory();
        }
        open.clear();
        history.clear();
    }

    public void forget(UUID id) {
        MenuSession s = open.remove(id);
        if (s != null) { s.replaced = true; cancelAnimation(s); }
        history.remove(id);
        queries.remove(id);
        lastClick.remove(id);
        actions.forget(id);
    }

    // ---------------------------------------------------------------- navigation

    /** Opens a menu from a command or API call; clears the navigation history. */
    public void open(Player p, String menu, String... args) {
        history.remove(p.getUniqueId());
        show(p, menu, List.of(args), 0, null, false);
    }

    /** Opens a list menu with a pre-configured query (used by /pwarp search and similar commands). */
    public void openWithQuery(Player p, String menu, java.util.function.Consumer<WarpQuery> setup) {
        history.remove(p.getUniqueId());
        WarpQuery q = plugin.playerWarps().newQuery();
        setup.accept(q);
        show(p, menu, List.of(), 0, q, false);
    }

    /** OPEN_MENU: remembers the current menu so BACK can return to it. */
    void navigate(Player p, String menu, List<String> args) { show(p, menu, args, 0, null, true); }

    void back(Player p) {
        Deque<MenuSession.Frame> st = history.get(p.getUniqueId());
        if (st == null || st.isEmpty()) { p.closeInventory(); return; }
        MenuSession.Frame f = st.pop();
        show(p, f.menu(), f.args(), f.page(), f.query(), false);
    }

    /** Re-opens the menu the player is looking at (used after a chat prompt or a changed entity). */
    void reopen(Player p, MenuSession.Frame f) { show(p, f.menu(), f.args(), f.page(), f.query(), false); }

    MenuSession.Frame frameOf(MenuSession s) { return new MenuSession.Frame(s.def.name, s.args, s.page, s.query); }

    private void show(Player p, String name, List<String> args, int page, WarpQuery query, boolean push) {
        MenuDefinition def = menus.get(name);
        if (def == null) { plugin.notifier().error(p, "menu.not-found", "menu", name); return; }
        UUID id = p.getUniqueId();
        Map<String, String> base = vars.base(p);
        if (!Conditions.evaluate(Text.replace(def.openRequirement, base), p::hasPermission)) {
            denyWith(p, def.denyMessage, base);
            return;
        }
        MenuSession s = new MenuSession(def, p, args == null ? List.of() : args);
        s.page = Math.max(0, page);
        if (!resolveContext(s)) { plugin.notifier().error(p, "menu.entity-missing"); return; }
        if (!def.mode.isBlank()) {
            s.query = query != null ? query : newQuery(p, def.mode);
            queries.put(id, s.query);
        }
        MenuSession old = open.get(id);
        if (old != null) {
            if (push) pushFrame(id, frameOf(old));
            old.replaced = true;
            cancelAnimation(old);
        }
        open.put(id, s);
        render(s);
        if (s.inventory == null) { open.remove(id); return; } // render failed and reported
        p.openInventory(s.inventory);
        plugin.notifier().sounds().play(p, def.openSound);
        if (!def.openActions.isEmpty()) actions.run(s, def.openActions, MenuVars.merge(base, s.ctx));
        startAnimation(s);
    }

    private void pushFrame(UUID id, MenuSession.Frame f) {
        Deque<MenuSession.Frame> st = history.computeIfAbsent(id, k -> new ArrayDeque<>());
        st.push(f);
        while (st.size() > MAX_HISTORY) st.removeLast();
    }

    void denyWith(Player p, String messageOrKey, Map<String, String> v) {
        if (messageOrKey == null || messageOrKey.isBlank()) messageOrKey = "general.no-permission";
        if (messageOrKey.startsWith("@")) messageOrKey = messageOrKey.substring(1);
        if (plugin.messages().raw(p, messageOrKey) != null) {
            plugin.messages().sendVars(p, messageOrKey, v);
        } else {
            p.sendMessage(plugin.messages().renderText(plugin.messages().languageOf(p), messageOrKey, v));
        }
        plugin.notifier().sounds().play(p, "error");
    }

    // -------------------------------------------------------------------- state

    /** Browse state of the list the player is using; created on demand for filter menus opened without a list. */
    WarpQuery queryOf(Player p) {
        MenuSession s = open.get(p.getUniqueId());
        if (s != null && s.query != null) return s.query;
        return queries.computeIfAbsent(p.getUniqueId(), k -> plugin.playerWarps().newQuery());
    }

    private WarpQuery newQuery(Player p, String mode) {
        WarpQuery q = plugin.playerWarps().newQuery();
        switch (mode.toLowerCase(Locale.ROOT)) {
            case "recent" -> q.sort = WarpQuery.Sort.RECENT;
            case "rated" -> q.sort = WarpQuery.Sort.RATING;
            case "favorites" -> q.sort = WarpQuery.Sort.NAME;
            case "mine" -> { q.owner = p.getUniqueId(); q.sort = WarpQuery.Sort.RECENT; }
            case "admin" -> q.sort = WarpQuery.Sort.RECENT;
            default -> q.sort = WarpQuery.Sort.RANKING;
        }
        return q;
    }

    private boolean resolveContext(MenuSession s) {
        String src = s.def.contextSource;
        if (src == null || src.isBlank()) return true;
        Player p = s.player;
        String key = s.arg(0);
        switch (src.toUpperCase(Locale.ROOT)) {
            case "PLAYER_WARP" -> {
                PlayerWarp w = plugin.playerWarps().byId(Text.parseLong(key, -1));
                if (w == null || !(plugin.playerWarps().canManage(p, w) || w.visible())) return false;
                s.ctx = vars.playerWarp(p, w);
                s.ctx.put("can_manage", String.valueOf(plugin.playerWarps().canManage(p, w)));
            }
            case "HOME" -> {
                Home h = plugin.homes().find(p, key);
                if (h == null) return false;
                s.ctx = vars.home(p, h);
            }
            case "SERVER_WARP" -> {
                ServerWarp w = plugin.warps().get(key);
                if (w == null) return false;
                s.ctx = vars.serverWarp(p, w);
            }
            case "PORTAL" -> {
                var portal = plugin.portals().get(key);
                if (portal == null) return false;
                s.ctx = vars.portal(p, portal);
            }
            default -> {
                warnOnce("context:" + s.def.name, "menus/" + s.def.name + ".yml: unknown context '" + src + "'");
                return false;
            }
        }
        return true;
    }

    private void warnOnce(String key, String msg) {
        if (warned.add(key)) plugin.getLogger().warning(msg);
    }

    // ----------------------------------------------------------------- rendering

    /** Rebuilds the inventory contents of a session. Never throws: a broken item is skipped and reported once. */
    void render(MenuSession s) {
        Player p = s.player;
        try {
            if (!resolveContext(s)) {
                s.replaced = true;
                cancelAnimation(s);
                open.remove(p.getUniqueId(), s);
                if (s.inventory != null) p.closeInventory();
                plugin.notifier().error(p, "menu.entity-missing");
                s.inventory = null;
                return;
            }
            MenuDefinition def = s.def;
            Map<String, String> base = MenuVars.merge(vars.base(p), s.ctx);
            List<Supplier<Map<String, String>>> entries = List.of();
            boolean loading = false;
            if (def.content != null) {
                loading = isAsync(def.content.source) && s.asyncData == null;
                entries = loading ? List.of() : contentEntries(s);
                if (loading) requestAsync(s);
            }
            int per = def.content == null ? 1 : def.content.slots.size();
            s.pages = WarpQuery.pageCount(entries.size(), per);
            if (s.page >= s.pages) s.page = s.pages - 1;
            if (s.page < 0) s.page = 0;
            base.put("page", String.valueOf(s.page + 1));
            base.put("pages", String.valueOf(s.pages));
            base.put("total", String.valueOf(entries.size()));
            addQueryVars(p, s, base, entries.size());

            if (s.inventory == null) s.inventory = Bukkit.createInventory(s, def.size, text(p, def.title, base));
            var inv = s.inventory;
            inv.clear();
            s.bound.clear();

            if (def.fill != null) {
                ItemStack filler = build(p, def.fill, base);
                for (int i = 0; i < def.size; i++) inv.setItem(i, filler.clone());
            }
            for (MenuDefinition.ItemDef item : def.items.values()) {
                if (!Conditions.evaluate(Text.replace(item.viewRequirement, base), p::hasPermission)) continue;
                ItemStack stack = build(p, item, base);
                for (int slot : item.slots) {
                    if (slot < 0 || slot >= def.size) continue;
                    inv.setItem(slot, stack.clone());
                    s.bound.put(slot, new MenuSession.Bound(item, base));
                }
            }
            if (def.content != null) renderContent(s, base, entries, loading);
        } catch (RuntimeException e) {
            plugin.getLogger().log(java.util.logging.Level.WARNING, "Could not render menu '" + s.def.name + "'", e);
            if (s.inventory == null) plugin.notifier().error(p, "menu.render-failed");
        }
    }

    private void renderContent(MenuSession s, Map<String, String> base, List<Supplier<Map<String, String>>> entries, boolean loading) {
        Player p = s.player;
        MenuDefinition.ContentDef c = s.def.content;
        var inv = s.inventory;
        if (loading) {
            if (c.loading != null) inv.setItem(c.slots.get(0), build(p, c.loading, base));
            return;
        }
        if (entries.isEmpty()) {
            if (c.empty != null) {
                int slot = c.slots.get(0);
                inv.setItem(slot, build(p, c.empty, base));
                s.bound.put(slot, new MenuSession.Bound(c.empty, base));
            }
            return;
        }
        List<Supplier<Map<String, String>>> pageEntries = WarpQuery.page(entries, s.page, c.slots.size());
        for (int i = 0; i < pageEntries.size(); i++) {
            Map<String, String> v = MenuVars.merge(base, pageEntries.get(i).get());
            int slot = c.slots.get(i);
            inv.setItem(slot, build(p, c.template, v));
            s.bound.put(slot, new MenuSession.Bound(c.template, v));
        }
    }

    private void addQueryVars(Player p, MenuSession s, Map<String, String> v, int results) {
        WarpQuery q = s.query != null ? s.query : queries.get(p.getUniqueId());
        if (q == null) return;
        String all = tr(p, "menu.all");
        Categories.Category cat = q.category == null || q.category.isBlank() ? null : plugin.categories().player(q.category);
        v.put("filter_category_mm", cat == null ? all : cat.name(plugin.messages().languageOf(p)));
        v.put("filter_search", q.search == null || q.search.isBlank() ? "-" : q.search);
        v.put("filter_owner", q.ownerName == null || q.ownerName.isBlank() ? (q.owner != null ? p.getName() : "-") : q.ownerName);
        String price = q.freeOnly ? tr(p, "menu.price.free")
                : q.minPrice > 0 || q.maxPrice < Double.MAX_VALUE
                ? Text.formatNumber(q.minPrice) + " - " + (q.maxPrice == Double.MAX_VALUE ? "∞" : Text.formatNumber(q.maxPrice))
                : all;
        v.put("filter_price", price);
        v.put("filter_stars", q.minStars <= 0 ? all : Text.stars(q.minStars, 5) + " +");
        v.put("filter_stars_n", String.valueOf(q.minStars));
        v.put("sort_mm", tr(p, "menu.sort." + q.sort.name().toLowerCase(Locale.ROOT)));
        v.put("sort_key", q.sort.name());
        v.put("order_mm", tr(p, q.ascending ? "menu.order.asc" : "menu.order.desc"));
        v.put("results", String.valueOf(results));
        v.put("filters_active", String.valueOf(cat != null || (q.search != null && !q.search.isBlank()) || q.freeOnly || q.minStars > 0
                || q.minPrice > 0 || q.maxPrice < Double.MAX_VALUE || (q.ownerName != null && !q.ownerName.isBlank())));
    }

    // ----------------------------------------------------------- content sources

    private static boolean isAsync(String source) {
        return source.equals("REPORTS") || source.equals("TRANSACTIONS") || source.equals("ACTIVITY");
    }

    private void requestAsync(MenuSession s) {
        if (s.asyncRequested) return;
        s.asyncRequested = true;
        Player p = s.player;
        java.util.concurrent.CompletableFuture<? extends List<?>> f = switch (s.def.content.source) {
            case "REPORTS" -> plugin.storage().reports.list(dev.sourcewarp.model.Report.Status.OPEN, 200);
            case "TRANSACTIONS" -> plugin.storage().transactions.recent(
                    "all".equalsIgnoreCase(s.arg(0)) && p.hasPermission("sourcewarp.admin.transactions") ? null : p.getUniqueId(), 100);
            default -> plugin.storage().activity.recent(100);
        };
        f.whenComplete((list, ex) -> plugin.sync(() -> {
            if (open.get(p.getUniqueId()) != s) return; // closed or replaced meanwhile
            s.asyncData = ex != null || list == null ? List.of() : list;
            render(s);
        }));
    }

    /** Variables are built lazily so only the visible page pays for them. */
    private List<Supplier<Map<String, String>>> contentEntries(MenuSession s) {
        Player p = s.player;
        String source = s.def.content.source;
        List<Supplier<Map<String, String>>> out = new ArrayList<>();
        switch (source) {
            case "PLAYER_WARPS" -> {
                WarpQuery q = s.query != null ? s.query : queryOf(p);
                if ("favorites".equalsIgnoreCase(s.def.mode)) {
                    q.onlyIds = new HashSet<>(plugin.players().get(p.getUniqueId()).favorites);
                }
                List<PlayerWarp> list = "admin".equalsIgnoreCase(s.def.mode) && p.hasPermission("sourcewarp.admin.playerwarps")
                        ? q.run(plugin.playerWarps().all(), true) : plugin.playerWarps().run(p, q);
                for (PlayerWarp w : list) out.add(() -> vars.playerWarp(p, w));
            }
            case "SERVER_WARPS" -> {
                List<ServerWarp> list = new ArrayList<>(plugin.warps().visibleTo(p));
                String cat = s.arg(0);
                if (!cat.isBlank()) list.removeIf(w -> !w.category.equalsIgnoreCase(cat));
                list.sort(Comparator.comparing((ServerWarp w) -> !w.featured).thenComparing(w -> w.name));
                for (ServerWarp w : list) out.add(() -> vars.serverWarp(p, w));
            }
            case "HOMES" -> {
                Player owner = p;
                if (!s.arg(0).isBlank() && p.hasPermission("sourcewarp.admin.homes")) {
                    try {
                        Player t = Bukkit.getPlayer(UUID.fromString(s.arg(0)));
                        if (t != null) owner = t;
                    } catch (IllegalArgumentException ignored) {
                        // fall back to the viewer's own homes
                    }
                }
                List<Home> list = new ArrayList<>(plugin.homes().homesOf(owner));
                list.sort(Comparator.comparing((Home h) -> !h.favorite).thenComparing(h -> h.name.toLowerCase(Locale.ROOT)));
                final Player ownerFinal = owner;
                for (Home h : list) out.add(() -> {
                    Map<String, String> m = vars.home(p, h);
                    m.put("home_owner", ownerFinal.getName());
                    m.put("home_owner_uuid", ownerFinal.getUniqueId().toString());
                    return m;
                });
            }
            case "TPA_INCOMING" -> plugin.tpa().incomingFor(p).forEach(r -> out.add(() -> vars.tpa(p, r)));
            case "PLAYERS" -> {
                List<Player> online = new ArrayList<>(Bukkit.getOnlinePlayers());
                online.removeIf(o -> o.equals(p) || !p.canSee(o));
                online.sort(Comparator.comparing(o -> o.getName().toLowerCase(Locale.ROOT)));
                for (Player o : online) out.add(() -> {
                    Map<String, String> m = new HashMap<>();
                    m.put("target_name", o.getName());
                    m.put("target_uuid", o.getUniqueId().toString());
                    m.put("target_world", o.getWorld().getName());
                    return m;
                });
            }
            case "CATEGORIES" -> plugin.categories().allPlayer().forEach(c -> out.add(() -> vars.category(p, c)));
            case "SERVER_CATEGORIES" -> plugin.categories().allServer().forEach(c -> out.add(() -> {
                Map<String, String> m = new HashMap<>();
                m.put("category_key", c.key());
                m.put("category_name_mm", c.name(plugin.messages().languageOf(p)));
                m.put("icon", c.icon());
                return m;
            }));
            case "PORTALS" -> plugin.portals().all().stream().sorted(Comparator.comparing(x -> x.name))
                    .forEach(x -> out.add(() -> vars.portal(p, x)));
            case "PORTAL_PARTICLES" -> {
                for (String key : plugin.portals().allowedParticleKeys()) out.add(() -> {
                    Map<String, String> m = new HashMap<>();
                    m.put("particle_key", key);
                    m.put("particle_name", key.replace('_', ' '));
                    m.put("portal_name", s.arg(0));
                    return m;
                });
            }
            case "PORTAL_SOUNDS" -> {
                for (String key : plugin.portals().soundPresetKeys()) out.add(() -> {
                    Map<String, String> m = new HashMap<>();
                    m.put("sound_key", key);
                    m.put("portal_name", s.arg(0));
                    return m;
                });
            }
            case "PORTAL_COMMANDS" -> {
                var portal = plugin.portals().get(s.arg(0));
                if (portal != null) {
                    int i = 0;
                    for (var c : portal.commands) {
                        final int index = ++i;
                        out.add(() -> {
                            Map<String, String> m = new HashMap<>();
                            m.put("cmd_index", String.valueOf(index));
                            m.put("cmd_type", c.type().name());
                            m.put("cmd_text", Text.sanitize(c.command(), 60));
                            m.put("portal_name", portal.name);
                            return m;
                        });
                    }
                }
            }
            case "SPAWNS" -> new java.util.TreeMap<>(plugin.spawns().all()).forEach((k, loc) -> out.add(() -> {
                Map<String, String> m = new HashMap<>();
                m.put("spawn_key", k);
                m.put("spawn_location", loc.shortText());
                return m;
            }));
            case "RTP_WORLDS" -> {
                for (org.bukkit.World w : Bukkit.getWorlds()) {
                    out.add(() -> {
                        var set = plugin.rtp().settings(w);
                        boolean enabled = plugin.rtp().enabledWorlds().stream().anyMatch(x -> x.equalsIgnoreCase(w.getName()));
                        Map<String, String> m = new HashMap<>();
                        m.put("rtp_world", w.getName());
                        m.put("rtp_enabled", String.valueOf(enabled));
                        m.put("rtp_status_mm", tr(p, enabled ? "menu.status.enabled" : "menu.status.disabled"));
                        m.put("rtp_min", String.valueOf(set.min()));
                        m.put("rtp_max", String.valueOf(set.max()));
                        m.put("rtp_center", Math.round(set.centerX()) + ", " + Math.round(set.centerZ()));
                        return m;
                    });
                }
            }
            case "BACK_HISTORY" -> {
                var list = plugin.back().history(p);
                for (int i = 0; i < list.size(); i++) {
                    final int index = i;
                    var e = list.get(i);
                    out.add(() -> {
                        Map<String, String> m = new HashMap<>();
                        m.put("back_index", String.valueOf(index + 1));
                        m.put("back_location", e.location().shortText());
                        m.put("back_reason_mm", tr(p, "menu.back.reason." + e.reason().toLowerCase(Locale.ROOT)));
                        m.put("back_ago", Text.formatDuration((System.currentTimeMillis() - e.timestamp()) / 1000));
                        return m;
                    });
                }
            }
            case "LANGUAGES" -> {
                List<String> langs = new ArrayList<>(plugin.messages().availableLanguages());
                java.util.Collections.sort(langs);
                for (String l : langs) out.add(() -> {
                    Map<String, String> m = new HashMap<>();
                    m.put("lang_code", l);
                    String n = plugin.messages().raw(l, "language-name");
                    m.put("lang_name_mm", n == null ? l : n);
                    m.put("lang_current", String.valueOf(l.equals(plugin.messages().languageOf(p))));
                    return m;
                });
            }
            case "REPORTS" -> {
                for (Object o : s.asyncData) out.add(() -> vars.report(p, (dev.sourcewarp.model.Report) o));
            }
            case "TRANSACTIONS" -> {
                for (Object o : s.asyncData) out.add(() -> vars.transaction(p, (dev.sourcewarp.model.Transaction) o));
            }
            case "ACTIVITY" -> {
                for (Object o : s.asyncData) {
                    var e = (dev.sourcewarp.storage.ActivityRepository.Entry) o;
                    out.add(() -> {
                        Map<String, String> m = new HashMap<>();
                        m.put("act_time", new java.text.SimpleDateFormat("MM-dd HH:mm", Locale.ROOT).format(new java.util.Date(e.ts())));
                        m.put("act_actor", e.actorName() == null ? "console" : e.actorName());
                        m.put("act_action", e.action());
                        m.put("act_detail", e.detail() == null ? "" : e.detail());
                        return m;
                    });
                }
            }
            default -> warnOnce("source:" + source, "menus/" + s.def.name + ".yml: unknown content source '" + source + "'");
        }
        return out;
    }

    // --------------------------------------------------------------------- items

    private String tr(Player p, String key) {
        String v = plugin.messages().raw(p, key);
        return v == null ? key : v;
    }

    /** "@some.key" resolves to a language-file entry (lists become several lines); anything else is used as written. */
    private String resolveLang(Player p, String template) {
        if (template == null) return "";
        if (template.startsWith("@")) {
            String v = plugin.messages().raw(p, template.substring(1));
            if (v != null) return v;
        }
        return template;
    }

    /** Renders menu text with safe variable insertion and optional PlaceholderAPI expansion. */
    Component text(Player p, String template, Map<String, String> v) {
        String t = resolveLang(p, template);
        if (plugin.integrations().placeholderApi()) t = PapiBridge.apply(p, t);
        return plugin.messages().renderText(plugin.messages().languageOf(p), t, v);
    }

    @SuppressWarnings("deprecation") // setCustomModelData(int) exists on every 1.21.x; the component API only from 1.21.4
    ItemStack build(Player p, MenuDefinition.ItemDef def, Map<String, String> v) {
        String material = def.material, name = def.name;
        List<String> lore = def.lore;
        boolean glow = def.glow;
        for (MenuDefinition.ItemDef st : def.states) {
            if (Conditions.evaluate(Text.replace(st.stateCondition, v), p::hasPermission)) {
                if (st.hasMaterial) material = st.material;
                if (st.hasName) name = st.name;
                if (st.hasLore) lore = st.lore;
                if (st.hasGlow) glow = st.glow;
                break;
            }
        }
        String matName = Text.replace(material, v);
        Material m = PlayerWarpService.parseMaterial(matName);
        if (m == null || !m.isItem() || m.isAir()) {
            warnOnce("material:" + matName, "Menu item '" + def.key + "': unknown material '" + matName + "', using STONE");
            m = Material.STONE;
        }
        ItemStack stack = new ItemStack(m, def.amount);
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) return stack;
        if (!name.isEmpty()) meta.displayName(text(p, name, v).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE));
        else meta.displayName(Component.empty());
        if (!lore.isEmpty()) {
            List<Component> lines = new ArrayList<>();
            for (String line : lore) {
                String expanded = resolveLang(p, line);
                for (String part : expanded.split("\n", -1)) {
                    lines.add(text(p, part, v).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE));
                }
            }
            meta.lore(lines);
        }
        if (glow) meta.setEnchantmentGlintOverride(true);
        if (def.customModelData > 0) meta.setCustomModelData(def.customModelData);
        meta.addItemFlags(ItemFlag.values());
        if (meta instanceof SkullMeta skull && !def.skullOwner.isBlank()) {
            try {
                skull.setOwningPlayer(Bukkit.getOfflinePlayer(UUID.fromString(Text.replace(def.skullOwner, v).trim())));
            } catch (IllegalArgumentException ignored) {
                // not a UUID: leave the default head
            }
        }
        stack.setItemMeta(meta);
        return stack;
    }

    // ----------------------------------------------------------------- animation

    private void startAnimation(MenuSession s) {
        int interval = s.def.updateInterval;
        if (interval <= 0) return;
        int min = plugin.config().main().integer("menus.min-update-interval-ticks", 1, 1200);
        long ticks = Math.max(interval, min);
        s.animation = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!s.player.isOnline() || open.get(s.player.getUniqueId()) != s) { cancelAnimation(s); return; }
            render(s);
        }, ticks, ticks);
    }

    private void cancelAnimation(MenuSession s) {
        if (s.animation != null) { s.animation.cancel(); s.animation = null; }
    }

    // ------------------------------------------------------------------ listeners

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof MenuSession s)) return;
        e.setCancelled(true); // nothing can be taken from / put into a menu, including shift-clicks from the player inventory
        if (!(e.getWhoClicked() instanceof Player p) || !p.equals(s.player) || open.get(p.getUniqueId()) != s) return;
        if (e.getClickedInventory() == null || !e.getClickedInventory().equals(e.getView().getTopInventory())) return;
        long now = System.currentTimeMillis();
        Long last = lastClick.put(p.getUniqueId(), now);
        if (last != null && now - last < CLICK_GAP_MS) return;
        ClickKind kind = ClickKind.of(e.getClick());
        MenuSession.Bound b = s.bound.get(e.getRawSlot());
        if (kind == null || b == null) return;
        MenuDefinition.ItemDef def = b.def();
        if (!Conditions.evaluate(Text.replace(def.clickRequirement, b.vars()), p::hasPermission)) {
            denyWith(p, def.denyMessage, b.vars());
            return;
        }
        List<String> list = MenuDefinition.actionsFor(def, kind);
        if (list.isEmpty()) return;
        plugin.notifier().sounds().play(p, def.clickSound);
        actions.runClick(s, def, list, b.vars());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof MenuSession) e.setCancelled(true);
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getInventory().getHolder() instanceof MenuSession s)) return;
        cancelAnimation(s);
        if (s.replaced) return;
        UUID id = s.player.getUniqueId();
        if (open.get(id) == s) open.remove(id);
        if (!s.keepHistory) history.remove(id);
        plugin.notifier().sounds().play(s.player, s.def.closeSound);
        if (!s.def.closeActions.isEmpty()) actions.run(s, s.def.closeActions, MenuVars.merge(vars.base(s.player), s.ctx));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent e) {
        Player p = e.getPlayer();
        if (!actions.hasPrompt(p.getUniqueId())) return;
        e.setCancelled(true);
        String text = PlainTextComponentSerializer.plainText().serialize(e.message());
        Bukkit.getScheduler().runTask(plugin, () -> actions.completePrompt(p, text));
    }
}
