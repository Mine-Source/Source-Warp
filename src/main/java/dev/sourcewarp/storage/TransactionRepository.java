package dev.sourcewarp.storage;

import dev.sourcewarp.model.Transaction;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public final class TransactionRepository {
    private final Database db;

    public TransactionRepository(Database db) { this.db = db; }

    /** Asynchronous append; this is the {@code EconomyService.Ledger} implementation. */
    public void record(Transaction t) {
        db.write(c -> {
            try (PreparedStatement ps = c.prepareStatement("INSERT INTO sw_transactions (ts, type, payer, payee, amount, fee, ref, status) VALUES (?,?,?,?,?,?,?,?)")) {
                ps.setLong(1, t.timestamp());
                ps.setString(2, t.type());
                if (t.payer() == null) ps.setNull(3, Types.VARCHAR); else ps.setString(3, t.payer().toString());
                if (t.payee() == null) ps.setNull(4, Types.VARCHAR); else ps.setString(4, t.payee().toString());
                ps.setDouble(5, t.amount());
                ps.setDouble(6, t.fee());
                ps.setString(7, t.ref() == null ? "" : t.ref());
                ps.setString(8, t.status());
                ps.executeUpdate();
            }
        });
    }

    private static Transaction read(ResultSet rs) throws java.sql.SQLException {
        return new Transaction(rs.getLong("id"), rs.getLong("ts"), rs.getString("type"), Rows.uuid(rs.getString("payer")),
                Rows.uuid(rs.getString("payee")), rs.getDouble("amount"), rs.getDouble("fee"), rs.getString("ref"), rs.getString("status"));
    }

    /** Latest transactions, optionally restricted to those involving {@code player} (null = all). */
    public CompletableFuture<List<Transaction>> recent(UUID player, int limit) {
        return db.supply(c -> {
            List<Transaction> out = new ArrayList<>();
            String sql = player == null
                    ? "SELECT * FROM sw_transactions ORDER BY id DESC LIMIT ?"
                    : "SELECT * FROM sw_transactions WHERE payer = ? OR payee = ? ORDER BY id DESC LIMIT ?";
            try (PreparedStatement ps = c.prepareStatement(sql)) {
                int i = 1;
                if (player != null) { ps.setString(i++, player.toString()); ps.setString(i++, player.toString()); }
                ps.setInt(i, limit);
                try (ResultSet rs = ps.executeQuery()) { while (rs.next()) out.add(read(rs)); }
            }
            return out;
        });
    }

    /** Net money received by an owner from completed player-warp entries. */
    public CompletableFuture<Double> earningsOf(UUID owner) {
        return db.supply(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT COALESCE(SUM(amount - fee),0) FROM sw_transactions "
                    + "WHERE payee = ? AND type = 'PLAYER_WARP_ENTRY' AND status = 'COMPLETED'")) {
                ps.setString(1, owner.toString());
                try (ResultSet rs = ps.executeQuery()) { return rs.next() ? rs.getDouble(1) : 0.0; }
            }
        });
    }
}
