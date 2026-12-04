package dev.sourcewarp.config;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.logging.Logger;

/**
 * Validated view of one YAML file. The jar's copy of the file supplies defaults, so a missing or invalid value
 * silently (with one warning) falls back to the shipped default instead of breaking the plugin.
 */
public final class Cfg {
    private final YamlConfiguration yaml;
    private final YamlConfiguration defaults;
    private final String name;
    private final Logger log;
    private final File file;

    private Cfg(String name, YamlConfiguration yaml, YamlConfiguration defaults, Logger log, File file) {
        this.name = name; this.yaml = yaml; this.defaults = defaults; this.log = log; this.file = file;
    }

    /** Loads {@code file} (copying the jar resource first if missing). */
    public static Cfg load(org.bukkit.plugin.java.JavaPlugin plugin, String resource) {
        File file = new File(plugin.getDataFolder(), resource);
        if (!file.exists()) plugin.saveResource(resource, false);
        YamlConfiguration y = new YamlConfiguration();
        try {
            y.load(file);
        } catch (Exception e) {
            plugin.getLogger().severe(resource + " is not valid YAML (" + e.getMessage() + "); using built-in defaults.");
            y = new YamlConfiguration();
        }
        YamlConfiguration d = new YamlConfiguration();
        try (InputStream in = plugin.getResource(resource)) {
            if (in != null) d.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        } catch (Exception e) {
            plugin.getLogger().warning("Could not read bundled defaults of " + resource);
        }
        return new Cfg(resource, y, d, plugin.getLogger(), file);
    }

    public FileConfiguration raw() { return yaml; }

    /** Sets a value and writes the file back (used by the admin GUI). Returns false when the file could not be written. */
    public boolean setAndSave(String path, Object value) {
        yaml.set(path, value);
        try {
            yaml.save(file);
            return true;
        } catch (java.io.IOException e) {
            log.warning("Could not save " + name + ": " + e.getMessage());
            return false;
        }
    }

    private void warn(String path, Object value, Object fallback) {
        log.warning(name + ": invalid value '" + value + "' at '" + path + "', using " + fallback);
    }

    public boolean has(String path) { return yaml.contains(path) || defaults.contains(path); }

    public String string(String path) {
        String v = yaml.getString(path);
        return v != null ? v : defaults.getString(path, "");
    }

    public boolean bool(String path) {
        if (yaml.isBoolean(path)) return yaml.getBoolean(path);
        if (yaml.contains(path)) warn(path, yaml.get(path), defaults.getBoolean(path));
        return defaults.getBoolean(path, false);
    }

    public int integer(String path, int min, int max) {
        int def = defaults.getInt(path, min);
        if (!yaml.contains(path)) return clamp(def, min, max);
        if (yaml.isInt(path)) {
            int v = yaml.getInt(path);
            if (v < min || v > max) { warn(path, v, clamp(v, min, max)); return clamp(v, min, max); }
            return v;
        }
        warn(path, yaml.get(path), def);
        return clamp(def, min, max);
    }

    public double number(String path, double min, double max) {
        double def = defaults.getDouble(path, min);
        if (!yaml.contains(path)) return clamp(def, min, max);
        if (yaml.isInt(path) || yaml.isDouble(path)) {
            double v = yaml.getDouble(path);
            if (v < min || v > max) { warn(path, v, clamp(v, min, max)); return clamp(v, min, max); }
            return v;
        }
        warn(path, yaml.get(path), def);
        return clamp(def, min, max);
    }

    public List<String> strings(String path) {
        List<String> l = yaml.contains(path) ? yaml.getStringList(path) : defaults.getStringList(path);
        return l == null ? new ArrayList<>() : l;
    }

    /** Section from the user file, falling back to the bundled one. May return null. */
    public ConfigurationSection section(String path) {
        ConfigurationSection s = yaml.getConfigurationSection(path);
        return s != null ? s : defaults.getConfigurationSection(path);
    }

    public Set<String> keys(String path) {
        ConfigurationSection s = section(path);
        return s == null ? Collections.emptySet() : s.getKeys(false);
    }

    private static int clamp(int v, int min, int max) { return Math.max(min, Math.min(max, v)); }
    private static double clamp(double v, double min, double max) { return Math.max(min, Math.min(max, v)); }
}
