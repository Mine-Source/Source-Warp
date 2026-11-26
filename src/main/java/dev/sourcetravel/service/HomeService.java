package dev.sourcetravel.service;

import dev.sourcetravel.model.Home;
import dev.sourcetravel.model.Place;
import dev.sourcetravel.storage.DataStore;
import dev.sourcetravel.storage.HomeRepository;
import dev.sourcetravel.util.Names;
import dev.sourcetravel.util.Perms;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.entity.Player;
import org.bukkit.permissions.PermissionAttachmentInfo;

/** Gestiona homes en caché por jugador; las escrituras se hacen en segundo plano. */
public final class HomeService {

    public enum SetResult { CREATED, UPDATED, INVALID_NAME, LIMIT_REACHED, EXISTS }
    public enum DeleteResult { OK, NOT_FOUND }

    private final DataStore store;
    private final int defaultMax;
    private final Map<UUID, Map<String, Home>> cache = new ConcurrentHashMap<>();

    public HomeService(DataStore store, int defaultMax) {
        this.store = store;
        this.defaultMax = defaultMax;
    }

    public void load(Collection<Home> homes) {
        cache.clear();
        for (Home h : homes) {
            cache.computeIfAbsent(h.owner(), k -> new ConcurrentHashMap<>()).put(h.name(), h);
        }
    }

    public List<Home> homesOf(UUID owner) {
        Map<String, Home> mine = cache.get(owner);
        if (mine == null) {
            return List.of();
        }
        return mine.values().stream().sorted(Comparator.comparing(Home::name)).toList();
    }

    public Optional<Home> find(UUID owner, String rawName) {
        Map<String, Home> mine = cache.get(owner);
        return mine == null ? Optional.empty() : Optional.ofNullable(mine.get(Names.normalize(rawName)));
    }

    /** Límite según permisos: el valor más alto concedido, o ilimitado para administradores. */
    public int maxHomes(Player player) {
        if (player.hasPermission(Perms.HOMES_UNLIMITED)) {
            return Integer.MAX_VALUE;
        }
        int max = defaultMax;
        for (PermissionAttachmentInfo info : player.getEffectivePermissions()) {
            if (!info.getValue()) {
                continue;
            }
            String perm = info.getPermission();
            if (!perm.startsWith(Perms.HOMES_PREFIX)) {
                continue;
            }
            try {
                max = Math.max(max, Integer.parseInt(perm.substring(Perms.HOMES_PREFIX.length())));
            } catch (NumberFormatException ignored) {
                // Permiso con sufijo no numérico: no define un límite.
            }
        }
        return max;
    }

    public SetResult set(Player player, String rawName, Place place, boolean overwrite) {
        String name = Names.normalize(rawName);
        if (!Names.isValid(name)) {
            return SetResult.INVALID_NAME;
        }
        Map<String, Home> mine = cache.computeIfAbsent(player.getUniqueId(), k -> new ConcurrentHashMap<>());
        Home existing = mine.get(name);
        if (existing != null && !overwrite) {
            return SetResult.EXISTS;
        }
        if (existing == null && mine.size() >= maxHomes(player)) {
            return SetResult.LIMIT_REACHED;
        }
        Home home = new Home(player.getUniqueId(), name, place,
                existing == null ? System.currentTimeMillis() : existing.createdAt());
        mine.put(name, home);
        store.execute("home " + name, c -> {
            HomeRepository.upsert(c, home);
            return null;
        });
        return existing == null ? SetResult.CREATED : SetResult.UPDATED;
    }

    public DeleteResult delete(UUID owner, String rawName) {
        Map<String, Home> mine = cache.get(owner);
        String name = Names.normalize(rawName);
        if (mine == null || mine.remove(name) == null) {
            return DeleteResult.NOT_FOUND;
        }
        store.execute("eliminar home " + name, c -> {
            HomeRepository.delete(c, owner, name);
            return null;
        });
        return DeleteResult.OK;
    }
}
