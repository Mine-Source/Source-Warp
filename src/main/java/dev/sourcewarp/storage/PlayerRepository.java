package dev.sourcewarp.storage;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Per-player settings (language, tp toggle) and the /tpignore list. */
public final class PlayerRepository {
    public record Settings(String language, boolean tpEnabled, Set<UUID> ignored) { }

    private final Database db;

    public PlayerRepository(Database db) { this.db = db; }

    public CompletableFuture<Settings> load(UUID id, String name) {
        return db.supply(c -> {
            String lang = null;
            boolean tp = true;
            try (PreparedStatement ps = c.prepareStatement("SELECT language, tp_enabled FROM sw_players WHERE uuid = ?")) {
                ps.setString(1, id.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) { lang = rs.getString(1); tp = rs.getInt(2) == 1; }
                }
            }
            Set<UUID> ignored = new HashSet<>();
            try (PreparedStatement ps = c.prepareStatement("SELECT ignored FROM sw_tp_ignore WHERE player = ?")) {
                ps.setString(1, id.toString());
                try (ResultSet rs = ps.executeQuery()) { while (rs.next()) ignored.add(UUID.fromString(rs.getString(1))); }
            }
            upsertIdentity(c, id, name, lang, tp);
            return new Settings(lang, tp, ignored);
        });
    }

    private void upsertIdentity(java.sql.Connection c, UUID id, String name, String lang, boolean tp) throws java.sql.SQLException {
        db.inTransaction(c, tx -> {
            try (PreparedStatement del = tx.prepareStatement("DELETE FROM sw_players WHERE uuid = ?")) {
                del.setString(1, id.toString());
                del.executeUpdate();
            }
            try (PreparedStatement ps = tx.prepareStatement("INSERT INTO sw_players (uuid, name, language, tp_enabled, last_seen) VALUES (?,?,?,?,?)")) {
                ps.setString(1, id.toString());
                ps.setString(2, name);
                ps.setString(3, lang);
                ps.setInt(4, tp ? 1 : 0);
                ps.setLong(5, System.currentTimeMillis());
                ps.executeUpdate();
            }
            return null;
        });
    }

    public void saveSettings(UUID id, String name, String language, boolean tpEnabled) {
        db.write(c -> upsertIdentity(c, id, name, language, tpEnabled));
    }

    public void setIgnored(UUID player, UUID target, boolean ignored) {
        db.write(c -> db.inTransaction(c, tx -> {
            try (PreparedStatement del = tx.prepareStatement("DELETE FROM sw_tp_ignore WHERE player = ? AND ignored = ?")) {
                del.setString(1, player.toString());
                del.setString(2, target.toString());
                del.executeUpdate();
            }
            if (ignored) {
                try (PreparedStatement ins = tx.prepareStatement("INSERT INTO sw_tp_ignore (player, ignored) VALUES (?,?)")) {
                    ins.setString(1, player.toString());
                    ins.setString(2, target.toString());
                    ins.executeUpdate();
                }
            }
            return null;
        }));
    }

    /** Resolves a known player name (case-insensitive) to a UUID for offline lookups such as warp owners. */
    public CompletableFuture<UUID> findByName(String name) {
        return db.supply(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT uuid FROM sw_players WHERE LOWER(name) = LOWER(?)")) {
                ps.setString(1, name);
                try (ResultSet rs = ps.executeQuery()) { return rs.next() ? UUID.fromString(rs.getString(1)) : null; }
            }
        });
    }
}
