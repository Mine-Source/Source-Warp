package dev.sourcetravel.storage;

import dev.sourcetravel.model.Home;
import dev.sourcetravel.model.Place;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

public final class HomeRepository {
    private HomeRepository() {}

    public static List<Home> loadAll(Connection c, Logger log) throws SQLException {
        List<Home> out = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("SELECT owner, name, location, created_at FROM homes");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                String name = rs.getString("name");
                Place place = Place.decode(rs.getString("location")).orElse(null);
                if (place == null) {
                    log.warning("La home '" + name + "' tiene una ubicación inválida y se omite.");
                    continue;
                }
                out.add(new Home(UUID.fromString(rs.getString("owner")), name, place, rs.getLong("created_at")));
            }
        }
        return out;
    }

    public static void upsert(Connection c, Home h) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO homes (owner, name, location, created_at)
                VALUES (?, ?, ?, ?)
                ON CONFLICT(owner, name) DO UPDATE SET location = excluded.location""")) {
            ps.setString(1, h.owner().toString());
            ps.setString(2, h.name());
            ps.setString(3, h.place().encode());
            ps.setLong(4, h.createdAt());
            ps.executeUpdate();
        }
    }

    public static void delete(Connection c, UUID owner, String name) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("DELETE FROM homes WHERE owner = ? AND name = ?")) {
            ps.setString(1, owner.toString());
            ps.setString(2, name);
            ps.executeUpdate();
        }
    }
}
