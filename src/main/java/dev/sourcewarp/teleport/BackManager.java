package dev.sourcewarp.teleport;

import dev.sourcewarp.config.ConfigManager;
import dev.sourcewarp.core.PlayerData;
import dev.sourcewarp.core.PlayerDataManager;
import dev.sourcewarp.model.LocationData;
import dev.sourcewarp.storage.BackRepository;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

/** /back history. Index 0 is the most recent. Persisted on quit and shutdown. */
public final class BackManager {
    public static final String REASON_DEATH = "DEATH";
    public static final String REASON_TELEPORT = "TELEPORT";

    private final PlayerDataManager players;
    private final ConfigManager config;

    public BackManager(PlayerDataManager players, ConfigManager config) {
        this.players = players;
        this.config = config;
    }

    public void record(Player p, Location from, String reason) {
        if (from == null || from.getWorld() == null) return;
        if (reason.equals(REASON_DEATH) ? !config.teleport().bool("back.save-on-death") : !config.teleport().bool("back.save-on-teleport")) return;
        PlayerData d = players.get(p.getUniqueId());
        int max = config.teleport().integer("back.history-size", 1, 50);
        LocationData ld = SafetyChecker.toData(from);
        synchronized (d.back) {
            d.back.add(0, new BackRepository.Entry(ld, reason, System.currentTimeMillis()));
            while (d.back.size() > max) d.back.remove(d.back.size() - 1);
        }
    }

    public List<BackRepository.Entry> history(Player p) {
        PlayerData d = players.get(p.getUniqueId());
        synchronized (d.back) { return new ArrayList<>(d.back); }
    }

    public BackRepository.Entry get(Player p, int index) {
        List<BackRepository.Entry> h = history(p);
        return index >= 0 && index < h.size() ? h.get(index) : null;
    }

    public void remove(Player p, BackRepository.Entry entry) {
        PlayerData d = players.get(p.getUniqueId());
        synchronized (d.back) { d.back.remove(entry); }
    }
}
