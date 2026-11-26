package dev.sourcetravel.model;

import java.util.UUID;

/** Warp inmutable. owner es null para warps administrados por el servidor. */
public record Warp(String name, UUID owner, Place place, boolean isPublic, long visits, long createdAt) {
    public Warp withVisits(long newVisits) {
        return new Warp(name, owner, place, isPublic, newVisits, createdAt);
    }
}
