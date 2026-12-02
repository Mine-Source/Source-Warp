package dev.sourcewarp.model;

import java.util.UUID;

/**
 * Player-owned warp. Instances live in the main-thread cache; persistence code works on {@link #copy()}.
 */
public final class PlayerWarp {
    public long id;
    public UUID ownerUuid;
    public String ownerName;
    public String name;
    public String description = "";
    public String icon = "ENDER_PEARL";
    public String category = "other";
    public LocationData location;
    public double price;
    public boolean publicWarp = true;
    public boolean active = true;
    /** Set by staff; a suspended warp cannot be visited or re-enabled by the owner. */
    public boolean suspended;
    public long visits;
    public double earnings;
    public long createdAt;
    public int ratingSum;
    public int ratingCount;
    public int favoritesCount;
    /** Visits inside the ranking window (default 7 days). Derived data, refreshed periodically; not a column of sw_player_warps. */
    public long recentVisits;

    public double rating() { return ratingCount == 0 ? 0 : (double) ratingSum / ratingCount; }

    public boolean visible() { return publicWarp && active && !suspended; }

    public PlayerWarp copy() {
        PlayerWarp c = new PlayerWarp();
        c.id = id; c.ownerUuid = ownerUuid; c.ownerName = ownerName; c.name = name;
        c.description = description; c.icon = icon; c.category = category; c.location = location;
        c.price = price; c.publicWarp = publicWarp; c.active = active; c.suspended = suspended;
        c.visits = visits; c.earnings = earnings; c.createdAt = createdAt;
        c.ratingSum = ratingSum; c.ratingCount = ratingCount; c.favoritesCount = favoritesCount; c.recentVisits = recentVisits;
        return c;
    }
}
