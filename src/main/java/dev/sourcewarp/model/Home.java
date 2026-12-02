package dev.sourcewarp.model;

import java.util.UUID;

public final class Home {
    public long id;
    public UUID ownerUuid;
    public String name;
    public String description = "";
    public String icon = "RED_BED";
    public LocationData location;
    public boolean favorite;
    public long createdAt;

    public Home copy() {
        Home h = new Home();
        h.id = id; h.ownerUuid = ownerUuid; h.name = name; h.description = description; h.icon = icon;
        h.location = location; h.favorite = favorite; h.createdAt = createdAt;
        return h;
    }
}
