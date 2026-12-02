package dev.sourcewarp.storage;

import dev.sourcewarp.model.Report;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

public final class ReportRepository {
    private final Database db;

    public ReportRepository(Database db) { this.db = db; }

    public CompletableFuture<Report> insert(Report src) {
        return db.supply(c -> {
            try (PreparedStatement ps = c.prepareStatement("INSERT INTO sw_reports (warp_id, warp_name, reporter, reporter_name, reason, created_at, status) "
                    + "VALUES (?,?,?,?,?,?,?)")) {
                ps.setLong(1, src.warpId);
                ps.setString(2, src.warpName);
                ps.setString(3, src.reporterUuid.toString());
                ps.setString(4, src.reporterName);
                ps.setString(5, src.reason);
                ps.setLong(6, src.createdAt);
                ps.setString(7, src.status.name());
                ps.executeUpdate();
                src.id = db.lastInsertId(c);
            }
            return src;
        });
    }

    public CompletableFuture<List<Report>> list(Report.Status status, int limit) {
        return db.supply(c -> {
            List<Report> out = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("SELECT * FROM sw_reports WHERE status = ? ORDER BY id DESC LIMIT ?")) {
                ps.setString(1, status.name());
                ps.setInt(2, limit);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        Report r = new Report();
                        r.id = rs.getLong("id");
                        r.warpId = rs.getLong("warp_id");
                        r.warpName = rs.getString("warp_name");
                        r.reporterUuid = java.util.UUID.fromString(rs.getString("reporter"));
                        r.reporterName = rs.getString("reporter_name");
                        r.reason = rs.getString("reason");
                        r.createdAt = rs.getLong("created_at");
                        r.status = Report.Status.valueOf(rs.getString("status"));
                        out.add(r);
                    }
                }
            }
            return out;
        });
    }

    public CompletableFuture<Boolean> hasOpenReport(long warpId, java.util.UUID reporter) {
        return db.supply(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT 1 FROM sw_reports WHERE warp_id = ? AND reporter = ? AND status = 'OPEN'")) {
                ps.setLong(1, warpId);
                ps.setString(2, reporter.toString());
                try (ResultSet rs = ps.executeQuery()) { return rs.next(); }
            }
        });
    }

    public CompletableFuture<Void> setStatus(long id, Report.Status status) {
        return db.run(c -> {
            try (PreparedStatement ps = c.prepareStatement("UPDATE sw_reports SET status = ? WHERE id = ?")) {
                ps.setString(1, status.name());
                ps.setLong(2, id);
                ps.executeUpdate();
            }
        });
    }

    public CompletableFuture<Integer> countOpen() {
        return db.supply(c -> {
            try (var st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM sw_reports WHERE status = 'OPEN'")) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        });
    }
}
