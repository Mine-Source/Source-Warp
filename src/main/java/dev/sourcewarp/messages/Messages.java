package dev.sourcewarp.messages;

import dev.sourcewarp.util.Text;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

/**
 * All player-facing text. Lookup order: messages.yml (admin overrides) -> languages/&lt;lang&gt;.yml -> languages/en.yml.
 * <p>
 * SECURITY: variables are inserted with {@code Placeholder.unparsed}, so a warp name such as
 * {@code <click:run_command:/op me>} is displayed literally and never interpreted. Variables whose key ends in
 * {@code _safe} are parsed but restricted to [A-Za-z0-9_.-] (used inside click events). Variables ending in {@code _mm}
 * are parsed as-is and must only ever carry text coming from the plugin's own config / language files.
 */
public final class Messages {
    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final String[] BUNDLED = {"es", "en"};

    private final JavaPlugin plugin;
    private final Map<String, YamlConfiguration> languages = new HashMap<>();
    private YamlConfiguration overrides = new YamlConfiguration();
    private String defaultLang = "es";
    private boolean perPlayer = true;
    private Function<UUID, String> playerLang = id -> null;

    public Messages(JavaPlugin plugin) { this.plugin = plugin; }

    public static MiniMessage mm() { return MM; }

    /** (Re)loads language files. Missing bundled files are copied to disk so admins can edit them. */
    public void load(String defaultLang, boolean perPlayer) {
        this.defaultLang = defaultLang;
        this.perPlayer = perPlayer;
        Map<String, YamlConfiguration> loaded = new HashMap<>();
        File dir = new File(plugin.getDataFolder(), "languages");
        if (!dir.exists() && !dir.mkdirs()) plugin.getLogger().warning("Could not create languages folder");
        for (String code : BUNDLED) {
            File f = new File(dir, code + ".yml");
            if (!f.exists()) plugin.saveResource("languages/" + code + ".yml", false);
        }
        File[] files = dir.listFiles((d, n) -> n.endsWith(".yml"));
        if (files != null) {
            for (File f : files) {
                String code = f.getName().substring(0, f.getName().length() - 4).toLowerCase();
                YamlConfiguration y = new YamlConfiguration();
                try { y.load(f); } catch (Exception e) {
                    plugin.getLogger().severe("languages/" + f.getName() + " is invalid: " + e.getMessage());
                    continue;
                }
                YamlConfiguration bundled = bundled(code);
                if (bundled != null) y.setDefaults(bundled); // keys missing in an older edited file fall back
                loaded.put(code, y);
            }
        }
        YamlConfiguration en = bundled("en");
        if (!loaded.containsKey("en") && en != null) loaded.put("en", en);
        File mf = new File(plugin.getDataFolder(), "messages.yml");
        if (!mf.exists()) plugin.saveResource("messages.yml", false);
        YamlConfiguration o = new YamlConfiguration();
        try { o.load(mf); } catch (Exception e) { plugin.getLogger().severe("messages.yml is invalid: " + e.getMessage()); }
        this.overrides = o;
        this.languages.clear();
        this.languages.putAll(loaded);
        if (!languages.containsKey(defaultLang)) {
            plugin.getLogger().warning("Language '" + defaultLang + "' not found, using 'en'.");
            this.defaultLang = "en";
        }
    }

    private YamlConfiguration bundled(String code) {
        try (InputStream in = plugin.getResource("languages/" + code + ".yml")) {
            if (in == null) return null;
            YamlConfiguration y = new YamlConfiguration();
            y.load(new InputStreamReader(in, StandardCharsets.UTF_8));
            return y;
        } catch (Exception e) {
            return null;
        }
    }

    public void setPlayerLanguageResolver(Function<UUID, String> resolver) { this.playerLang = resolver; }
    public List<String> availableLanguages() { return new ArrayList<>(languages.keySet()); }
    public boolean hasLanguage(String code) { return languages.containsKey(code.toLowerCase()); }
    public String defaultLanguage() { return defaultLang; }

    public String languageOf(CommandSender s) {
        if (perPlayer && s instanceof Player p) {
            String l = playerLang.apply(p.getUniqueId());
            if (l != null && languages.containsKey(l)) return l;
        }
        return defaultLang;
    }

    /** Raw MiniMessage template for a key (string, or list joined by newlines). */
    public String raw(String lang, String key) {
        String v = text(overrides, key);
        if (v != null) return v;
        YamlConfiguration l = languages.get(lang);
        if (l != null) { v = text(l, key); if (v != null) return v; }
        YamlConfiguration en = languages.get("en");
        if (en != null) { v = text(en, key); if (v != null) return v; }
        return null;
    }

    private static String text(YamlConfiguration y, String key) {
        if (y.isList(key)) return String.join("\n", y.getStringList(key));
        return y.isString(key) ? y.getString(key) : null;
    }

    public String raw(CommandSender s, String key) { return raw(languageOf(s), key); }

    /** Builds variable map from alternating key,value arguments. */
    public static Map<String, String> vars(Object... kv) {
        Map<String, String> m = new HashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) m.put(String.valueOf(kv[i]), String.valueOf(kv[i + 1]));
        return m;
    }

    private TagResolver resolver(String lang, Map<String, String> vars) {
        TagResolver.Builder b = TagResolver.builder();
        String prefix = raw(lang, "prefix");
        b.resolver(Placeholder.parsed("prefix", prefix == null ? "" : prefix));
        if (vars != null) {
            for (Map.Entry<String, String> e : vars.entrySet()) {
                String k = e.getKey().toLowerCase();
                String v = e.getValue() == null ? "" : e.getValue();
                if (k.endsWith("_safe")) b.resolver(Placeholder.parsed(k, Text.safeToken(v)));
                else if (k.endsWith("_mm")) b.resolver(Placeholder.parsed(k, v)); // TRUSTED text only (config / language files)
                else b.resolver(Placeholder.unparsed(k, v));
            }
        }
        return b.build();
    }

    /** Renders a message for a specific language. Unknown keys render as the key itself so problems are visible. */
    public Component render(String lang, String key, Map<String, String> vars) {
        String raw = raw(lang, key);
        if (raw == null) return Component.text(key);
        return MM.deserialize(raw, resolver(lang, vars));
    }

    public Component render(CommandSender to, String key, Map<String, String> vars) { return render(languageOf(to), key, vars); }

    public Component render(CommandSender to, String key, Object... kv) { return render(languageOf(to), key, vars(kv)); }

    /** Renders arbitrary template text (menu titles, lore...) with safe variable handling. */
    public Component renderText(String lang, String template, Map<String, String> vars) {
        return MM.deserialize(template == null ? "" : template, resolver(lang, vars));
    }

    public void send(CommandSender to, String key, Object... kv) {
        String raw = raw(to, key);
        if (raw == null || raw.isBlank()) return;
        for (String line : raw.split("\n")) {
            to.sendMessage(MM.deserialize(line, resolver(languageOf(to), vars(kv))));
        }
    }

    public void sendVars(CommandSender to, String key, Map<String, String> vars) {
        String raw = raw(to, key);
        if (raw == null || raw.isBlank()) return;
        for (String line : raw.split("\n")) to.sendMessage(MM.deserialize(line, resolver(languageOf(to), vars)));
    }

    public String plain(CommandSender to, String key, Object... kv) {
        return net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(render(to, key, kv));
    }
}
