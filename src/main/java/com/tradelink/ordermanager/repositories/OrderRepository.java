package com.tradelink.ordermanager.repositories;

import com.tradelink.ordermanager.Database;
import com.tradelink.ordermanager.Models.Order;
import com.tradelink.ordermanager.Models.OrderItem;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public final class OrderRepository {
    private final Database database;

    public OrderRepository(Database database) {
        this.database = database;
    }

    public Optional<Order> find(String id) throws SQLException {
        Optional<OrderRow> row = database.get(
                "SELECT id, status, warehouse_id FROM orders WHERE id = ?",
                result -> new OrderRow(result.getString("id"), result.getString("status"),
                        result.getString("warehouse_id")), id);
        if (row.isEmpty()) return Optional.empty();

        List<OrderItem> items = database.all(
                "SELECT sku, quantity FROM order_items WHERE order_id = ? ORDER BY sku",
                result -> new OrderItem(result.getString("sku"), result.getInt("quantity")), id);
        OrderRow order = row.get();
        return Optional.of(new Order(order.id(), order.status(), order.warehouseId(), items));
    }

    public List<Order> list() throws SQLException {
        List<String> ids = database.all("SELECT id FROM orders ORDER BY id", row -> row.getString("id"));
        List<Order> orders = new ArrayList<>();
        for (String id : ids) find(id).ifPresent(orders::add);
        return orders;
    }

    public Order create(List<OrderItem> items) throws SQLException {
        String id = UUID.randomUUID().toString();
        database.transaction(connection -> {
            insertOrder(connection, id);
            insertItems(connection, id, items);
            return null;
        });
        return find(id).orElseThrow();
    }

    private static void insertOrder(Connection connection, String id) throws SQLException {
        try (var statement = connection.prepareStatement("INSERT INTO orders (id) VALUES (?)")) {
            statement.setString(1, id);
            statement.executeUpdate();
        }
    }

    private static void insertItems(Connection connection, String id, List<OrderItem> items) throws SQLException {
        try (var statement = connection.prepareStatement(
                "INSERT INTO order_items (order_id, sku, quantity) VALUES (?, ?, ?)")) {
            for (OrderItem item : items) {
                statement.setString(1, id);
                statement.setString(2, item.sku());
                statement.setInt(3, item.quantity());
                statement.executeUpdate();
            }
        }
    }

    private record OrderRow(String id, String status, String warehouseId) {}
}
