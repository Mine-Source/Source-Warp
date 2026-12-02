package dev.sourcewarp.storage;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;

/**
 * Versioned, forward-only schema migrations. Each step runs in its own transaction and is recorded in
 * {@code sw_schema}. To change the schema in a future release, append a new step; never edit old ones.
 */
public final class Migrations {

    @FunctionalInterface interface Step { void apply(Connection c, Database db) throws SQLException; }

    private final Database db;
    private final Logger log;
    private final List<Step> steps = new ArrayList<>();

    public Migrations(Database db, Logger log) {
        this.db = db;
        this.log = log;
        steps.add(Migrations::v1);
        steps.add(Migrations::v2);
        steps.add(Migrations::v3);
    }

    public int latestVersion() { return steps.size(); }

    public int currentVersion(Connection c) throws SQLException {
        try (Statement st = c.createStatement()) {
            st.execute("CREATE TABLE IF NOT EXISTS sw_schema (version INT NOT NULL, applied_at BIGINT NOT NULL)");
            try (ResultSet rs = st.executeQuery("SELECT MAX(version) FROM sw_schema")) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    public void migrate() throws SQLException {
        db.blocking(c -> {
            int current = currentVersion(c);
            boolean auto = c.getAutoCommit();
            c.setAutoCommit(false);
            try {
                for (int v = current; v < steps.size(); v++) {
                    log.info("Applying database migration v" + (v + 1));
                    steps.get(v).apply(c, db);
                    try (var ps = c.prepareStatement("INSERT INTO sw_schema(version, applied_at) VALUES (?, ?)")) {
                        ps.setInt(1, v + 1);
                        ps.setLong(2, System.currentTimeMillis());
                        ps.executeUpdate();
                    }
                    c.commit();
                }
            } catch (SQLException | RuntimeException e) {
                c.rollback();
                throw e;
            } finally {
                c.setAutoCommit(auto);
            }
            return null;
        });
    }

    private static void v1(Connection c, Database db) throws SQLException {
        String pk = db.pk();
        try (Statement st = c.createStatement()) {
            st.execute("CREATE TABLE sw_server_warps (name VARCHAR(48) PRIMARY KEY, display_name VARCHAR(64) NOT NULL, "
                    + "description VARCHAR(256) NOT NULL DEFAULT '', icon VARCHAR(48) NOT NULL, category VARCHAR(32) NOT NULL, "
                    + "world VARCHAR(64) NOT NULL, x DOUBLE NOT NULL, y DOUBLE NOT NULL, z DOUBLE NOT NULL, yaw FLOAT NOT NULL, pitch FLOAT NOT NULL, "
                    + "cost DOUBLE NOT NULL DEFAULT 0, permission VARCHAR(128) NOT NULL DEFAULT '', visibility VARCHAR(16) NOT NULL, "
                    + "featured INT NOT NULL DEFAULT 0, cooldown INT NOT NULL DEFAULT 0, max_uses INT NOT NULL DEFAULT 0, "
                    + "visits BIGINT NOT NULL DEFAULT 0, created_at BIGINT NOT NULL)");

            st.execute("CREATE TABLE sw_warp_uses (warp VARCHAR(48) NOT NULL, player VARCHAR(36) NOT NULL, uses INT NOT NULL, "
                    + "PRIMARY KEY (warp, player))");

            st.execute("CREATE TABLE sw_player_warps (id " + pk + ", owner VARCHAR(36) NOT NULL, owner_name VARCHAR(32) NOT NULL, "
                    + "name VARCHAR(48) NOT NULL, name_key VARCHAR(48) NOT NULL, description VARCHAR(256) NOT NULL DEFAULT '', "
                    + "icon VARCHAR(48) NOT NULL, category VARCHAR(32) NOT NULL, world VARCHAR(64) NOT NULL, "
                    + "x DOUBLE NOT NULL, y DOUBLE NOT NULL, z DOUBLE NOT NULL, yaw FLOAT NOT NULL, pitch FLOAT NOT NULL, "
                    + "price DOUBLE NOT NULL DEFAULT 0, is_public INT NOT NULL DEFAULT 1, active INT NOT NULL DEFAULT 1, "
                    + "suspended INT NOT NULL DEFAULT 0, visits BIGINT NOT NULL DEFAULT 0, earnings DOUBLE NOT NULL DEFAULT 0, "
                    + "created_at BIGINT NOT NULL, rating_sum INT NOT NULL DEFAULT 0, rating_count INT NOT NULL DEFAULT 0, "
                    + "favorites INT NOT NULL DEFAULT 0, UNIQUE (name_key))");
            st.execute("CREATE INDEX idx_pw_owner ON sw_player_warps (owner)");
            st.execute("CREATE INDEX idx_pw_category ON sw_player_warps (category)");

            st.execute("CREATE TABLE sw_ratings (warp_id BIGINT NOT NULL, player VARCHAR(36) NOT NULL, stars INT NOT NULL, "
                    + "created_at BIGINT NOT NULL, PRIMARY KEY (warp_id, player))");
            st.execute("CREATE TABLE sw_favorites (player VARCHAR(36) NOT NULL, warp_id BIGINT NOT NULL, "
                    + "created_at BIGINT NOT NULL, PRIMARY KEY (player, warp_id))");
            st.execute("CREATE INDEX idx_fav_warp ON sw_favorites (warp_id)");

            st.execute("CREATE TABLE sw_homes (id " + pk + ", owner VARCHAR(36) NOT NULL, name VARCHAR(32) NOT NULL, "
                    + "name_key VARCHAR(32) NOT NULL, description VARCHAR(128) NOT NULL DEFAULT '', icon VARCHAR(48) NOT NULL, "
                    + "world VARCHAR(64) NOT NULL, x DOUBLE NOT NULL, y DOUBLE NOT NULL, z DOUBLE NOT NULL, yaw FLOAT NOT NULL, pitch FLOAT NOT NULL, "
                    + "favorite INT NOT NULL DEFAULT 0, created_at BIGINT NOT NULL, UNIQUE (owner, name_key))");

            st.execute("CREATE TABLE sw_spawns (skey VARCHAR(80) PRIMARY KEY, world VARCHAR(64) NOT NULL, "
                    + "x DOUBLE NOT NULL, y DOUBLE NOT NULL, z DOUBLE NOT NULL, yaw FLOAT NOT NULL, pitch FLOAT NOT NULL)");

            st.execute("CREATE TABLE sw_portals (name VARCHAR(48) PRIMARY KEY, world VARCHAR(64) NOT NULL, "
                    + "min_x INT NOT NULL, min_y INT NOT NULL, min_z INT NOT NULL, max_x INT NOT NULL, max_y INT NOT NULL, max_z INT NOT NULL, "
                    + "dest_type VARCHAR(16) NOT NULL, dest_ref VARCHAR(128) NOT NULL DEFAULT '', "
                    + "dest_world VARCHAR(64), dest_x DOUBLE, dest_y DOUBLE, dest_z DOUBLE, dest_yaw FLOAT, dest_pitch FLOAT, "
                    + "enabled INT NOT NULL DEFAULT 1, cooldown INT NOT NULL DEFAULT 3, permission VARCHAR(128) NOT NULL DEFAULT '', "
                    + "cost DOUBLE NOT NULL DEFAULT 0, particles INT NOT NULL DEFAULT 1)");

            st.execute("CREATE TABLE sw_transactions (id " + pk + ", ts BIGINT NOT NULL, type VARCHAR(32) NOT NULL, "
                    + "payer VARCHAR(36), payee VARCHAR(36), amount DOUBLE NOT NULL, fee DOUBLE NOT NULL DEFAULT 0, "
                    + "ref VARCHAR(128) NOT NULL DEFAULT '', status VARCHAR(16) NOT NULL)");
            st.execute("CREATE INDEX idx_tx_payer ON sw_transactions (payer)");
            st.execute("CREATE INDEX idx_tx_payee ON sw_transactions (payee)");
            st.execute("CREATE INDEX idx_tx_ts ON sw_transactions (ts)");

            st.execute("CREATE TABLE sw_reports (id " + pk + ", warp_id BIGINT NOT NULL, warp_name VARCHAR(48) NOT NULL, "
                    + "reporter VARCHAR(36) NOT NULL, reporter_name VARCHAR(32) NOT NULL, reason VARCHAR(256) NOT NULL, "
                    + "created_at BIGINT NOT NULL, status VARCHAR(12) NOT NULL DEFAULT 'OPEN')");
            st.execute("CREATE INDEX idx_rep_status ON sw_reports (status)");

            st.execute("CREATE TABLE sw_back (player VARCHAR(36) NOT NULL, idx INT NOT NULL, world VARCHAR(64) NOT NULL, "
                    + "x DOUBLE NOT NULL, y DOUBLE NOT NULL, z DOUBLE NOT NULL, yaw FLOAT NOT NULL, pitch FLOAT NOT NULL, "
                    + "reason VARCHAR(16) NOT NULL, ts BIGINT NOT NULL, PRIMARY KEY (player, idx))");

            st.execute("CREATE TABLE sw_players (uuid VARCHAR(36) PRIMARY KEY, name VARCHAR(32) NOT NULL, "
                    + "language VARCHAR(8), tp_enabled INT NOT NULL DEFAULT 1, last_seen BIGINT NOT NULL DEFAULT 0)");
            st.execute("CREATE INDEX idx_players_name ON sw_players (name)");

            st.execute("CREATE TABLE sw_tp_ignore (player VARCHAR(36) NOT NULL, ignored VARCHAR(36) NOT NULL, "
                    + "PRIMARY KEY (player, ignored))");

            st.execute("CREATE TABLE sw_activity (id " + pk + ", ts BIGINT NOT NULL, actor VARCHAR(36), actor_name VARCHAR(32), "
                    + "action VARCHAR(32) NOT NULL, detail VARCHAR(256) NOT NULL DEFAULT '')");
            st.execute("CREATE INDEX idx_act_ts ON sw_activity (ts)");
        }
    }

    /**
     * v2: per-day visit counters (recent-usage ranking of player warps) and the extended portal model
     * (fill block, particles, sounds, commands).
     */
    /** v3: "insecure" flag (skip the safe-spot search) on server warps and portals. */
    private static void v3(Connection c, Database db) throws SQLException {
        try (Statement st = c.createStatement()) {
            st.execute("ALTER TABLE sw_server_warps ADD COLUMN insecure INT NOT NULL DEFAULT 0");
            st.execute("ALTER TABLE sw_portals ADD COLUMN insecure INT NOT NULL DEFAULT 0");
        }
    }

    private static void v2(Connection c, Database db) throws SQLException {
        try (Statement st = c.createStatement()) {
            st.execute("CREATE TABLE sw_visit_daily (warp_id BIGINT NOT NULL, day INT NOT NULL, visits INT NOT NULL DEFAULT 0, "
                    + "PRIMARY KEY (warp_id, day))");
            st.execute("CREATE INDEX idx_visit_day ON sw_visit_daily (day)");

            st.execute("ALTER TABLE sw_portals ADD COLUMN fill_type VARCHAR(16) NOT NULL DEFAULT 'NONE'");
            st.execute("ALTER TABLE sw_portals ADD COLUMN fill_material VARCHAR(64) NOT NULL DEFAULT ''");
            st.execute("ALTER TABLE sw_portals ADD COLUMN particle VARCHAR(64) NOT NULL DEFAULT ''");
            st.execute("ALTER TABLE sw_portals ADD COLUMN particle_mode VARCHAR(12) NOT NULL DEFAULT 'EDGES'");
            st.execute("ALTER TABLE sw_portals ADD COLUMN particle_count INT NOT NULL DEFAULT 1");
            st.execute("ALTER TABLE sw_portals ADD COLUMN sound_enter VARCHAR(100) NOT NULL DEFAULT ''");
            st.execute("ALTER TABLE sw_portals ADD COLUMN sound_arrive VARCHAR(100) NOT NULL DEFAULT ''");
            st.execute("ALTER TABLE sw_portals ADD COLUMN sound_volume DOUBLE NOT NULL DEFAULT 1");
            st.execute("ALTER TABLE sw_portals ADD COLUMN sound_pitch DOUBLE NOT NULL DEFAULT 1");
            st.execute("ALTER TABLE sw_portals ADD COLUMN commands VARCHAR(4000) NOT NULL DEFAULT ''");
        }
    }
}
