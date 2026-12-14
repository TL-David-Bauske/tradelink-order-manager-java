package com.tradelink.ordermanager;

import java.util.List;

public final class Models {
    private Models() {}

    public record Product(String sku, String name) {}
    public record Warehouse(String id, String name, int priority) {}
    public record Stock(String warehouseId, String sku, int onHand, int reserved, int available) {}
    public record OrderItem(String sku, int quantity) {}
    public record Order(String id, String status, String warehouseId, List<OrderItem> items) {}
}
