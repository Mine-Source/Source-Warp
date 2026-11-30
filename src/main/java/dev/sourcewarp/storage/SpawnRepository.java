package dev.sourcewarp.storage;

import dev.sourcewarp.model.SpawnPoint;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

public final class SpawnRepository {
    private final Database db;

    public SpawnRepository(Database db) { this.db = db; }

    public CompletableFuture<List<SpawnPoint>> loadAll() {
        return db.supply(c -> {
            List<SpawnPoint> out = new ArrayList<>();
            try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT * FROM sw_spawns")) {
                while (rs.next()) out.add(new SpawnPoint(rs.getString("skey"), Rows.location(rs, "world", "x", "y", "z", "yaw", "pitch")));
            }
            return out;
        });
    }

    public CompletableFuture<Void> save(SpawnPoint sp) {
        return db.run(c -> {
            try (PreparedStatement del = c.prepareStatement("DELETE FROM sw_spawns WHERE skey = ?")) {
                del.setString(1, sp.key());
                del.executeUpdate();
            }
            try (PreparedStatement ps = c.prepareStatement("INSERT INTO sw_spawns (skey, world, x, y, z, yaw, pitch) VALUES (?,?,?,?,?,?,?)")) {
                ps.setString(1, sp.key());
                Rows.bind(ps, 2, sp.location());
                ps.executeUpdate();
            }
        });
    }

    public CompletableFuture<Void> delete(String key) {
        return db.run(c -> {
            try (PreparedStatement ps = c.prepareStatement("DELETE FROM sw_spawns WHERE skey = ?")) {
                ps.setString(1, key);
                ps.executeUpdate();
            }
        });
    }
}
