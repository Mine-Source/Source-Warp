package dev.sourcewarp.config;

import org.bukkit.plugin.java.JavaPlugin;

/** Loads and reloads every top-level YAML file. Reload swaps the whole set atomically. */
public final class ConfigManager {
    private final JavaPlugin plugin;
    private volatile Cfg main;
    private volatile Cfg teleport;
    private volatile Cfg economy;
    private volatile Cfg sounds;
    private volatile Cfg categories;

    public ConfigManager(JavaPlugin plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        Cfg m = Cfg.load(plugin, "config.yml");
        Cfg t = Cfg.load(plugin, "teleport.yml");
        Cfg e = Cfg.load(plugin, "economy.yml");
        Cfg s = Cfg.load(plugin, "sounds.yml");
        Cfg c = Cfg.load(plugin, "categories.yml");
        main = m; teleport = t; economy = e; sounds = s; categories = c;
    }

    public Cfg main() { return main; }
    public Cfg teleport() { return teleport; }
    public Cfg economy() { return economy; }
    public Cfg sounds() { return sounds; }
    public Cfg categories() { return categories; }
}
