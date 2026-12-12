package com.thesis.transfer.infrastructure;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

/** Owns the single SQLite connection. All access is serialized through {@link #inTransaction}. */
public class Database implements AutoCloseable {

    @FunctionalInterface
    public interface Work<T> { T apply(Connection c) throws SQLException; }

    private final Connection connection;

    public Database(Path file) throws SQLException, IOException {
        connection = DriverManager.getConnection("jdbc:sqlite:" + file.toAbsolutePath());
        try (Statement s = connection.createStatement()) {
            s.execute("PRAGMA foreign_keys=ON");
            s.execute("PRAGMA journal_mode=WAL");
            s.execute("PRAGMA synchronous=FULL");
            s.execute("PRAGMA busy_timeout=5000");
        }
        try (InputStream in = Database.class.getResourceAsStream("/db/schema.sql");
             Statement s = connection.createStatement()) {
            if (in == null) throw new IOException("schema.sql is missing from resources");
            for (String sql : new String(in.readAllBytes(), StandardCharsets.UTF_8).split(";")) {
                if (!sql.isBlank()) s.execute(sql);
            }
        }
    }

    public synchronized <T> T inTransaction(Work<T> work) {
        try {
            connection.setAutoCommit(false);
            try {
                T result = work.apply(connection);
                connection.commit();
                return result;
            } catch (SQLException | RuntimeException e) {
                connection.rollback();
                throw e;
            } finally {
                connection.setAutoCommit(true);
            }
        } catch (SQLException e) {
            throw new MetadataException("SQLite operation failed: " + e.getMessage(), e);
        }
    }

    @Override
    public synchronized void close() throws SQLException { connection.close(); }
}
