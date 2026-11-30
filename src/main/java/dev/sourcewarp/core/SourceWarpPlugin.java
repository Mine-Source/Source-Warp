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
    private volatile int openReports;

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
            economy = new EconomyService(economyBackend(), storage.transactions::record, getLogger(), System::currentTimeMillis);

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
            new CommandRegistry(this).registerAll();
            if (integrations.placeholderApi()) PapiHook.register(this);

            scheduleMaintenance();
            started = true;
            logStatus();
        } catch (Exception | LinkageError e) {
            getLogger().log(Level.SEVERE, "SourceWarp could not start and will be disabled", e);
            Bukkit.getPluginManager().disablePlugin(this);
        }
    }

    @Override
    public void onDisable() {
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
        Database.Type type = "mysql".equalsIgnoreCase(c.string("database.type")) || "mariadb".equalsIgnoreCase(c.string("database.type"))
                ? Database.Type.MYSQL : Database.Type.SQLITE;
        File dir = new File(getDataFolder(), "database");
        if (!dir.exists() && !dir.mkdirs()) throw new IllegalStateException("Cannot create " + dir);
        Database.Settings s = new Database.Settings(type, new File(dir, c.string("database.sqlite-file")).getAbsolutePath(),
                c.string("database.mysql.host"), c.integer("database.mysql.port", 1, 65535), c.string("database.mysql.database"),
                c.string("database.mysql.user"), c.string("database.mysql.password"), c.integer("database.mysql.pool-size", 2, 64),
                c.bool("database.mysql.use-ssl"));
        return new Storage(s, getLogger());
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
        integrations.detect();
        if (menus != null) menus.load();
        portals.loadBlocking();
        getLogger().info("Configuration reloaded.");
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
        refreshOpenReports();
        Bukkit.getScheduler().runTaskTimer(this, this::refreshOpenReports, 20L * 600, 20L * 600);
    }

    /** Re-reads the number of open reports (shown as a badge in the admin menu). Never blocks the main thread. */
    public void refreshOpenReports() {
        storage.reports.countOpen().whenComplete((n, ex) -> { if (ex == null && n != null) openReports = n; });
    }

    public int openReports() { return openReports; }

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
