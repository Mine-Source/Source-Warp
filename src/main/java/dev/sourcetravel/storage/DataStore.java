package dev.sourcetravel.storage;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Almacenamiento SQLite. Todas las consultas se ejecutan en un único hilo dedicado:
 * la conexión nunca se usa en paralelo y el hilo principal de Minecraft no hace E/S.
 */
public final class DataStore implements AutoCloseable {

    @FunctionalInterface
    public interface SqlWork<T> {
        T run(Connection connection) throws SQLException;
    }

    private final Logger log;
    private final Connection connection;
    private final ExecutorService executor;

    public DataStore(File file, Logger log) throws SQLException {
        this.log = log;
        this.executor = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "SourceTravel-Storage");
            t.setDaemon(true);
            return t;
        });
        this.connection = DriverManager.getConnection("jdbc:sqlite:" + file.getAbsolutePath());
        try (Statement st = connection.createStatement()) {
            st.execute("PRAGMA foreign_keys = ON");
            st.execute("PRAGMA journal_mode = WAL");
        }
        migrate();
    }

    /** Ejecuta una consulta en el hilo de almacenamiento y devuelve su resultado. */
    public <T> CompletableFuture<T> query(SqlWork<T> work) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return work.run(connection);
            } catch (SQLException e) {
                throw new CompletionException(e);
            }
        }, executor);
    }

    /** Ejecuta una escritura en segundo plano. Los errores se registran en consola. */
    public void execute(String description, SqlWork<?> work) {
        CompletableFuture.runAsync(() -> {
            try {
                work.run(connection);
            } catch (SQLException e) {
                log.log(Level.SEVERE, "Error al guardar: " + description, e);
            }
        }, executor);
    }

    private void migrate() throws SQLException {
        try (Statement st = connection.createStatement()) {
            st.execute("CREATE TABLE IF NOT EXISTS schema_version (version INTEGER NOT NULL)");
            int current;
            try (ResultSet rs = st.executeQuery("SELECT COALESCE(MAX(version), 0) FROM schema_version")) {
                rs.next();
                current = rs.getInt(1);
            }
            if (current < 1) {
                st.execute("""
                        CREATE TABLE IF NOT EXISTS warps (
                            name TEXT PRIMARY KEY,
                            owner TEXT,
                            location TEXT NOT NULL,
                            is_public INTEGER NOT NULL DEFAULT 1,
                            visits INTEGER NOT NULL DEFAULT 0,
                            created_at INTEGER NOT NULL
                        )""");
                st.execute("""
                        CREATE TABLE IF NOT EXISTS homes (
                            owner TEXT NOT NULL,
                            name TEXT NOT NULL,
                            location TEXT NOT NULL,
                            created_at INTEGER NOT NULL,
                            PRIMARY KEY (owner, name)
                        )""");
                st.execute("INSERT INTO schema_version (version) VALUES (1)");
            }
        }
    }

    /** Espera a que terminen las escrituras pendientes y cierra la conexión. */
    @Override
    public void close() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(10, TimeUnit.SECONDS)) {
                log.warning("Las escrituras pendientes tardaron demasiado en completarse.");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        try {
            connection.close();
        } catch (SQLException e) {
            log.log(Level.WARNING, "Error al cerrar la base de datos", e);
        }
    }
}
