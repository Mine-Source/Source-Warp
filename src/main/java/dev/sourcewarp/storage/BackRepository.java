package dev.sourcewarp.storage;

import dev.sourcewarp.model.LocationData;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Persists the /back location history so it survives restarts. idx 0 = most recent. */
public final class BackRepository {
    public record Entry(LocationData location, String reason, long timestamp) { }

    private final Database db;

    public BackRepository(Database db) { this.db = db; }

    public CompletableFuture<List<Entry>> load(UUID player) {
        return db.supply(c -> {
            List<Entry> out = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("SELECT * FROM sw_back WHERE player = ? ORDER BY idx")) {
                ps.setString(1, player.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) out.add(new Entry(Rows.location(rs, "world", "x", "y", "z", "yaw", "pitch"), rs.getString("reason"), rs.getLong("ts")));
                }
            }
            return out;
        });
    }

    /** Replaces the stored history of a player with the given list (most recent first). */
    public void saveAll(UUID player, List<Entry> entries) {
        List<Entry> copy = List.copyOf(entries);
        db.write(c -> {
            boolean auto = c.getAutoCommit();
            c.setAutoCommit(false);
            try {
                try (PreparedStatement del = c.prepareStatement("DELETE FROM sw_back WHERE player = ?")) {
                    del.setString(1, player.toString());
                    del.executeUpdate();
                }
                try (PreparedStatement ins = c.prepareStatement("INSERT INTO sw_back (player, idx, world, x, y, z, yaw, pitch, reason, ts) VALUES (?,?,?,?,?,?,?,?,?,?)")) {
                    for (int i = 0; i < copy.size(); i++) {
                        Entry e = copy.get(i);
                        ins.setString(1, player.toString());
                        ins.setInt(2, i);
                        int n = Rows.bind(ins, 3, e.location());
                        ins.setString(n++, e.reason());
                        ins.setLong(n, e.timestamp());
                        ins.addBatch();
                    }
                    ins.executeBatch();
                }
                c.commit();
            } catch (java.sql.SQLException | RuntimeException ex) {
                c.rollback();
                throw ex;
            } finally {
                c.setAutoCommit(auto);
            }
        });
    }
}
