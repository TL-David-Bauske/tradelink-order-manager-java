# Order manager

A small internal logistics API built with Java 21, the JDK HTTP server and SQLite.
It models products, warehouse stock and customer orders. There is no frontend.

## Run locally

Requirements: JDK 21, Maven 3.9 or newer. SQLite is embedded through the
SQLite JDBC driver. No database server is required.

```sh
mvn test
mvn exec:java -Dexec.args=seed
mvn exec:java
```

The API listens on port 3000. Override `PORT` or `DATABASE_PATH` with
environment variables. The default database is `data/orders.sqlite`. Seeding
is explicit and only works on an empty catalog. It never overwrites existing
data. To start fresh, stop the server, remove `data/orders.sqlite`, then seed
again.

```sh
mvn package
```

Tests use isolated, seeded in-memory databases and an HTTP server on a random
local port. They do not modify the development database. Database calls are
synchronous and use one shared SQLite connection. Each complete transaction
holds the connection until commit or rollback.

## Data model

- A product is identified by its SKU.
- A warehouse has a numeric priority used to order the warehouse listing.
- Stock tracks physical units (`onHand`) and units held for orders (`reserved`).
  Available stock is `onHand - reserved`; missing stock rows mean zero stock.
- An order has one or more unique product lines with positive integer quantities.
  It starts `pending`, with no warehouse. Creating an order does not reserve stock.

This is a trusted internal API. Authentication, tenancy, pagination and
deployment infrastructure are outside the exercise.

## Endpoints

| Method | Path | Behavior |
| --- | --- | --- |
| GET | `/products` | List product SKUs and names |
| GET | `/warehouses` | List warehouses in priority order |
| GET | `/warehouses/:id/stock` | List stock, including reserved and available quantities |
| POST | `/orders` | Create an order, return 201 with a Location header |
| GET | `/orders` | List orders |
| GET | `/orders/:id` | Read an order |
| POST | `/orders/:id/allocate` | Assign an order to one warehouse and reserve its stock |

```sh
curl -i http://localhost:3000/orders \
  -H 'Content-Type: application/json' \
  -d '{"items":[{"sku":"BOLT-M8","quantity":4},{"sku":"WASHER-M8","quantity":3}]}'
```

Responses use camelCase JSON. Errors have the shape `{ "error": "message" }`.
Invalid order input returns 400; missing resources return 404. Order bodies have
1–50 lines, quantities between 1 and 10,000 and a maximum body size of 16 KB.

Seed data contains Berlin (priority 10), Hamburg (20) and Munich (30).
Berlin holds bolts and washers; Hamburg and Munich also hold packing tape.
