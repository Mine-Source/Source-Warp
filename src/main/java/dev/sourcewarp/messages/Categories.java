package dev.sourcewarp.messages;

import dev.sourcewarp.config.Cfg;
import dev.sourcewarp.util.Text;
import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Category definitions loaded from categories.yml (player-warp and server-warp categories). */
public final class Categories {
    public record Category(String key, String icon, boolean shop, Map<String, String> names, Map<String, String> descriptions) {
        public String name(String lang) { return pick(names, lang, key); }
        public String description(String lang) { return pick(descriptions, lang, ""); }
    }

    private final Map<String, Category> playerCategories = new LinkedHashMap<>();
    private final Map<String, Category> serverCategories = new LinkedHashMap<>();
    private String defaultCategory = "other";

    public void load(Cfg cfg) {
        playerCategories.clear();
        serverCategories.clear();
        defaultCategory = Text.key(cfg.string("default-category"));
        readInto(cfg, "categories", playerCategories);
        readInto(cfg, "server-categories", serverCategories);
        if (!playerCategories.containsKey(defaultCategory)) {
            playerCategories.put(defaultCategory, new Category(defaultCategory, "ENDER_PEARL", false,
                    Map.of("en", defaultCategory), Map.of()));
        }
    }

    private static void readInto(Cfg cfg, String path, Map<String, Category> target) {
        ConfigurationSection sec = cfg.section(path);
        if (sec == null) return;
        for (String key : sec.getKeys(false)) {
            ConfigurationSection c = sec.getConfigurationSection(key);
            if (c == null) continue;
            target.put(Text.key(key), new Category(Text.key(key), c.getString("icon", "PAPER"), c.getBoolean("shop", false),
                    localized(c, "name", key), localized(c, "description", "")));
        }
    }

    private static Map<String, String> localized(ConfigurationSection c, String path, String fallback) {
        Map<String, String> out = new LinkedHashMap<>();
        if (c.isConfigurationSection(path)) {
            ConfigurationSection s = c.getConfigurationSection(path);
            for (String lang : s.getKeys(false)) out.put(lang.toLowerCase(), s.getString(lang, fallback));
        } else if (c.isString(path)) {
            out.put("*", c.getString(path, fallback));
        }
        if (out.isEmpty()) out.put("*", fallback);
        return out;
    }

    private static String pick(Map<String, String> m, String lang, String fallback) {
        String v = m.get(lang);
        if (v == null) v = m.get("*");
        if (v == null) v = m.get("en");
        if (v == null && !m.isEmpty()) v = m.values().iterator().next();
        return v == null ? fallback : v;
    }

    public Category player(String key) { return playerCategories.get(Text.key(key)); }

    /** Category by key, falling back to the default one when it no longer exists. */
    public Category playerOrDefault(String key) {
        Category c = player(key);
        return c != null ? c : playerCategories.get(defaultCategory);
    }

    public Category server(String key) { return serverCategories.get(Text.key(key)); }
    public List<Category> allPlayer() { return new ArrayList<>(playerCategories.values()); }
    public List<Category> shopCategories() { return playerCategories.values().stream().filter(Category::shop).toList(); }
    public List<Category> allServer() { return new ArrayList<>(serverCategories.values()); }
    public String defaultKey() { return defaultCategory; }
    public boolean exists(String key) { return playerCategories.containsKey(Text.key(key)); }
}
