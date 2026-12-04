package dev.sourcewarp.core;

import dev.sourcewarp.model.Home;
import dev.sourcewarp.storage.BackRepository;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/** In-memory state of one online player. Created on pre-login, dropped on quit. */
public final class PlayerData {
    public final UUID id;
    public volatile String name;
    public volatile String language;
    public volatile boolean tpEnabled = true;
    public final Set<UUID> ignored = new HashSet<>();
    public final List<Home> homes = new CopyOnWriteArrayList<>();
    /** Most recent first. */
    public final List<BackRepository.Entry> back = new ArrayList<>();
    /** Player warp ids visited this session (used to gate ratings). */
    /** Ids of favourite player warps. */
    public final Set<Long> favorites = java.util.concurrent.ConcurrentHashMap.newKeySet();
    /** Keys of favourite server warps. */
    public final Set<String> serverFavorites = java.util.concurrent.ConcurrentHashMap.newKeySet();
    /** Server-warp menu filter: show only favourites (kept across category tabs). */
    public volatile boolean serverFavoritesOnly;
    public final Set<Long> visitedWarps = new HashSet<>();
    public long lastSeen = System.currentTimeMillis();

    public PlayerData(UUID id, String name) {
        this.id = id;
        this.name = name;
    }
}
