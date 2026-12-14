package com.tradelink.ordermanager;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tradelink.ordermanager.repositories.OrderRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.*;

class ApiTest {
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
    void createsPendingOrderAndReadsItBackThroughApi() throws Exception {
        HttpResponse<String> response = postOrder(defaultItems());
        assertEquals(201, response.statusCode());
        JsonNode order = JSON.readTree(response.body());
        String path = "/orders/" + order.get("id").asText();
        assertEquals(path, response.headers().firstValue("Location").orElseThrow());
        assertEquals("pending", order.get("status").asText());
        assertTrue(order.get("warehouseId").isNull());
        assertEquals(JSON.valueToTree(defaultItems()), order.get("items"));
        assertEquals(order, JSON.readTree(get(path).body()));
    }

    @Test
    void rejectsInvalidOrderBodies() throws Exception {
        List<String> bodies = List.of(
                "{\"items\":[]}",
                "{\"items\":[{\"sku\":\"BOLT-M8\",\"quantity\":0}]}",
                "{\"items\":[{\"sku\":\"BOLT-M8\",\"quantity\":1.5}]}",
                "{\"items\":[{\"sku\":\"UNKNOWN\",\"quantity\":1}]}",
                "{\"items\":[{\"sku\":\"BOLT-M8\",\"quantity\":1},{\"sku\":\"BOLT-M8\",\"quantity\":2}]}"
        );
        for (String body : bodies) assertEquals(400, post("/orders", body).statusCode());
        assertEquals(0, JSON.readTree(get("/orders").body()).size());
    }

    @Test
    void exposesCatalogAndStockAndReturnsJsonErrors() throws Exception {
        assertEquals(3, JSON.readTree(get("/products").body()).size());
        assertEquals(3, JSON.readTree(get("/warehouses").body()).size());
        assertEquals(10, JSON.readTree(get("/warehouses/berlin/stock").body()).get(0).get("available").asInt());
        for (String path : List.of("/orders/missing", "/warehouses/missing/stock", "/missing")) {
            HttpResponse<String> response = get(path);
            assertEquals(404, response.statusCode());
            assertTrue(JSON.readTree(response.body()).has("error"));
        }
        assertEquals(400, post("/orders", "{").statusCode());
        assertEquals(413, post("/orders", " ".repeat(16 * 1024 + 1)).statusCode());
    }

    @Test
    void orderCreationRollsBackIfALineCannotBeStored() throws Exception {
        OrderRepository orders = new OrderRepository(database);
        assertThrows(SQLException.class, () -> orders.create(List.of(
                new Models.OrderItem("BOLT-M8", 1), new Models.OrderItem("UNKNOWN", 1))));
        assertTrue(orders.list().isEmpty());
        assertEquals(0, database.get("SELECT count(*) FROM order_items", row -> row.getInt(1)).orElseThrow());
    }

    @Test
    void databaseRejectsInvalidStockAndAssignmentStates() {
        assertThrows(SQLException.class, () -> database.run(
                "UPDATE stock SET reserved = 11 WHERE warehouse_id = ? AND sku = ?", "berlin", "BOLT-M8"));
        assertThrows(SQLException.class,
                () -> database.run("INSERT INTO orders (id, status) VALUES (?, ?)", "bad", "assigned"));
    }

    @Test
    void concurrentRequestsPersistIndependentCompleteOrders() throws Exception {
        List<CompletableFuture<HttpResponse<String>>> requests = new ArrayList<>();
        for (int i = 0; i < 8; i++) requests.add(postOrderAsync(defaultItems()));
        List<JsonNode> created = new ArrayList<>();
        for (var future : requests) {
            HttpResponse<String> response = future.join();
            assertEquals(201, response.statusCode());
            created.add(JSON.readTree(response.body()));
        }
        assertEquals(8, created.stream().map(order -> order.get("id").asText()).distinct().count());
        assertEquals(8, JSON.readTree(get("/orders").body()).size());
    }

    @Test
    void failedConcurrentTransactionDoesNotRollbackAnotherOrder() throws Exception {
        OrderRepository orders = new OrderRepository(database);
        CompletableFuture<Void> failed = CompletableFuture.runAsync(() -> {
            assertThrows(SQLException.class, () -> orders.create(List.of(
                    new Models.OrderItem("BOLT-M8", 1), new Models.OrderItem("UNKNOWN", 1))));
        });
        CompletableFuture<Models.Order> successful = CompletableFuture.supplyAsync(() -> {
            try {
                return orders.create(List.of(new Models.OrderItem("BOLT-M8", 2)));
            } catch (SQLException error) {
                throw new RuntimeException(error);
            }
        });
        CompletableFuture.allOf(failed, successful).join();
        assertEquals(1, orders.list().size());
        assertEquals(2, orders.list().getFirst().items().getFirst().quantity());
    }

    private HttpResponse<String> get(String path) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(baseUrl + path)).GET().build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> postOrder(List<Models.OrderItem> items) throws Exception {
        return post("/orders", JSON.writeValueAsString(java.util.Map.of("items", items)));
    }

    private CompletableFuture<HttpResponse<String>> postOrderAsync(List<Models.OrderItem> items) throws Exception {
        return postAsync("/orders", JSON.writeValueAsString(java.util.Map.of("items", items)));
    }

    private HttpResponse<String> post(String path, String body) throws Exception {
        return client.send(request(path, body).build(), HttpResponse.BodyHandlers.ofString());
    }

    private CompletableFuture<HttpResponse<String>> postAsync(String path, String body) {
        return client.sendAsync(request(path, body).build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpRequest.Builder request(String path, String body) {
        return HttpRequest.newBuilder(URI.create(baseUrl + path))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body));
    }

    private static List<Models.OrderItem> defaultItems() {
        return List.of(new Models.OrderItem("BOLT-M8", 4), new Models.OrderItem("WASHER-M8", 3));
    }
}
