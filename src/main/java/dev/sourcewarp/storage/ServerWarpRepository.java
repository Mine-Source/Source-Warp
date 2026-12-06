package dev.sourcewarp.storage;

import dev.sourcewarp.model.ServerWarp;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public final class ServerWarpRepository {
    private final Database db;

    public ServerWarpRepository(Database db) { this.db = db; }

    public CompletableFuture<List<ServerWarp>> loadAll() {
        return db.supply(c -> {
            List<ServerWarp> out = new ArrayList<>();
            try (var st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT * FROM sw_server_warps")) {
                while (rs.next()) {
                    ServerWarp w = new ServerWarp();
                    w.name = rs.getString("name");
                    w.displayName = rs.getString("display_name");
                    w.description = rs.getString("description");
                    w.icon = rs.getString("icon");
                    w.category = rs.getString("category");
                    w.location = Rows.location(rs, "world", "x", "y", "z", "yaw", "pitch");
                    w.cost = rs.getDouble("cost");
                    w.permission = rs.getString("permission");
                    try { w.visibility = ServerWarp.Visibility.valueOf(rs.getString("visibility")); }
                    catch (IllegalArgumentException e) { w.visibility = ServerWarp.Visibility.PUBLIC; }
                    w.featured = rs.getInt("featured") == 1;
                    w.cooldownSeconds = rs.getInt("cooldown");
                    w.maxUses = rs.getInt("max_uses");
                    w.insecure = rs.getInt("insecure") == 1;
                    w.visits = rs.getLong("visits");
                    w.createdAt = rs.getLong("created_at");
                    out.add(w);
                }
            }
            return out;
        });
    }

    /** Insert or replace (editing a warp rewrites the row; visits are preserved by the caller). */
    public CompletableFuture<Void> save(ServerWarp w0) {
        ServerWarp w = w0.copy();
        return db.run(c -> db.inTransaction(c, tx -> {
            try (PreparedStatement del = tx.prepareStatement("DELETE FROM sw_server_warps WHERE name = ?")) {
                del.setString(1, w.name);
                del.executeUpdate();
            }
            try (PreparedStatement ps = tx.prepareStatement("INSERT INTO sw_server_warps (name, display_name, description, icon, category, "
                    + "world, x, y, z, yaw, pitch, cost, permission, visibility, featured, cooldown, max_uses, visits, created_at, insecure) "
                    + "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)")) {
                int i = 1;
                ps.setString(i++, w.name);
                ps.setString(i++, w.displayName);
                ps.setString(i++, w.description);
                ps.setString(i++, w.icon);
                ps.setString(i++, w.category);
                i = Rows.bind(ps, i, w.location);
                ps.setDouble(i++, w.cost);
                ps.setString(i++, w.permission == null ? "" : w.permission);
                ps.setString(i++, w.visibility.name());
                ps.setInt(i++, w.featured ? 1 : 0);
                ps.setInt(i++, w.cooldownSeconds);
                ps.setInt(i++, w.maxUses);
                ps.setLong(i++, w.visits);
                ps.setLong(i++, w.createdAt);
                ps.setInt(i, w.insecure ? 1 : 0);
                ps.executeUpdate();
            }
            return null;
        }));
    }

    public CompletableFuture<Void> delete(String name) {
        return db.run(c -> db.inTransaction(c, tx -> {
            try (PreparedStatement ps = tx.prepareStatement("DELETE FROM sw_server_warps WHERE name = ?")) {
                ps.setString(1, name);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = tx.prepareStatement("DELETE FROM sw_warp_uses WHERE warp = ?")) {
                ps.setString(1, name);
                ps.executeUpdate();
            }
            return null;
        }));
    }

    public void addVisit(String name) {
        db.write(c -> {
            try (PreparedStatement ps = c.prepareStatement("UPDATE sw_server_warps SET visits = visits + 1 WHERE name = ?")) {
                ps.setString(1, name);
                ps.executeUpdate();
            }
        });
    }

    public CompletableFuture<Integer> usesOf(String warp, UUID player) {
        return db.supply(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT uses FROM sw_warp_uses WHERE warp = ? AND player = ?")) {
                ps.setString(1, warp);
                ps.setString(2, player.toString());
                try (ResultSet rs = ps.executeQuery()) { return rs.next() ? rs.getInt(1) : 0; }
            }
        });
    }

    public void incrementUses(String warp, UUID player) {
        db.write(c -> {
            try (PreparedStatement up = c.prepareStatement("UPDATE sw_warp_uses SET uses = uses + 1 WHERE warp = ? AND player = ?")) {
                up.setString(1, warp);
                up.setString(2, player.toString());
                if (up.executeUpdate() == 0) {
                    try (PreparedStatement ins = c.prepareStatement("INSERT INTO sw_warp_uses (warp, player, uses) VALUES (?,?,1)")) {
                        ins.setString(1, warp);
                        ins.setString(2, player.toString());
                        ins.executeUpdate();
                    }
                }
            }
        });
    }


    public CompletableFuture<Set<String>> loadFavorites(UUID player) {
        return db.supply(c -> {
            Set<String> out = new HashSet<>();
            try (PreparedStatement ps = c.prepareStatement("SELECT warp_name FROM sw_server_favorites WHERE player = ?")) {
                ps.setString(1, player.toString());
                try (ResultSet rs = ps.executeQuery()) { while (rs.next()) out.add(rs.getString(1)); }
            }
            return out;
        });
    }

    public void setFavorite(UUID player, String warpName, boolean favorite) {
        db.write(c -> {
            try (PreparedStatement del = c.prepareStatement("DELETE FROM sw_server_favorites WHERE player = ? AND warp_name = ?")) {
                del.setString(1, player.toString());
                del.setString(2, warpName);
                del.executeUpdate();
            }
            if (favorite) {
                try (PreparedStatement ins = c.prepareStatement("INSERT INTO sw_server_favorites (player, warp_name) VALUES (?,?)")) {
                    ins.setString(1, player.toString());
                    ins.setString(2, warpName);
                    ins.executeUpdate();
                }
            }
        });
    }

    /** Drops favourites pointing at a deleted warp. */
    public void clearFavorites(String warpName) {
        db.write(c -> {
            try (PreparedStatement ps = c.prepareStatement("DELETE FROM sw_server_favorites WHERE warp_name = ?")) {
                ps.setString(1, warpName);
                ps.executeUpdate();
            }
        });
    }
}
