package com.tradelink.ordermanager;

import com.tradelink.ordermanager.allocation.AllocationService;
import com.tradelink.ordermanager.http.ApiHandler;
import com.tradelink.ordermanager.repositories.CatalogRepository;
import com.tradelink.ordermanager.repositories.OrderRepository;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.sql.SQLException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class OrderManagerServer implements AutoCloseable {
    private final Database database;
    private final HttpServer server;
    private final ExecutorService executor;

    private OrderManagerServer(Database database, HttpServer server, ExecutorService executor) {
        this.database = database;
        this.server = server;
        this.executor = executor;
    }

    public static OrderManagerServer start(Database database, int port) throws IOException {
        var orders = new OrderRepository(database);
        var catalog = new CatalogRepository(database);
        var allocation = new AllocationService(database, orders, catalog);
        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
        ExecutorService executor = Executors.newFixedThreadPool(8);
        server.createContext("/", new ApiHandler(orders, catalog, allocation));
        server.setExecutor(executor);
        server.start();
        return new OrderManagerServer(database, server, executor);
    }

    public int port() {
        return server.getAddress().getPort();
    }

    @Override
    public void close() throws SQLException {
        server.stop(0);
        executor.shutdown();
        database.close();
    }
}
