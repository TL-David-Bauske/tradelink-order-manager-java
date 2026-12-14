package com.tradelink.ordermanager.repositories;

import com.tradelink.ordermanager.Database;
import com.tradelink.ordermanager.Models.Product;
import com.tradelink.ordermanager.Models.Stock;
import com.tradelink.ordermanager.Models.Warehouse;

import java.sql.SQLException;
import java.util.List;

public final class CatalogRepository {
    private final Database database;

    public CatalogRepository(Database database) {
        this.database = database;
    }

    public List<Product> products() throws SQLException {
        return database.all("SELECT sku, name FROM products ORDER BY sku",
                row -> new Product(row.getString("sku"), row.getString("name")));
    }

    public boolean hasProduct(String sku) throws SQLException {
        return database.get("SELECT 1 FROM products WHERE sku = ?", row -> row.getInt(1), sku).isPresent();
    }

    public List<Warehouse> warehouses() throws SQLException {
        return database.all("SELECT id, name, priority FROM warehouses ORDER BY priority, id",
                row -> new Warehouse(row.getString("id"), row.getString("name"), row.getInt("priority")));
    }

    public List<Stock> stock(String warehouseId) throws SQLException {
        return database.all("""
                SELECT warehouse_id, sku, on_hand, reserved, on_hand - reserved AS available
                FROM stock WHERE warehouse_id = ? ORDER BY sku
                """, row -> new Stock(row.getString("warehouse_id"), row.getString("sku"),
                row.getInt("on_hand"), row.getInt("reserved"), row.getInt("available")), warehouseId);
    }
}
