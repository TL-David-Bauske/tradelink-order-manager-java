package com.tradelink.ordermanager;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class AllocationTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private Database database;
    private OrderManagerServer server;
    private HttpClient client;
    private String baseUrl;

    @BeforeEach
    void setUp() throws Exception {
        database = Database.open(":memory:");
        Seed.seed(database);
        server = OrderManagerServer.start(database, 0);
        client = HttpClient.newHttpClient();
        baseUrl = "http://127.0.0.1:" + server.port();
    }

    @AfterEach
    void tearDown() throws Exception {
        server.close();
    }

    @Test
    void assignsHighestPriorityWarehouseAndReservesEveryLine() throws Exception {
        JsonNode order = createOrder(defaultItems());
        HttpResponse<String> response = post("/orders/" + order.get("id").asText() + "/allocate", "");
        assertEquals(200, response.statusCode());
        JsonNode assigned = JSON.readTree(response.body());
        assertEquals("assigned", assigned.get("status").asText());
        assertEquals("berlin", assigned.get("warehouseId").asText());
        assertEquals(assigned, JSON.readTree(get("/orders/" + order.get("id").asText()).body()));

        JsonNode stock = JSON.readTree(get("/warehouses/berlin/stock").body());
        assertEquals("BOLT-M8", stock.get(0).get("sku").asText());
        assertEquals(4, stock.get(0).get("reserved").asInt());
        assertEquals(6, stock.get(0).get("available").asInt());
        assertEquals("WASHER-M8", stock.get(1).get("sku").asText());
        assertEquals(3, stock.get(1).get("reserved").asInt());
        assertEquals(7, stock.get(1).get("available").asInt());
    }

    @Test
    void skipsHigherPriorityWarehouseMissingAProduct() throws Exception {
        JsonNode order = createOrder(java.util.List.of(
                new Models.OrderItem("BOLT-M8", 2), new Models.OrderItem("PACKING-TAPE", 1)));
        JsonNode assigned = JSON.readTree(post(
                "/orders/" + order.get("id").asText() + "/allocate", "").body());
        assertEquals("hamburg", assigned.get("warehouseId").asText());
    }

    @Test
    void unfulfillableOrderStaysPendingAndDoesNotSplitAcrossWarehouses() throws Exception {
        database.run("DELETE FROM stock WHERE sku = 'WASHER-M8' AND warehouse_id != 'berlin'");
        JsonNode order = createOrder(java.util.List.of(
                new Models.OrderItem("BOLT-M8", 15), new Models.OrderItem("WASHER-M8", 3)));
        String path = "/orders/" + order.get("id").asText();
        assertEquals(409, post(path + "/allocate", "").statusCode());
        assertEquals(order, JSON.readTree(get(path).body()));
        assertEquals(0, database.get("SELECT sum(reserved) FROM stock",
                row -> row.getInt(1)).orElseThrow());
    }

    @Test
    void unknownOrderReturnsNotFound() throws Exception {
        HttpResponse<String> response = post("/orders/missing/allocate", "");
        assertEquals(404, response.statusCode());
        assertEquals("Order not found", JSON.readTree(response.body()).get("error").asText());
    }

    private JsonNode createOrder(java.util.List<Models.OrderItem> items) throws Exception {
        HttpResponse<String> response = post("/orders",
                JSON.writeValueAsString(Map.of("items", items)));
        assertEquals(201, response.statusCode());
        return JSON.readTree(response.body());
    }

    private HttpResponse<String> get(String path) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(baseUrl + path)).GET().build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(String path, String body) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(baseUrl + path))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(body)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private static java.util.List<Models.OrderItem> defaultItems() {
        return java.util.List.of(new Models.OrderItem("BOLT-M8", 4), new Models.OrderItem("WASHER-M8", 3));
    }
}
