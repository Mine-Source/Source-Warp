package dev.sourcewarp.model;

public final class ServerWarp {
    public enum Visibility { PUBLIC, PRIVATE, RESTRICTED }

    /** Lower-case unique key. */
    public String name;
    public String displayName;
    public String description = "";
    public String icon = "COMPASS";
    public String category = "general";
    public LocationData location;
    public double cost;
    /** Permission required when RESTRICTED (also used for rank-exclusive warps). May be empty. */
    public String permission = "";
    public Visibility visibility = Visibility.PUBLIC;
    public boolean featured;
    public int cooldownSeconds;
    /** Maximum uses per player, 0 = unlimited. */
    public int maxUses;
    /** true = teleports here skip the safe-spot search (sky arenas, lava parkour, void spawns...). */
    public boolean insecure;
    public long visits;
    public long createdAt;

    public ServerWarp copy() {
        ServerWarp w = new ServerWarp();
        w.name = name; w.displayName = displayName; w.description = description; w.icon = icon;
        w.category = category; w.location = location; w.cost = cost; w.permission = permission;
        w.visibility = visibility; w.featured = featured; w.cooldownSeconds = cooldownSeconds;
        w.maxUses = maxUses; w.insecure = insecure; w.visits = visits; w.createdAt = createdAt;
        return w;
    }
}
