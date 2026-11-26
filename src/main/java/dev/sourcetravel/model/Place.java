package dev.sourcetravel.model;

import java.util.Optional;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;

/**
 * Ubicación independiente de la instancia de World, serializable a texto.
 * Formato: mundo;x;y;z;yaw;pitch
 */
public record Place(String world, double x, double y, double z, float yaw, float pitch) {

    private static final double MAX_HORIZONTAL = 30_000_000D;
    private static final double MAX_VERTICAL = 4096D;

    public Place {
        if (world == null || world.isBlank()) {
            throw new IllegalArgumentException("El mundo no puede estar vacío");
        }
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
            throw new IllegalArgumentException("Coordenadas no finitas");
        }
        if (Math.abs(x) > MAX_HORIZONTAL || Math.abs(z) > MAX_HORIZONTAL || Math.abs(y) > MAX_VERTICAL) {
            throw new IllegalArgumentException("Coordenadas fuera de rango");
        }
        if (!Float.isFinite(yaw) || !Float.isFinite(pitch)) {
            throw new IllegalArgumentException("Orientación no finita");
        }
    }

    public static Place of(Location location) {
        World world = location.getWorld();
        if (world == null) {
            throw new IllegalArgumentException("La ubicación no tiene mundo");
        }
        return new Place(world.getName(), location.getX(), location.getY(), location.getZ(),
                location.getYaw(), location.getPitch());
    }

    public String encode() {
        return world + ";" + x + ";" + y + ";" + z + ";" + yaw + ";" + pitch;
    }

    /** Devuelve la ubicación codificada, o vacío si el texto es inválido. */
    public static Optional<Place> decode(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String[] parts = raw.split(";");
        if (parts.length != 6) {
            return Optional.empty();
        }
        try {
            return Optional.of(new Place(parts[0],
                    Double.parseDouble(parts[1]), Double.parseDouble(parts[2]), Double.parseDouble(parts[3]),
                    Float.parseFloat(parts[4]), Float.parseFloat(parts[5])));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /** Resuelve el mundo en este momento. Vacío si el mundo no está cargado. */
    public Optional<Location> resolve() {
        World w = Bukkit.getWorld(world);
        return w == null ? Optional.empty() : Optional.of(new Location(w, x, y, z, yaw, pitch));
    }
}
