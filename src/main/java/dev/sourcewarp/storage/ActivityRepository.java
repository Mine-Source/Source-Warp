package dev.sourcewarp.storage;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Persistent activity / admin audit log. */
public final class ActivityRepository {
    public record Entry(long ts, String actorName, String action, String detail) { }

    private final Database db;

    public ActivityRepository(Database db) { this.db = db; }

    public void log(UUID actor, String actorName, String action, String detail) {
        long now = System.currentTimeMillis();
        db.write(c -> {
            try (PreparedStatement ps = c.prepareStatement("INSERT INTO sw_activity (ts, actor, actor_name, action, detail) VALUES (?,?,?,?,?)")) {
                ps.setLong(1, now);
                ps.setString(2, actor == null ? null : actor.toString());
                ps.setString(3, actorName == null ? "CONSOLE" : actorName);
                ps.setString(4, action);
                ps.setString(5, detail == null ? "" : (detail.length() > 250 ? detail.substring(0, 250) : detail));
                ps.executeUpdate();
            }
        });
    }

    public CompletableFuture<List<Entry>> recent(int limit) {
        return db.supply(c -> {
            List<Entry> out = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("SELECT ts, actor_name, action, detail FROM sw_activity ORDER BY id DESC LIMIT ?")) {
                ps.setInt(1, limit);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) out.add(new Entry(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4)));
                }
            }
            return out;
        });
    }

    /** Removes entries older than the retention period. */
    public void purgeOlderThan(long cutoffMillis) {
        db.write(c -> {
            try (PreparedStatement ps = c.prepareStatement("DELETE FROM sw_activity WHERE ts < ?")) {
                ps.setLong(1, cutoffMillis);
                ps.executeUpdate();
            }
        });
    }
}
