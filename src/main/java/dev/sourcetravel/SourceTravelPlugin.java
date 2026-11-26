package dev.sourcetravel;

import dev.sourcetravel.command.TravelCommand;
import dev.sourcetravel.model.Home;
import dev.sourcetravel.model.Warp;
import dev.sourcetravel.service.HomeService;
import dev.sourcetravel.service.WarpService;
import dev.sourcetravel.storage.DataStore;
import dev.sourcetravel.storage.HomeRepository;
import dev.sourcetravel.storage.WarpRepository;
import dev.sourcetravel.teleport.TeleportListener;
import dev.sourcetravel.teleport.TeleportService;
import dev.sourcetravel.util.Messages;
import java.io.File;
import java.util.logging.Level;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

public final class SourceTravelPlugin extends JavaPlugin {

    private static final String[] COMMANDS = {
        "warp", "setwarp", "delwarp", "warps",
        "setspawn", "spawn",
        "sethome", "home", "delhome", "homes"
    };

    private DataStore store;
    private TeleportService teleports;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        Messages messages = new Messages(this);
        try {
            store = new DataStore(new File(getDataFolder(), "sourcetravel.db"), getLogger());

            // Carga inicial única, antes de que lleguen jugadores. Después todo se sirve desde caché.
            WarpService warps = new WarpService(store);
            warps.load(store.query(c -> WarpRepository.loadAll(c, getLogger())).join());

            HomeService homes = new HomeService(store, getConfig().getInt("homes.default-max", 3));
            homes.load(store.query(c -> HomeRepository.loadAll(c, getLogger())).join());

            teleports = new TeleportService(this, messages);
            TravelCommand executor = new TravelCommand(messages, warps, homes, teleports);
            for (String name : COMMANDS) {
                PluginCommand command = getCommand(name);
                if (command == null) {
                    getLogger().severe("Comando no declarado en plugin.yml: " + name);
                    continue;
                }
                command.setExecutor(executor);
                command.setTabCompleter(executor);
            }

            getServer().getPluginManager().registerEvents(new TeleportListener(teleports), this);
            getLogger().info("SourceTravel habilitado.");
        } catch (Exception e) {
            getLogger().log(Level.SEVERE, "No se pudo iniciar SourceTravel; el plugin se desactivará.", e);
            getServer().getPluginManager().disablePlugin(this);
        }
    }

    @Override
    public void onDisable() {
        if (teleports != null) {
            teleports.shutdown();
        }
        if (store != null) {
            store.close();
        }
    }
}
