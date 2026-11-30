package dev.sourcewarp.storage;

import dev.sourcewarp.model.Home;
import dev.sourcewarp.util.Text;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public final class HomeRepository {
    private final Database db;

    public HomeRepository(Database db) { this.db = db; }

    public CompletableFuture<List<Home>> loadFor(UUID owner) {
        return db.supply(c -> {
            List<Home> out = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("SELECT * FROM sw_homes WHERE owner = ? ORDER BY created_at")) {
                ps.setString(1, owner.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        Home h = new Home();
                        h.id = rs.getLong("id");
                        h.ownerUuid = owner;
                        h.name = rs.getString("name");
                        h.description = rs.getString("description");
                        h.icon = rs.getString("icon");
                        h.location = Rows.location(rs, "world", "x", "y", "z", "yaw", "pitch");
                        h.favorite = rs.getInt("favorite") == 1;
                        h.createdAt = rs.getLong("created_at");
                        out.add(h);
                    }
                }
            }
            return out;
        });
    }

    public CompletableFuture<Integer> countAll() {
        return db.supply(c -> {
            try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM sw_homes")) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        });
    }

    public CompletableFuture<Home> insert(Home src) {
        Home h = src.copy();
        return db.supply(c -> {
            try (PreparedStatement ps = c.prepareStatement("INSERT INTO sw_homes (owner, name, name_key, description, icon, world, x, y, z, yaw, pitch, "
                    + "favorite, created_at) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)")) {
                int i = 1;
                ps.setString(i++, h.ownerUuid.toString());
                ps.setString(i++, h.name);
                ps.setString(i++, Text.key(h.name));
                ps.setString(i++, h.description);
                ps.setString(i++, h.icon);
                i = Rows.bind(ps, i, h.location);
                ps.setInt(i++, h.favorite ? 1 : 0);
                ps.setLong(i, h.createdAt);
                ps.executeUpdate();
                h.id = db.lastInsertId(c);
            }
            return h;
        });
    }

    public CompletableFuture<Void> update(Home src) {
        Home h = src.copy();
        return db.run(c -> {
            try (PreparedStatement ps = c.prepareStatement("UPDATE sw_homes SET name=?, name_key=?, description=?, icon=?, world=?, x=?, y=?, z=?, "
                    + "yaw=?, pitch=?, favorite=? WHERE id=?")) {
                int i = 1;
                ps.setString(i++, h.name);
                ps.setString(i++, Text.key(h.name));
                ps.setString(i++, h.description);
                ps.setString(i++, h.icon);
                i = Rows.bind(ps, i, h.location);
                ps.setInt(i++, h.favorite ? 1 : 0);
                ps.setLong(i, h.id);
                ps.executeUpdate();
            }
        });
    }

    public CompletableFuture<Void> delete(long id) {
        return db.run(c -> {
            try (PreparedStatement ps = c.prepareStatement("DELETE FROM sw_homes WHERE id = ?")) {
                ps.setLong(1, id);
                ps.executeUpdate();
            }
        });
    }
}
