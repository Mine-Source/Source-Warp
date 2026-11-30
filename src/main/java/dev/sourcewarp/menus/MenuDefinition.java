package dev.sourcewarp.menus;

import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A menu parsed from YAML. Parsing never throws on bad content: problems are collected in {@link #problems} and the
 * offending item/option is skipped, so one typo cannot take the whole menu (or the plugin) down.
 */
public final class MenuDefinition {

    /** One icon. Also used for the dynamic-content template, the filler and conditional {@code states}. */
    public static final class ItemDef {
        public String key;
        public List<Integer> slots = new ArrayList<>();
        public String material = "STONE";
        public String name = "";
        public List<String> lore = new ArrayList<>();
        public boolean glow;
        public int amount = 1;
        public int customModelData;
        public String skullOwner = "";
        public String viewRequirement = "";
        public String clickRequirement = "";
        public String denyMessage = "";
        /** When non-empty a click opens the confirmation menu first and these actions run only after [CONFIRM]. */
        public List<String> confirmActions = new ArrayList<>();
        public String confirmMessage = "";
        public final Map<ClickKind, List<String>> actions = new EnumMap<>(ClickKind.class);
        public List<String> anyClickActions = new ArrayList<>();
        public String clickSound = "click";
        /** Overrides applied when {@link #stateCondition} holds (only meaningful inside {@link #states}). */
        public String stateCondition = "";
        public boolean hasMaterial, hasName, hasLore, hasGlow;
        public final List<ItemDef> states = new ArrayList<>();
    }

    public static final class ContentDef {
        public String source = "";
        public List<Integer> slots = new ArrayList<>();
        public ItemDef template;
        public ItemDef loading;
        public ItemDef empty;
    }

    public final String name;
    public String title = "<gray>Menu";
    public int size = 54;
    public int updateInterval;
    public String openRequirement = "";
    public String denyMessage = "general.no-permission";
    public String openSound = "menu-open";
    public String closeSound = "menu-close";
    public List<String> openActions = new ArrayList<>();
    public List<String> closeActions = new ArrayList<>();
    public ItemDef fill;
    public final Map<String, ItemDef> items = new LinkedHashMap<>();
    public ContentDef content;
    /** Player-warp list preset: all, popular, recent, rated, shops, recommended, favorites, mine, admin. Empty = none. */
    public String mode = "";
    /** Entity bound to the menu's first argument: PLAYER_WARP, HOME, SERVER_WARP, PORTAL. Gives every item that entity's placeholders. */
    public String contextSource = "";
    public final List<String> problems = new ArrayList<>();

    public MenuDefinition(String name) { this.name = name; }

    // ------------------------------------------------------------------- parse

    /** @param parent definition named by {@code extends} (already parsed) or null */
    public static MenuDefinition parse(String name, ConfigurationSection root, MenuDefinition parent) {
        MenuDefinition d = new MenuDefinition(name);
        if (parent != null) d.inherit(parent);
        d.title = root.getString("title", d.title);
        d.size = normalizeSize(root.getInt("size", d.size), d, "size");
        d.updateInterval = Math.max(0, root.getInt("update-interval", d.updateInterval));
        d.openRequirement = root.getString("open-requirement", d.openRequirement);
        d.denyMessage = root.getString("deny-message", d.denyMessage);
        d.openSound = root.getString("open-sound", d.openSound);
        d.closeSound = root.getString("close-sound", d.closeSound);
        d.mode = root.getString("mode", d.mode);
        d.contextSource = root.getString("context", d.contextSource);
        if (root.isList("open-actions")) d.openActions = new ArrayList<>(root.getStringList("open-actions"));
        if (root.isList("close-actions")) d.closeActions = new ArrayList<>(root.getStringList("close-actions"));

        ConfigurationSection fill = root.getConfigurationSection("fill");
        if (fill != null) d.fill = parseItem("fill", fill, d, null);

        ConfigurationSection items = root.getConfigurationSection("items");
        if (items != null) {
            for (String key : items.getKeys(false)) {
                ConfigurationSection s = items.getConfigurationSection(key);
                if (s == null) { d.problems.add("items." + key + " is not a section"); continue; }
                if (s.getBoolean("remove", false)) { d.items.remove(key); continue; }
                ItemDef item = parseItem(key, s, d, d.items.get(key));
                if (!item.slots.isEmpty()) d.items.put(key, item);
                else d.problems.add("items." + key + " has no valid slot(s) and was skipped");
            }
        }
        ConfigurationSection content = root.getConfigurationSection("content");
        if (content != null) {
            ContentDef c = new ContentDef();
            c.source = content.getString("source", "").toUpperCase(java.util.Locale.ROOT);
            c.slots = parseSlots(content.get("slots"), d, "content.slots");
            ConfigurationSection t = content.getConfigurationSection("item");
            if (t != null) c.template = parseItem("content.item", t, d, null);
            ConfigurationSection l = content.getConfigurationSection("loading");
            if (l != null) c.loading = parseItem("content.loading", l, d, null);
            ConfigurationSection e = content.getConfigurationSection("empty");
            if (e != null) c.empty = parseItem("content.empty", e, d, null);
            if (c.source.isEmpty() || c.slots.isEmpty() || c.template == null) {
                d.problems.add("content needs source, slots and item; dynamic content disabled");
            } else {
                d.content = c;
            }
        }
        return d;
    }

    private void inherit(MenuDefinition p) {
        title = p.title; size = p.size; updateInterval = p.updateInterval; openRequirement = p.openRequirement;
        denyMessage = p.denyMessage; openSound = p.openSound; closeSound = p.closeSound; fill = p.fill;
        openActions = new ArrayList<>(p.openActions); closeActions = new ArrayList<>(p.closeActions);
        items.putAll(p.items);
        content = p.content; mode = p.mode; contextSource = p.contextSource;
    }

    private static int normalizeSize(int size, MenuDefinition d, String path) {
        if (size < 9 || size > 54 || size % 9 != 0) {
            d.problems.add(path + " must be 9, 18, 27, 36, 45 or 54 (got " + size + "); using 54");
            return 54;
        }
        return size;
    }

    static List<Integer> parseSlots(Object raw, MenuDefinition d, String path) {
        List<Integer> out = new ArrayList<>();
        if (raw == null) return out;
        List<?> list = raw instanceof List<?> l ? l : List.of(raw);
        for (Object o : list) {
            String s = String.valueOf(o).trim();
            try {
                int dash = s.indexOf('-', 1);
                if (dash > 0) {
                    int a = Integer.parseInt(s.substring(0, dash).trim()), b = Integer.parseInt(s.substring(dash + 1).trim());
                    for (int i = Math.min(a, b); i <= Math.max(a, b); i++) addSlot(out, i, d, path);
                } else {
                    addSlot(out, Integer.parseInt(s), d, path);
                }
            } catch (NumberFormatException e) {
                d.problems.add(path + ": '" + s + "' is not a slot number or range");
            }
        }
        return out;
    }

    private static void addSlot(List<Integer> out, int slot, MenuDefinition d, String path) {
        if (slot < 0 || slot >= d.size) d.problems.add(path + ": slot " + slot + " is outside the inventory (size " + d.size + ")");
        else if (!out.contains(slot)) out.add(slot);
    }

    private static ItemDef parseItem(String key, ConfigurationSection s, MenuDefinition d, ItemDef base) {
        ItemDef i = new ItemDef();
        i.key = key;
        if (base != null) { // child menu overriding a parent's item keeps what it does not redefine
            i.slots = new ArrayList<>(base.slots); i.material = base.material; i.name = base.name; i.lore = new ArrayList<>(base.lore);
            i.glow = base.glow; i.amount = base.amount; i.customModelData = base.customModelData; i.skullOwner = base.skullOwner;
            i.viewRequirement = base.viewRequirement; i.clickRequirement = base.clickRequirement; i.denyMessage = base.denyMessage;
            i.confirmActions = new ArrayList<>(base.confirmActions); i.confirmMessage = base.confirmMessage; i.actions.putAll(base.actions); i.anyClickActions = new ArrayList<>(base.anyClickActions); i.clickSound = base.clickSound;
            i.states.addAll(base.states);
        }
        if (s.contains("slot") || s.contains("slots")) {
            i.slots = parseSlots(s.contains("slots") ? s.get("slots") : s.get("slot"), d, "items." + key);
        }
        if (s.contains("material")) { i.material = s.getString("material", i.material); i.hasMaterial = true; }
        if (s.contains("name")) { i.name = s.getString("name", ""); i.hasName = true; }
        if (s.contains("lore")) { i.lore = new ArrayList<>(s.getStringList("lore")); i.hasLore = true; }
        if (s.contains("glow")) { i.glow = s.getBoolean("glow"); i.hasGlow = true; }
        i.amount = Math.max(1, Math.min(64, s.getInt("amount", i.amount)));
        i.customModelData = s.getInt("custom-model-data", i.customModelData);
        i.skullOwner = s.getString("skull-owner", i.skullOwner);
        i.viewRequirement = s.getString("view-requirement", i.viewRequirement);
        i.clickRequirement = s.getString("click-requirement", i.clickRequirement);
        i.denyMessage = s.getString("deny-message", i.denyMessage);
        i.clickSound = s.getString("click-sound", i.clickSound);
        if (s.isList("confirm-actions")) i.confirmActions = new ArrayList<>(s.getStringList("confirm-actions"));
        i.confirmMessage = s.getString("confirm-message", i.confirmMessage);
        i.stateCondition = s.getString("condition", "");
        for (ClickKind k : ClickKind.values()) {
            if (s.isList(k.key)) i.actions.put(k, new ArrayList<>(s.getStringList(k.key)));
        }
        if (s.isList("actions")) i.anyClickActions = new ArrayList<>(s.getStringList("actions"));
        if (s.isList("click-actions")) i.anyClickActions = new ArrayList<>(s.getStringList("click-actions"));
        List<?> states = s.getMapList("states");
        if (!states.isEmpty()) i.states.clear();
        for (int n = 0; n < states.size(); n++) {
            if (states.get(n) instanceof Map<?, ?> m) {
                org.bukkit.configuration.MemoryConfiguration mc = new org.bukkit.configuration.MemoryConfiguration();
                for (Map.Entry<?, ?> e : m.entrySet()) mc.set(String.valueOf(e.getKey()), e.getValue());
                ItemDef st = parseItem(key + ".states[" + n + "]", mc, d, null);
                if (st.stateCondition.isBlank()) d.problems.add("items." + key + ".states[" + n + "] needs a 'condition'");
                else i.states.add(st);
            }
        }
        return i;
    }

    /** Actions for a click: the specific list if present, otherwise the any-click list. */
    public static List<String> actionsFor(ItemDef i, ClickKind k) {
        List<String> specific = i.actions.get(k);
        if (specific != null && !specific.isEmpty()) return specific;
        return i.anyClickActions;
    }
}
