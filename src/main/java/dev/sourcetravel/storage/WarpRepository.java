package dev.sourcetravel.storage;

import dev.sourcetravel.model.Place;
import dev.sourcetravel.model.Warp;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;

public final class WarpRepository {
    private WarpRepository() {}

    public static List<Warp> loadAll(Connection c, Logger log) throws SQLException {
        List<Warp> out = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT name, owner, location, is_public, visits, created_at FROM warps");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                String name = rs.getString("name");
                Place place = Place.decode(rs.getString("location")).orElse(null);
                if (place == null) {
                    log.warning("El warp '" + name + "' tiene una ubicación inválida y se omite.");
                    continue;
                }
                out.add(new Warp(name, Sql.uuid(rs.getString("owner")), place,
                        rs.getInt("is_public") == 1, rs.getLong("visits"), rs.getLong("created_at")));
            }
        }
        return out;
    }

    public static void upsert(Connection c, Warp w) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO warps (name, owner, location, is_public, visits, created_at)
                VALUES (?, ?, ?, ?, ?, ?)
                ON CONFLICT(name) DO UPDATE SET
                    owner = excluded.owner,
                    location = excluded.location,
                    is_public = excluded.is_public""")) {
            ps.setString(1, w.name());
            ps.setString(2, Sql.str(w.owner()));
            ps.setString(3, w.place().encode());
            ps.setInt(4, w.isPublic() ? 1 : 0);
            ps.setLong(5, w.visits());
            ps.setLong(6, w.createdAt());
            ps.executeUpdate();
        }
    }

    public static void incrementVisits(Connection c, String name) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("UPDATE warps SET visits = visits + 1 WHERE name = ?")) {
            ps.setString(1, name);
            ps.executeUpdate();
        }
    }

    public static void delete(Connection c, String name) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("DELETE FROM warps WHERE name = ?")) {
            ps.setString(1, name);
            ps.executeUpdate();
        }
    }
}
