package com.tradelink.ordermanager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.List;

public final class Seed {
    private Seed() {}

    public static void seed(Database database) throws SQLException {
        database.transaction(connection -> {
            insertProducts(connection);
            insertWarehouses(connection);
            insertStock(connection);
            return null;
        });
    }

    private static void insertProducts(Connection connection) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO products (sku, name) VALUES (?, ?)")) {
            String[][] rows = {
                    {"BOLT-M8", "M8 bolt"},
                    {"WASHER-M8", "M8 washer"},
                    {"PACKING-TAPE", "Packing tape"}
            };
            for (String[] row : rows) {
                statement.setString(1, row[0]);
                statement.setString(2, row[1]);
                statement.executeUpdate();
            }
        }
    }

    private static void insertWarehouses(Connection connection) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO warehouses (id, name, priority) VALUES (?, ?, ?)")) {
            Object[][] rows = {
                    {"berlin", "Berlin", 10}, {"hamburg", "Hamburg", 20}, {"munich", "Munich", 30}
            };
            for (Object[] row : rows) {
                statement.setObject(1, row[0]);
                statement.setObject(2, row[1]);
                statement.setObject(3, row[2]);
                statement.executeUpdate();
            }
        }
    }

    private static void insertStock(Connection connection) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO stock (warehouse_id, sku, on_hand, reserved) VALUES (?, ?, ?, 0)")) {
            Object[][] rows = {
                    {"berlin", "BOLT-M8", 10}, {"berlin", "WASHER-M8", 10},
                    {"hamburg", "BOLT-M8", 20}, {"hamburg", "WASHER-M8", 20},
                    {"hamburg", "PACKING-TAPE", 5},
                    {"munich", "BOLT-M8", 50}, {"munich", "WASHER-M8", 50},
                    {"munich", "PACKING-TAPE", 10}
            };
            for (Object[] row : rows) {
                statement.setObject(1, row[0]);
                statement.setObject(2, row[1]);
                statement.setObject(3, row[2]);
                statement.executeUpdate();
            }
        }
    }
}
