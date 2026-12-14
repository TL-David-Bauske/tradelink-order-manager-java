package com.tradelink.ordermanager.allocation;

import com.tradelink.ordermanager.Database;
import com.tradelink.ordermanager.Models.Order;
import com.tradelink.ordermanager.Models.Warehouse;
import com.tradelink.ordermanager.repositories.CatalogRepository;
import com.tradelink.ordermanager.repositories.OrderRepository;

import java.sql.SQLException;
import java.util.Optional;

public final class AllocationService {
    public record AllocationResponse(int statusCode, Object body) {}

    private final Database database;
    private final OrderRepository orders;
    private final CatalogRepository catalog;

    public AllocationService(Database database, OrderRepository orders, CatalogRepository catalog) {
        this.database = database;
        this.orders = orders;
        this.catalog = catalog;
    }

    public AllocationResponse allocate(String orderId) throws SQLException {
        Optional<Order> maybeOrder = orders.find(orderId);
        if (maybeOrder.isEmpty()) return new AllocationResponse(404, java.util.Map.of("error", "Order not found"));
        Order order = maybeOrder.get();

        RankedSelector<Warehouse> selector = new RankedSelector<>(
                java.util.Comparator.comparingInt(Warehouse::priority).thenComparing(Warehouse::id),
                warehouse -> {
                    var stock = catalog.stock(warehouse.id());
                    return order.items().stream().allMatch(item -> stock.stream()
                            .anyMatch(row -> row.sku().equals(item.sku()) && row.onHand() >= item.quantity()));
                });
        Optional<Warehouse> selected = selector.select(catalog.warehouses());
        if (selected.isEmpty()) {
            return new AllocationResponse(409, java.util.Map.of(
                    "error", "No warehouse can fulfill this order"));
        }

        Warehouse warehouse = selected.get();
        for (var item : order.items()) {
            database.run("""
                    UPDATE stock SET reserved = reserved + ? WHERE warehouse_id = ? AND sku = ?
                    """, item.quantity(), warehouse.id(), item.sku());
        }
        database.run("UPDATE orders SET status = 'assigned', warehouse_id = ? WHERE id = ?",
                warehouse.id(), order.id());
        return new AllocationResponse(200, orders.find(order.id()).orElseThrow());
    }
}
