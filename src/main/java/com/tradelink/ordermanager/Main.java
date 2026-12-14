package com.tradelink.ordermanager;

import java.sql.SQLException;

public final class Main {
    private Main() {}

    public static void main(String[] args) throws Exception {
        if (args.length > 0 && args[0].equals("seed")) {
            try (Database database = Database.open(null)) {
                Seed.seed(database);
            }
            System.out.println("Seeded three products and three warehouses.");
            return;
        }

        Database database = Database.open(null);
        int port = Integer.parseInt(System.getenv().getOrDefault("PORT", "3000"));
        OrderManagerServer server = OrderManagerServer.start(database, port);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try {
                server.close();
            } catch (SQLException error) {
                error.printStackTrace(System.err);
            }
        }));
        System.out.println("Order manager listening on http://localhost:" + server.port());
    }
}
