package com.tradelink.ordermanager.http;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tradelink.ordermanager.Models.Order;
import com.tradelink.ordermanager.Models.OrderItem;
import com.tradelink.ordermanager.allocation.AllocationService;
import com.tradelink.ordermanager.repositories.CatalogRepository;
import com.tradelink.ordermanager.repositories.OrderRepository;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class ApiHandler implements HttpHandler {
    private static final int MAX_BODY_BYTES = 16 * 1024;
    private static final ObjectMapper JSON = new ObjectMapper();

    private final OrderRepository orders;
    private final CatalogRepository catalog;
    private final AllocationService allocation;

    public ApiHandler(OrderRepository orders, CatalogRepository catalog, AllocationService allocation) {
        this.orders = orders;
        this.catalog = catalog;
        this.allocation = allocation;
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        try {
            Response response = route(exchange);
            sendJson(exchange, response.statusCode(), response.body(), response.location());
        } catch (ApiError error) {
            sendJson(exchange, error.statusCode(), java.util.Map.of("error", error.getMessage()), null);
        } catch (JsonProcessingException error) {
            sendJson(exchange, 400, java.util.Map.of("error", "Invalid JSON body"), null);
        } catch (SQLException error) {
            error.printStackTrace(System.err);
            sendJson(exchange, 500, java.util.Map.of("error", "Internal server error"), null);
        } catch (Exception error) {
            error.printStackTrace(System.err);
            sendJson(exchange, 500, java.util.Map.of("error", "Internal server error"), null);
        } finally {
            exchange.close();
        }
    }

    private Response route(HttpExchange exchange) throws SQLException, IOException {
        String method = exchange.getRequestMethod();
        String path = exchange.getRequestURI().getPath();
        if (path.length() > 1 && path.endsWith("/")) path = path.substring(0, path.length() - 1);
        String[] parts = path.split("/");
        if (method.equals("GET") && path.equals("/products")) return Response.ok(catalog.products());
        if (method.equals("GET") && path.equals("/warehouses")) return Response.ok(catalog.warehouses());
        if (method.equals("GET") && parts.length == 4 && parts[1].equals("warehouses")
                && parts[3].equals("stock")) {
            if (catalog.warehouses().stream().noneMatch(row -> row.id().equals(parts[2]))) {
                throw new ApiError(404, "Warehouse not found");
            }
            return Response.ok(catalog.stock(parts[2]));
        }
        if (path.equals("/orders") && method.equals("GET")) return Response.ok(orders.list());
        if (path.equals("/orders") && method.equals("POST")) {
            List<OrderItem> items = parseItems(readJson(exchange));
            Order created = orders.create(items);
            return new Response(201, created, "/orders/" + created.id());
        }
        if (parts.length == 3 && parts[1].equals("orders") && method.equals("GET")) {
            return Response.ok(orders.find(parts[2]).orElseThrow(() -> new ApiError(404, "Order not found")));
        }
        if (parts.length == 4 && parts[1].equals("orders") && parts[3].equals("allocate")
                && method.equals("POST")) {
            if (orders.find(parts[2]).isEmpty()) throw new ApiError(404, "Order not found");
            AllocationService.AllocationResponse result = allocation.allocate(parts[2]);
            return new Response(result.statusCode(), result.body(), null);
        }
        throw new ApiError(404, "Route not found");
    }

    private static JsonNode readJson(HttpExchange exchange) throws IOException {
        String contentType = exchange.getRequestHeaders().getFirst("Content-Type");
        if (contentType == null || !contentType.toLowerCase().startsWith("application/json")) return null;
        byte[] body = exchange.getRequestBody().readNBytes(MAX_BODY_BYTES + 1);
        if (body.length > MAX_BODY_BYTES) throw new ApiError(413, "Request body too large");
        if (body.length == 0) return null;
        return JSON.readTree(body);
    }

    private List<OrderItem> parseItems(JsonNode body) throws SQLException {
        JsonNode lines = body != null && body.isObject() ? body.get("items") : null;
        if (lines == null || !lines.isArray() || lines.isEmpty() || lines.size() > 50) {
            throw new ApiError(400, "items must contain between 1 and 50 order lines");
        }

        List<OrderItem> items = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (JsonNode line : lines) {
            JsonNode skuValue = line != null && line.isObject() ? line.get("sku") : null;
            JsonNode quantityValue = line != null && line.isObject() ? line.get("quantity") : null;
            if (skuValue == null || !skuValue.isTextual()
                    || !skuValue.asText().matches("[A-Z0-9-]{1,40}")
                    || quantityValue == null || !quantityValue.isNumber()
                    || !quantityValue.canConvertToInt()
                    || quantityValue.doubleValue() != quantityValue.intValue()
                    || quantityValue.intValue() < 1 || quantityValue.intValue() > 10_000) {
                throw new ApiError(400,
                        "Each item needs a valid sku and an integer quantity between 1 and 10000");
            }
            String sku = skuValue.asText();
            if (!seen.add(sku)) throw new ApiError(400, "Duplicate product lines are not allowed");
            if (!catalog.hasProduct(sku)) throw new ApiError(400, "Unknown product: " + sku);
            items.add(new OrderItem(sku, quantityValue.intValue()));
        }
        return items;
    }

    private static void sendJson(HttpExchange exchange, int status, Object body, String location)
            throws IOException {
        byte[] bytes = JSON.writeValueAsBytes(body);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        if (location != null) exchange.getResponseHeaders().set("Location", location);
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
    }

    private record Response(int statusCode, Object body, String location) {
        static Response ok(Object body) {
            return new Response(200, body, null);
        }
    }
}
