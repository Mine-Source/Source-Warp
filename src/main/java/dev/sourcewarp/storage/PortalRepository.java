package dev.sourcewarp.storage;

import dev.sourcewarp.model.LocationData;
import dev.sourcewarp.model.Portal;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

public final class PortalRepository {
    private final Database db;

    public PortalRepository(Database db) { this.db = db; }

    public CompletableFuture<List<Portal>> loadAll() {
        return db.supply(c -> {
            List<Portal> out = new ArrayList<>();
            try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT * FROM sw_portals")) {
                while (rs.next()) {
                    Portal p = new Portal();
                    p.name = rs.getString("name");
                    p.world = rs.getString("world");
                    p.minX = rs.getInt("min_x"); p.minY = rs.getInt("min_y"); p.minZ = rs.getInt("min_z");
                    p.maxX = rs.getInt("max_x"); p.maxY = rs.getInt("max_y"); p.maxZ = rs.getInt("max_z");
                    try { p.destType = Portal.DestType.valueOf(rs.getString("dest_type")); }
                    catch (IllegalArgumentException e) { p.destType = Portal.DestType.SPAWN; }
                    p.destRef = rs.getString("dest_ref");
                    String dw = rs.getString("dest_world");
                    if (dw != null) {
                        p.destLocation = new LocationData(dw, rs.getDouble("dest_x"), rs.getDouble("dest_y"), rs.getDouble("dest_z"),
                                rs.getFloat("dest_yaw"), rs.getFloat("dest_pitch"));
                    }
                    p.enabled = rs.getInt("enabled") == 1;
                    p.cooldownSeconds = rs.getInt("cooldown");
                    p.permission = rs.getString("permission");
                    p.cost = rs.getDouble("cost");
                    p.particles = rs.getInt("particles") == 1;
                    out.add(p);
                }
            }
            return out;
        });
    }

    public CompletableFuture<Void> save(Portal src) {
        Portal p = src.copy();
        return db.run(c -> {
            try (PreparedStatement del = c.prepareStatement("DELETE FROM sw_portals WHERE name = ?")) {
                del.setString(1, p.name);
                del.executeUpdate();
            }
            try (PreparedStatement ps = c.prepareStatement("INSERT INTO sw_portals (name, world, min_x, min_y, min_z, max_x, max_y, max_z, dest_type, "
                    + "dest_ref, dest_world, dest_x, dest_y, dest_z, dest_yaw, dest_pitch, enabled, cooldown, permission, cost, particles) "
                    + "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)")) {
                int i = 1;
                ps.setString(i++, p.name);
                ps.setString(i++, p.world);
                ps.setInt(i++, p.minX); ps.setInt(i++, p.minY); ps.setInt(i++, p.minZ);
                ps.setInt(i++, p.maxX); ps.setInt(i++, p.maxY); ps.setInt(i++, p.maxZ);
                ps.setString(i++, p.destType.name());
                ps.setString(i++, p.destRef == null ? "" : p.destRef);
                if (p.destLocation != null) {
                    i = Rows.bind(ps, i, p.destLocation);
                } else {
                    ps.setNull(i++, Types.VARCHAR);
                    ps.setNull(i++, Types.DOUBLE); ps.setNull(i++, Types.DOUBLE); ps.setNull(i++, Types.DOUBLE);
                    ps.setNull(i++, Types.FLOAT); ps.setNull(i++, Types.FLOAT);
                }
                ps.setInt(i++, p.enabled ? 1 : 0);
                ps.setInt(i++, p.cooldownSeconds);
                ps.setString(i++, p.permission == null ? "" : p.permission);
                ps.setDouble(i++, p.cost);
                ps.setInt(i, p.particles ? 1 : 0);
                ps.executeUpdate();
            }
        });
    }

    public CompletableFuture<Void> delete(String name) {
        return db.run(c -> {
            try (PreparedStatement ps = c.prepareStatement("DELETE FROM sw_portals WHERE name = ?")) {
                ps.setString(1, name);
                ps.executeUpdate();
            }
        });
    }
}
