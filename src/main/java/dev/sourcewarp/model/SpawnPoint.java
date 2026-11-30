package dev.sourcewarp.model;

/** A configured spawn. Key is "global", "world:<name>" or "group:<name>". */
public record SpawnPoint(String key, LocationData location) { }
