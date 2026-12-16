package dev.sourcewarp.core;

import dev.sourcewarp.commands.CommandRegistry;
import dev.sourcewarp.config.ConfigManager;
import dev.sourcewarp.economy.EconomyBackend;
import dev.sourcewarp.economy.EconomyService;
import dev.sourcewarp.economy.NoEconomyBackend;
import dev.sourcewarp.economy.VaultBackend;
import dev.sourcewarp.homes.HomeService;
import dev.sourcewarp.integrations.Integrations;
import dev.sourcewarp.integrations.PapiHook;
import dev.sourcewarp.menus.MenuManager;
import dev.sourcewarp.messages.Categories;
import dev.sourcewarp.messages.Messages;
import dev.sourcewarp.messages.Notifier;
import dev.sourcewarp.messages.Sounds;
import dev.sourcewarp.playerwarps.PlayerWarpService;
import dev.sourcewarp.portals.PortalService;
import dev.sourcewarp.rtp.RtpService;
import dev.sourcewarp.spawn.SpawnService;
import dev.sourcewarp.storage.Database;
import dev.sourcewarp.storage.Storage;
import dev.sourcewarp.teleport.BackManager;
import dev.sourcewarp.teleport.SafetyChecker;
import dev.sourcewarp.teleport.TeleportService;
import dev.sourcewarp.tpa.TpaService;
import dev.sourcewarp.warps.ServerWarpService;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.logging.Level;

/**
 * Composition root. Everything is created here in dependency order; services receive this object to reach their
 * collaborators, which keeps constructors small without a DI framework.
 */
public final class SourceWarpPlugin extends JavaPlugin {
    private ConfigManager config;
    private Messages messages;
    private Categories categories;
    private Sounds sounds;
    private Notifier notifier;
    private Storage storage;
    private PlayerDataManager players;
    private Integrations integrations;
    private EconomyService economy;
    private SafetyChecker safety;
    private BackManager back;
    private TeleportService teleport;
    private ServerWarpService warps;
    private PlayerWarpService playerWarps;
    private HomeService homes;
    private TpaService tpa;
    private RtpService rtp;
    private SpawnService spawns;
    private PortalService portals;
    private MenuManager menus;
    private boolean started;
    private boolean papiRegistered;

    @Override
    public void onEnable() {
        try {
            config = new ConfigManager(this);
            messages = new Messages(this);
            categories = new Categories();
            reloadTexts();
            sounds = new Sounds(config, getLogger());
            notifier = new Notifier(config, messages, sounds);

            storage = openStorage();
            players = new PlayerDataManager(storage, getLogger());
            messages.setPlayerLanguageResolver(id -> {
                PlayerData d = players.getIfLoaded(id);
                return d == null ? null : d.language;
            });

            integrations = new Integrations(this, config);
            integrations.detect();
            economy = new EconomyService(economyBackend(), getLogger());

            safety = new SafetyChecker(config);
            back = new BackManager(players, config);
            teleport = new TeleportService(this, config, messages, notifier, economy, safety, back, integrations);
            warps = new ServerWarpService(this);
            playerWarps = new PlayerWarpService(this);
            homes = new HomeService(this);
            tpa = new TpaService(this);
            rtp = new RtpService(this);
            spawns = new SpawnService(this);
            portals = new PortalService(this);
            warps.loadBlocking();
            playerWarps.loadBlocking();
            spawns.loadBlocking();
            portals.loadBlocking();

            menus = new MenuManager(this);
            menus.load();

            Bukkit.getPluginManager().registerEvents(teleport, this);
            Bukkit.getPluginManager().registerEvents(new PlayerListener(this), this);
            Bukkit.getPluginManager().registerEvents(menus, this);
            Bukkit.getPluginManager().registerEvents(new dev.sourcewarp.portals.PortalListener(this), this);
            Bukkit.getPluginManager().registerEvents(new dev.sourcewarp.integrations.IntegrationListener(this), this);
            new CommandRegistry(this).registerAll();
            papiRegistered = integrations.placeholderApi() && PapiHook.register(this);

            scheduleMaintenance();
            // plugins enabled after us (Essentials...) register their commands later: settle conflicts once the server is up
            Bukkit.getScheduler().runTask(this, this::resolveConflicts);
            started = true;
            logStatus();
        } catch (Exception | LinkageError e) {
            getLogger().log(Level.SEVERE, "SourceWarp could not start and will be disabled", e);
            Bukkit.getPluginManager().disablePlugin(this);
        }
    }

    @Override
    public void onDisable() {
        if (integrations != null) integrations.restoreCommandConflicts();
        if (papiRegistered) {
            PapiHook.unregister();
            papiRegistered = false;
        }
        if (teleport != null) teleport.cancelAll();
        if (menus != null) menus.closeAll();
        if (tpa != null) tpa.clearAll();
        if (portals != null) portals.shutdown();
        Bukkit.getScheduler().cancelTasks(this);
        if (started && players != null) players.saveAllBack();
        if (storage != null) storage.close(); // lets queued writes finish before the pool closes
    }

    private Storage openStorage() throws Exception {
        var c = config.main();
        String legacyType = c.string("database.type");
        if ("mysql".equalsIgnoreCase(legacyType) || "mariadb".equalsIgnoreCase(legacyType)) {
            getLogger().warning("MySQL/MariaDB support has been removed. SourceWarp now uses its local SQLite database. "
                    + "No automatic migration is performed; the external database is left untouched.");
        }
        File dir = new File(getDataFolder(), "database");
        if (!dir.exists() && !dir.mkdirs()) throw new IllegalStateException("Cannot create " + dir);
        String sqliteName = c.string("database.sqlite-file").trim();
        File configuredName = new File(sqliteName);
        if (sqliteName.isEmpty() || configuredName.isAbsolute() || !configuredName.getName().equals(sqliteName)
                || sqliteName.contains("/") || sqliteName.contains("\\")
                || !sqliteName.toLowerCase(java.util.Locale.ROOT).endsWith(".db")) {
            throw new IllegalArgumentException("database.sqlite-file must be a simple .db filename inside plugins/SourceWarp/database/");
        }
        File sqliteFile = new File(dir, sqliteName);
        Database.Settings settings = new Database.Settings(sqliteFile.getAbsolutePath());
        getLogger().info("Using local SQLite database: " + sqliteFile.getAbsolutePath());
        return new Storage(settings, getLogger());
    }

    private EconomyBackend economyBackend() {
        if (config.economy().bool("enabled") && integrations.vault()) return new VaultBackend();
        getLogger().info("Economy features are disabled (Vault not available or disabled in economy.yml).");
        return new NoEconomyBackend();
    }

    private void reloadTexts() {
        messages.load(config.main().string("language"), config.main().bool("per-player-language"));
        categories.load(config.categories());
    }

    /** Safe reload: configuration, languages, categories and menus. A broken file keeps the previous menu set. */
    public void reloadAll() {
        config.reload();
        reloadTexts();
        if (integrations != null) integrations.restoreCommandConflicts();
        integrations.detect();
        if (integrations.placeholderApi() && !papiRegistered) {
            papiRegistered = PapiHook.register(this);
        } else if (!integrations.placeholderApi() && papiRegistered) {
            PapiHook.unregister();
            papiRegistered = false;
        }
        if (menus != null) menus.load();
        portals.loadBlocking();
        resolveConflicts();
        getLogger().info("Configuration reloaded.");
    }

    private boolean conflictsReported;

    /** Settles shared command labels with other plugins and logs overlaps (idempotent; runs after the server finished loading). */
    public void resolveConflicts() {
        String mode = config.main().string("integrations.command-conflicts");
        var found = integrations.resolveCommandConflicts(mode);
        if (conflictsReported) return;
        conflictsReported = true;
        boolean takeover = "takeover".equalsIgnoreCase(mode);
        found.forEach((label, owner) -> getLogger().warning("Command /" + label + " is also registered by " + owner + ": "
                + (takeover ? "SourceWarp now answers it (integrations.command-conflicts: takeover)." : "left as is (integrations.command-conflicts: " + mode + ").")));
        var tp = integrations.teleportPluginsPresent();
        if (!tp.isEmpty()) {
            getLogger().warning("Detected " + String.join(", ", tp) + ". To avoid doing things twice, disable its homes/warps/spawn/back/tpa features "
                    + "(for Essentials: spawn-on-join, respawn-at-home and teleport commands) or remove those commands from commands.yml.");
        }
        var pp = integrations.portalPluginsPresent();
        if (!pp.isEmpty()) {
            getLogger().warning("Detected " + String.join(", ", pp) + ". Keep their portal regions apart from SourceWarp portals (/portal warns when they overlap another SourceWarp portal).");
        }
    }

    private void scheduleMaintenance() {
        // Every 5 minutes: drop expired cooldowns and stale caches.
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            teleport.purge();
            rtp.purge();
            portals.purge();
            players.purgeOffline();
        }, 20L * 300, 20L * 300);
        int days = config.main().integer("limits.activity-retention-days", 1, 3650);
        storage.activity.purgeOlderThan(System.currentTimeMillis() - days * 86_400_000L);
        // Ranking window moves with time: re-read the per-day visit counters every 30 minutes.
        Bukkit.getScheduler().runTaskTimer(this, playerWarps::refreshRanking, 20L * 1800, 20L * 1800);
    }

    /** Re-reads categories.yml only (used by /swadmin category ...). */
    public void reloadCategories() {
        config.reload();
        categories.load(config.categories());
    }

    /** Stores a player's language choice. Returns false when the language does not exist. */
    public boolean setPlayerLanguage(Player p, String code) {
        String c = code == null ? "" : code.toLowerCase(java.util.Locale.ROOT);
        if (!messages.hasLanguage(c)) return false;
        PlayerData d = players.get(p.getUniqueId());
        d.language = c;
        storage.players.saveSettings(p.getUniqueId(), p.getName(), c, d.tpEnabled);
        return true;
    }

    private void logStatus() {
        getLogger().info("SourceWarp enabled: " + storage.db.type() + " storage (schema v" + storage.schemaVersion() + "), "
                + integrations.status());
    }

    // ---------------------------------------------------------------- helpers

    /** Runs on the main thread (immediately when already on it). */
    public void sync(Runnable r) {
        if (Bukkit.isPrimaryThread()) r.run();
        else if (isEnabled()) Bukkit.getScheduler().runTask(this, r);
    }

    /** Records an administrative / important action in the activity log (when enabled). */
    public void audit(Player actor, String action, String detail) {
        if (!config.main().bool("audit-log")) return;
        storage.activity.log(actor == null ? null : actor.getUniqueId(), actor == null ? null : actor.getName(), action, detail);
    }

    public ConfigManager config() { return config; }
    public Messages messages() { return messages; }
    public Categories categories() { return categories; }
    public Notifier notifier() { return notifier; }
    public Storage storage() { return storage; }
    public PlayerDataManager players() { return players; }
    public Integrations integrations() { return integrations; }
    public EconomyService economy() { return economy; }
    public SafetyChecker safety() { return safety; }
    public BackManager back() { return back; }
    public TeleportService teleport() { return teleport; }
    public ServerWarpService warps() { return warps; }
    public PlayerWarpService playerWarps() { return playerWarps; }
    public HomeService homes() { return homes; }
    public TpaService tpa() { return tpa; }
    public RtpService rtp() { return rtp; }
    public SpawnService spawns() { return spawns; }
    public PortalService portals() { return portals; }
    public MenuManager menus() { return menus; }
}
