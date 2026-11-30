package dev.sourcewarp.storage;

import java.sql.SQLException;
import java.util.logging.Logger;

/** Facade owning the database and all repositories. */
public final class Storage implements AutoCloseable {
    public final Database db;
    public final ServerWarpRepository serverWarps;
    public final PlayerWarpRepository playerWarps;
    public final HomeRepository homes;
    public final SpawnRepository spawns;
    public final PortalRepository portals;
    public final TransactionRepository transactions;
    public final ReportRepository reports;
    public final PlayerRepository players;
    public final ActivityRepository activity;
    public final BackRepository back;
    private final int schemaVersion;

    public Storage(Database.Settings settings, Logger log) throws SQLException {
        this.db = new Database(settings, log);
        try {
            Migrations m = new Migrations(db, log);
            m.migrate();
            this.schemaVersion = m.latestVersion();
        } catch (SQLException | RuntimeException e) {
            db.close();
            throw e;
        }
        serverWarps = new ServerWarpRepository(db);
        playerWarps = new PlayerWarpRepository(db);
        homes = new HomeRepository(db);
        spawns = new SpawnRepository(db);
        portals = new PortalRepository(db);
        transactions = new TransactionRepository(db);
        reports = new ReportRepository(db);
        players = new PlayerRepository(db);
        activity = new ActivityRepository(db);
        back = new BackRepository(db);
    }

    public int schemaVersion() { return schemaVersion; }

    @Override public void close() { db.close(); }
}
