package dev.sourcewarp.storage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.SQLException;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

class DatabaseTransactionTest {
    @TempDir Path tempDir;

    @Test
    void failedMultiStatementOperationRollsBackCompletely() throws Exception {
        Database db = new Database(new Database.Settings(Database.Type.SQLITE,
                tempDir.resolve("transaction-test.db").toString(), "localhost", 3306,
                "unused", "unused", "", 2, false), Logger.getLogger("SourceWarpTest"));
        try {
            db.blocking(c -> {
                try (var statement = c.createStatement()) {
                    statement.execute("CREATE TABLE transaction_probe (id INTEGER PRIMARY KEY, value TEXT NOT NULL)");
                }
                return null;
            });

            assertThrows(SQLException.class, () -> db.blocking(c -> db.inTransaction(c, tx -> {
                try (var insert = tx.prepareStatement("INSERT INTO transaction_probe (id, value) VALUES (?,?)")) {
                    insert.setInt(1, 1);
                    insert.setString(2, "must roll back");
                    insert.executeUpdate();
                }
                throw new SQLException("simulated second-step failure");
            })));

            int rows = db.blocking(c -> {
                try (var query = c.createStatement();
                     var result = query.executeQuery("SELECT COUNT(*) FROM transaction_probe")) {
                    return result.next() ? result.getInt(1) : -1;
                }
            });
            assertEquals(0, rows, "a failed multi-statement write must not leave partial data");
        } finally {
            db.close();
        }
    }
}
