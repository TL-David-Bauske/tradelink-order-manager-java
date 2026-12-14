package com.tradelink.ordermanager;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class Database implements AutoCloseable {
    @FunctionalInterface
    public interface RowMapper<T> {
        T map(ResultSet row) throws SQLException;
    }

    @FunctionalInterface
    public interface SqlWork<T> {
        T run(Connection connection) throws SQLException;
    }

    private final Connection connection;

    private Database(Connection connection) {
        this.connection = connection;
    }

    public static Database open(String requestedPath) throws SQLException, IOException {
        String path = requestedPath;
        if (path == null || path.isBlank()) path = System.getenv().getOrDefault("DATABASE_PATH", "data/orders.sqlite");
        if (!path.equals(":memory:")) {
            Path databasePath = Path.of(path);
            Path parent = databasePath.toAbsolutePath().getParent();
            if (parent != null) Files.createDirectories(parent);
        }

        Connection connection = DriverManager.getConnection("jdbc:sqlite:" + path);
        Database database = new Database(connection);
        try {
            database.execute("PRAGMA foreign_keys = ON");
            database.execute("PRAGMA busy_timeout = 5000");
            database.execute("""
                CREATE TABLE IF NOT EXISTS products (
                  sku TEXT PRIMARY KEY, name TEXT NOT NULL
                ) STRICT
                """);
            database.execute("""
                CREATE TABLE IF NOT EXISTS warehouses (
                  id TEXT PRIMARY KEY, name TEXT NOT NULL,
                  priority INTEGER NOT NULL CHECK (priority >= 0)
                ) STRICT
                """);
            database.execute("""
                CREATE TABLE IF NOT EXISTS stock (
                  warehouse_id TEXT NOT NULL REFERENCES warehouses(id),
                  sku TEXT NOT NULL REFERENCES products(sku),
                  on_hand INTEGER NOT NULL CHECK (on_hand >= 0),
                  reserved INTEGER NOT NULL DEFAULT 0 CHECK (reserved >= 0 AND reserved <= on_hand),
                  PRIMARY KEY (warehouse_id, sku)
                ) STRICT
                """);
            database.execute("""
                CREATE TABLE IF NOT EXISTS orders (
                  id TEXT PRIMARY KEY,
                  status TEXT NOT NULL DEFAULT 'pending' CHECK (status IN ('pending', 'assigned')),
                  warehouse_id TEXT REFERENCES warehouses(id),
                  CHECK ((status = 'pending' AND warehouse_id IS NULL)
                    OR (status = 'assigned' AND warehouse_id IS NOT NULL))
                ) STRICT
                """);
            database.execute("""
                CREATE TABLE IF NOT EXISTS order_items (
                  order_id TEXT NOT NULL REFERENCES orders(id),
                  sku TEXT NOT NULL REFERENCES products(sku),
                  quantity INTEGER NOT NULL CHECK (quantity > 0),
                  PRIMARY KEY (order_id, sku)
                ) STRICT
                """);
            return database;
        } catch (SQLException | RuntimeException error) {
            database.close();
            throw error;
        }
    }

    public synchronized void execute(String sql) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    public synchronized <T> List<T> all(String sql, RowMapper<T> mapper, Object... parameters)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, parameters);
            try (ResultSet rows = statement.executeQuery()) {
                List<T> result = new ArrayList<>();
                while (rows.next()) result.add(mapper.map(rows));
                return result;
            }
        }
    }

    public synchronized <T> Optional<T> get(String sql, RowMapper<T> mapper, Object... parameters)
            throws SQLException {
        List<T> result = all(sql, mapper, parameters);
        return result.stream().findFirst();
    }

    public synchronized int run(String sql, Object... parameters) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, parameters);
            return statement.executeUpdate();
        }
    }

    public synchronized <T> T transaction(SqlWork<T> work) throws SQLException {
        connection.setAutoCommit(false);
        try {
            T result = work.run(connection);
            connection.commit();
            return result;
        } catch (SQLException | RuntimeException error) {
            connection.rollback();
            throw error;
        } finally {
            connection.setAutoCommit(true);
        }
    }

    private static void bind(PreparedStatement statement, Object[] parameters) throws SQLException {
        for (int index = 0; index < parameters.length; index++) {
            statement.setObject(index + 1, parameters[index]);
        }
    }

    @Override
    public synchronized void close() throws SQLException {
        connection.close();
    }
}
