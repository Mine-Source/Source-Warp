package dev.sourcetravel.model;

import java.util.UUID;

public record Home(UUID owner, String name, Place place, long createdAt) {}
