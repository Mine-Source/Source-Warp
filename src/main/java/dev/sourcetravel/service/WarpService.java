package dev.sourcetravel.service;

import dev.sourcetravel.model.Place;
import dev.sourcetravel.model.Warp;
import dev.sourcetravel.storage.DataStore;
import dev.sourcetravel.storage.WarpRepository;
import dev.sourcetravel.util.Names;
import dev.sourcetravel.util.Perms;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.entity.Player;

/** Gestiona warps en caché; las escrituras se envían al almacenamiento en segundo plano. */
public final class WarpService {

    public static final String SPAWN = "spawn";

    public enum SetResult { CREATED, UPDATED, INVALID_NAME, RESERVED, NOT_OWNER }
    public enum DeleteResult { OK, NOT_FOUND, NOT_OWNER }

    private final DataStore store;
    private final Map<String, Warp> cache = new ConcurrentHashMap<>();

    public WarpService(DataStore store) {
        this.store = store;
    }

    public void load(Collection<Warp> warps) {
        cache.clear();
        for (Warp w : warps) {
            cache.put(w.name(), w);
        }
    }

    public Optional<Warp> find(String rawName) {
        return Optional.ofNullable(cache.get(Names.normalize(rawName)));
    }

    /** Warps que el jugador puede usar, ordenados por nombre y sin el spawn. */
    public List<Warp> usableBy(Player player) {
        return cache.values().stream()
                .filter(w -> !SPAWN.equals(w.name()))
                .filter(w -> canUse(player, w))
                .sorted(Comparator.comparing(Warp::name))
                .toList();
    }

    public boolean canUse(Player player, Warp warp) {
        if (player.hasPermission(Perms.WARP_ADMIN)) {
            return true;
        }
        if (!warp.isPublic()) {
            return player.getUniqueId().equals(warp.owner());
        }
        return player.hasPermission(Perms.WARP_USE) || player.hasPermission(Perms.WARP_USE + "." + warp.name());
    }

    public SetResult set(Player actor, String rawName, Place place, boolean isPublic) {
        String name = Names.normalize(rawName);
        if (!Names.isValid(name)) {
            return SetResult.INVALID_NAME;
        }
        if (SPAWN.equals(name)) {
            return SetResult.RESERVED;
        }
        Warp existing = cache.get(name);
        if (existing != null && !actor.hasPermission(Perms.WARP_ADMIN)
                && !actor.getUniqueId().equals(existing.owner())) {
            return SetResult.NOT_OWNER;
        }
        Warp updated = existing == null
                ? new Warp(name, actor.getUniqueId(), place, isPublic, 0L, System.currentTimeMillis())
                : new Warp(name, existing.owner(), place, isPublic, existing.visits(), existing.createdAt());
        save(updated);
        return existing == null ? SetResult.CREATED : SetResult.UPDATED;
    }

    public void setSpawn(Place place) {
        Warp existing = cache.get(SPAWN);
        Warp spawn = existing == null
                ? new Warp(SPAWN, null, place, true, 0L, System.currentTimeMillis())
                : new Warp(SPAWN, null, place, true, existing.visits(), existing.createdAt());
        save(spawn);
    }

    public DeleteResult delete(Player actor, String rawName) {
        String name = Names.normalize(rawName);
        Warp existing = cache.get(name);
        if (existing == null) {
            return DeleteResult.NOT_FOUND;
        }
        if (!actor.hasPermission(Perms.WARP_ADMIN) && !actor.getUniqueId().equals(existing.owner())) {
            return DeleteResult.NOT_OWNER;
        }
        cache.remove(name);
        store.execute("eliminar warp " + name, c -> {
            WarpRepository.delete(c, name);
            return null;
        });
        return DeleteResult.OK;
    }

    public void recordVisit(String rawName) {
        String name = Names.normalize(rawName);
        cache.computeIfPresent(name, (k, w) -> w.withVisits(w.visits() + 1));
        store.execute("visita a warp " + name, c -> {
            WarpRepository.incrementVisits(c, name);
            return null;
        });
    }

    private void save(Warp warp) {
        cache.put(warp.name(), warp);
        store.execute("warp " + warp.name(), c -> {
            WarpRepository.upsert(c, warp);
            return null;
        });
    }
}
