package dev.sourcewarp.storage;

import dev.sourcewarp.model.LocationData;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;

/** Shared JDBC helpers for reading/writing common column groups. */
final class Rows {
    private Rows() { }

    static LocationData location(ResultSet rs, String world, String x, String y, String z, String yaw, String pitch) throws SQLException {
        return new LocationData(rs.getString(world), rs.getDouble(x), rs.getDouble(y), rs.getDouble(z),
                rs.getFloat(yaw), rs.getFloat(pitch));
    }

    /** Binds world,x,y,z,yaw,pitch starting at {@code idx}; returns the next index. */
    static int bind(PreparedStatement ps, int idx, LocationData l) throws SQLException {
        ps.setString(idx++, l.world());
        ps.setDouble(idx++, l.x());
        ps.setDouble(idx++, l.y());
        ps.setDouble(idx++, l.z());
        ps.setFloat(idx++, l.yaw());
        ps.setFloat(idx++, l.pitch());
        return idx;
    }

    static UUID uuid(String s) { return s == null ? null : UUID.fromString(s); }
}
