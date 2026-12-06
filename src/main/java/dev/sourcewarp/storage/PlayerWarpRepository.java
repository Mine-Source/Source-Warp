package dev.sourcewarp.storage;

import dev.sourcewarp.model.PlayerWarp;
import dev.sourcewarp.util.Text;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public final class PlayerWarpRepository {
    private final Database db;

    public PlayerWarpRepository(Database db) { this.db = db; }

    private static PlayerWarp read(ResultSet rs) throws SQLException {
        PlayerWarp w = new PlayerWarp();
        w.id = rs.getLong("id");
        w.ownerUuid = UUID.fromString(rs.getString("owner"));
        w.ownerName = rs.getString("owner_name");
        w.name = rs.getString("name");
        w.description = rs.getString("description");
        w.icon = rs.getString("icon");
        w.category = rs.getString("category");
        w.location = Rows.location(rs, "world", "x", "y", "z", "yaw", "pitch");
        w.price = rs.getDouble("price");
        w.publicWarp = rs.getInt("is_public") == 1;
        w.active = rs.getInt("active") == 1;
        w.suspended = rs.getInt("suspended") == 1;
        w.visits = rs.getLong("visits");
        w.earnings = rs.getDouble("earnings");
        w.createdAt = rs.getLong("created_at");
        w.ratingSum = rs.getInt("rating_sum");
        w.ratingCount = rs.getInt("rating_count");
        w.favoritesCount = rs.getInt("favorites");
        return w;
    }

    public CompletableFuture<List<PlayerWarp>> loadAll() {
        return db.supply(c -> {
            List<PlayerWarp> out = new ArrayList<>();
            try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT * FROM sw_player_warps")) {
                while (rs.next()) out.add(read(rs));
            }
            return out;
        });
    }

    /** Inserts a new warp and returns it with its generated id. Fails with a SQLException on duplicate name. */
    public CompletableFuture<PlayerWarp> insert(PlayerWarp src) {
        PlayerWarp w = src.copy();
        return db.supply(c -> {
            try (PreparedStatement ps = c.prepareStatement("INSERT INTO sw_player_warps (owner, owner_name, name, name_key, description, icon, "
                    + "category, world, x, y, z, yaw, pitch, price, is_public, active, suspended, visits, earnings, created_at, "
                    + "rating_sum, rating_count, favorites) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)")) {
                int i = 1;
                ps.setString(i++, w.ownerUuid.toString());
                ps.setString(i++, w.ownerName);
                ps.setString(i++, w.name);
                ps.setString(i++, Text.key(w.name));
                ps.setString(i++, w.description);
                ps.setString(i++, w.icon);
                ps.setString(i++, w.category);
                i = Rows.bind(ps, i, w.location);
                ps.setDouble(i++, w.price);
                ps.setInt(i++, w.publicWarp ? 1 : 0);
                ps.setInt(i++, w.active ? 1 : 0);
                ps.setInt(i++, w.suspended ? 1 : 0);
                ps.setLong(i++, w.visits);
                ps.setDouble(i++, w.earnings);
                ps.setLong(i++, w.createdAt);
                ps.setInt(i++, w.ratingSum);
                ps.setInt(i++, w.ratingCount);
                ps.setInt(i, w.favoritesCount);
                ps.executeUpdate();
                w.id = db.lastInsertId(c);
            }
            return w;
        });
    }

    /** Persists editable fields (not counters, which have atomic increment methods). */
    public CompletableFuture<Void> update(PlayerWarp src) {
        PlayerWarp w = src.copy();
        return db.run(c -> {
            try (PreparedStatement ps = c.prepareStatement("UPDATE sw_player_warps SET owner_name=?, name=?, name_key=?, description=?, icon=?, "
                    + "category=?, world=?, x=?, y=?, z=?, yaw=?, pitch=?, price=?, is_public=?, active=?, suspended=? WHERE id=?")) {
                int i = 1;
                ps.setString(i++, w.ownerName);
                ps.setString(i++, w.name);
                ps.setString(i++, Text.key(w.name));
                ps.setString(i++, w.description);
                ps.setString(i++, w.icon);
                ps.setString(i++, w.category);
                i = Rows.bind(ps, i, w.location);
                ps.setDouble(i++, w.price);
                ps.setInt(i++, w.publicWarp ? 1 : 0);
                ps.setInt(i++, w.active ? 1 : 0);
                ps.setInt(i++, w.suspended ? 1 : 0);
                ps.setLong(i, w.id);
                ps.executeUpdate();
            }
        });
    }

    public CompletableFuture<Void> delete(long id) {
        return db.run(c -> db.inTransaction(c, tx -> {
            for (String sql : new String[]{"DELETE FROM sw_ratings WHERE warp_id = ?", "DELETE FROM sw_favorites WHERE warp_id = ?", "DELETE FROM sw_visit_daily WHERE warp_id = ?",
                    "DELETE FROM sw_player_warps WHERE id = ?"}) {
                try (PreparedStatement ps = tx.prepareStatement(sql)) {
                    ps.setLong(1, id);
                    ps.executeUpdate();
                }
            }
            return null;
        }));
    }

    /** UTC day number used by the per-day visit counters. */
    public static int dayOf(long epochMillis) { return (int) (epochMillis / 86_400_000L); }

    public void addVisit(long id) {
        int day = dayOf(System.currentTimeMillis());
        db.write(c -> db.inTransaction(c, tx -> {
            try (PreparedStatement ps = tx.prepareStatement("UPDATE sw_player_warps SET visits = visits + 1 WHERE id = ?")) {
                ps.setLong(1, id);
                ps.executeUpdate();
            }
            String upsert = db.isSqlite()
                    ? "INSERT INTO sw_visit_daily (warp_id, day, visits) VALUES (?,?,1) ON CONFLICT(warp_id, day) DO UPDATE SET visits = visits + 1"
                    : "INSERT INTO sw_visit_daily (warp_id, day, visits) VALUES (?,?,1) ON DUPLICATE KEY UPDATE visits = visits + 1";
            try (PreparedStatement ps = tx.prepareStatement(upsert)) {
                ps.setLong(1, id);
                ps.setInt(2, day);
                ps.executeUpdate();
            }
            return null;
        }));
    }

    /** Visits per warp id since {@code sinceDay} (inclusive). Warps without visits are absent from the map. */
    public CompletableFuture<Map<Long, Long>> recentVisits(int sinceDay) {
        return db.supply(c -> {
            Map<Long, Long> out = new HashMap<>();
            try (PreparedStatement ps = c.prepareStatement("SELECT warp_id, SUM(visits) FROM sw_visit_daily WHERE day >= ? GROUP BY warp_id")) {
                ps.setInt(1, sinceDay);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) out.put(rs.getLong(1), rs.getLong(2));
                }
            }
            return out;
        });
    }

    /** Drops daily counters older than {@code beforeDay}; keeps the table small. */
    public void purgeVisitsBefore(int beforeDay) {
        db.write(c -> {
            try (PreparedStatement ps = c.prepareStatement("DELETE FROM sw_visit_daily WHERE day < ?")) {
                ps.setInt(1, beforeDay);
                ps.executeUpdate();
            }
        });
    }

    public void addEarnings(long id, double amount) {
        db.write(c -> {
            try (PreparedStatement ps = c.prepareStatement("UPDATE sw_player_warps SET earnings = earnings + ? WHERE id = ?")) {
                ps.setDouble(1, amount);
                ps.setLong(2, id);
                ps.executeUpdate();
            }
        });
    }

    // ---- ratings ----

    /** Sets (or replaces) a rating and recomputes the aggregate from the ratings table. Returns {sum,count}. */
    public CompletableFuture<int[]> rate(long warpId, UUID player, int stars) {
        return db.supply(c -> {
            boolean auto = c.getAutoCommit();
            c.setAutoCommit(false);
            try {
                try (PreparedStatement del = c.prepareStatement("DELETE FROM sw_ratings WHERE warp_id = ? AND player = ?")) {
                    del.setLong(1, warpId);
                    del.setString(2, player.toString());
                    del.executeUpdate();
                }
                try (PreparedStatement ins = c.prepareStatement("INSERT INTO sw_ratings (warp_id, player, stars, created_at) VALUES (?,?,?,?)")) {
                    ins.setLong(1, warpId);
                    ins.setString(2, player.toString());
                    ins.setInt(3, stars);
                    ins.setLong(4, System.currentTimeMillis());
                    ins.executeUpdate();
                }
                int sum = 0, count = 0;
                try (PreparedStatement q = c.prepareStatement("SELECT COALESCE(SUM(stars),0), COUNT(*) FROM sw_ratings WHERE warp_id = ?")) {
                    q.setLong(1, warpId);
                    try (ResultSet rs = q.executeQuery()) {
                        if (rs.next()) { sum = rs.getInt(1); count = rs.getInt(2); }
                    }
                }
                try (PreparedStatement up = c.prepareStatement("UPDATE sw_player_warps SET rating_sum = ?, rating_count = ? WHERE id = ?")) {
                    up.setInt(1, sum);
                    up.setInt(2, count);
                    up.setLong(3, warpId);
                    up.executeUpdate();
                }
                c.commit();
                return new int[]{sum, count};
            } catch (SQLException | RuntimeException e) {
                c.rollback();
                throw e;
            } finally {
                c.setAutoCommit(auto);
            }
        });
    }

    public CompletableFuture<Integer> ratingOf(long warpId, UUID player) {
        return db.supply(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT stars FROM sw_ratings WHERE warp_id = ? AND player = ?")) {
                ps.setLong(1, warpId);
                ps.setString(2, player.toString());
                try (ResultSet rs = ps.executeQuery()) { return rs.next() ? rs.getInt(1) : 0; }
            }
        });
    }

    // ---- favorites ----

    /** Favorites of one player (loaded when they join, so the whole table is never held in memory). */
    public CompletableFuture<Set<Long>> loadFavorites(UUID player) {
        return db.supply(c -> {
            Set<Long> out = new HashSet<>();
            try (PreparedStatement ps = c.prepareStatement("SELECT warp_id FROM sw_favorites WHERE player = ?")) {
                ps.setString(1, player.toString());
                try (ResultSet rs = ps.executeQuery()) { while (rs.next()) out.add(rs.getLong(1)); }
            }
            return out;
        });
    }

    public void setFavorite(UUID player, long warpId, boolean favorite) {
        db.write(c -> db.inTransaction(c, tx -> {
            try (PreparedStatement del = tx.prepareStatement("DELETE FROM sw_favorites WHERE player = ? AND warp_id = ?")) {
                del.setString(1, player.toString());
                del.setLong(2, warpId);
                del.executeUpdate();
            }
            if (favorite) {
                try (PreparedStatement ins = tx.prepareStatement("INSERT INTO sw_favorites (player, warp_id, created_at) VALUES (?,?,?)")) {
                    ins.setString(1, player.toString());
                    ins.setLong(2, warpId);
                    ins.setLong(3, System.currentTimeMillis());
                    ins.executeUpdate();
                }
            }
            try (PreparedStatement up = tx.prepareStatement("UPDATE sw_player_warps SET favorites = (SELECT COUNT(*) FROM sw_favorites WHERE warp_id = ?) WHERE id = ?")) {
                up.setLong(1, warpId);
                up.setLong(2, warpId);
                up.executeUpdate();
            }
            return null;
        }));
    }
}
