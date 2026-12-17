# Duck Store

[![CI](https://github.com/gouranshul/duck-store/actions/workflows/ci.yml/badge.svg)](https://github.com/gouranshul/duck-store/actions/workflows/ci.yml)

A warehouse for rubber ducks and an order-pricing API, built for the Digital Harbor coding exercise (v2).

- **Backend:** Java 21, Spring Boot 4.1, PostgreSQL 16 (`backend/`)
- **Frontend:** React 19, TypeScript, Vite, TanStack Query, React Hook Form + Zod (`frontend/`): the warehouse UI. The store module is API only, as the brief asks.

The design decisions behind every ambiguity in the brief are in [`docs/adr/`](docs/adr), one short record each.

---

## Prerequisites

Only Docker is needed to run the app. Everything else is needed only for the task in its row.

| To… | You need |
|---|---|
| Get the code | Git |
| **Run the app** (recommended) | **Docker** with Compose v2: Docker Desktop on Windows or macOS, Docker Engine on Linux. Docker Desktop must be running. |
| Run without Docker | JDK 21, Maven 3.9+, PostgreSQL 16, Node 22 with npm 10 |
| Backend tests (`mvn verify`) | JDK 21, Maven 3.9+, Docker running (end-to-end tests start PostgreSQL with Testcontainers) |
| Frontend tests | Node 22 with npm 10; for browser tests, Chromium via `npx playwright install chromium` |
| Randomised API test | Python 3.10+ (standard library only) |
| Quote collection | Postman, or Newman via `npx newman` |
| Load test (optional) | k6 |

Ports **3000** (UI), **8080** (API) and **5432** (PostgreSQL) must be free. To use other ports, copy `.env.example` to `.env` and change `UI_PORT`, `APP_PORT` or `DB_PORT`.

---

## Run it

```bash
git clone <repository-url> duck-store
cd duck-store
docker compose up --build
```

This starts PostgreSQL, the backend and the UI. Open **http://localhost:3000** for the warehouse; the API is on **http://localhost:8080** (and also under `/api` on port 3000). The warehouse starts with 20 demo ducks. Red Large and Yellow Small each have two lots at different prices, so the cheapest-lot-first quote can be tried straight away.

- Empty warehouse instead: `SPRING_PROFILES_ACTIVE= docker compose up --build`
- Stop: `docker compose down` · stop and delete the data: `docker compose down -v`
- Health: http://localhost:8080/actuator/health/readiness

Run without Docker (JDK 21, Maven, and a PostgreSQL 16 database you have created):

```bash
cd backend
DB_URL=jdbc:postgresql://localhost:5432/duckstore DB_USER=duckstore DB_PASSWORD=duckstore mvn spring-boot:run
```

On Windows PowerShell, set the variables first: `$env:DB_URL="jdbc:postgresql://localhost:5432/duckstore"; $env:DB_USER="duckstore"; $env:DB_PASSWORD="duckstore"; mvn spring-boot:run`.

Flyway creates the schema on start-up. Then the UI in development mode (Node 22):

```bash
cd frontend
npm ci
npm run dev        # http://localhost:3000, proxies /api to http://localhost:8080
```

## Test it

GitHub Actions runs every suite below on each push and pull request (`.github/workflows/ci.yml`). It runs the backend unit and end-to-end tests, the frontend type check, unit tests and build, and then the full Docker Compose stack with the Postman collection, Playwright and the randomised API test.

You need **JDK 21, Maven 3.9 and Docker running**.

```bash
cd backend
mvn test     # unit, invariant and architecture tests: no Docker needed
mvn verify   # all tests, including end-to-end tests that start the app against PostgreSQL in Docker
```

To run the end-to-end tests against an existing PostgreSQL instead of Docker, set `DUCKSTORE_IT_DB_URL` (and `DUCKSTORE_IT_DB_USER`, `DUCKSTORE_IT_DB_PASSWORD`) to an empty database you can write to.

| Suite | What it proves |
|---|---|
| `PricingEngineTest` | Five golden quotes to the cent; every line of the first one; rounding; thresholds at 100/101 and 1000/1001; every package, destination and shipping rule |
| `PricingInvariantsTest` | On 5,000 random orders each: total = sum of lines rounded once; at most 4 decimals in any line; rule order never changes the total; every percentage uses the base cost; thresholds are exact |
| `PackagingTest` | The full matrix: 5 sizes x 3 shipping modes = 15 cases |
| `CheapestFirstAllocationTest` | Cheapest lot first across lots, ties, empty lots, no stock, insufficient stock |
| `CountryCodeTest`, `PricingPropertiesTest` | Country parsing; a bad pricing configuration stops start-up |
| `ArchitectureTest` | Domain code imports no framework; Store reads the Warehouse only through its port; controllers never touch the database |
| `WarehouseIT` (end-to-end) | Create/merge, 30+ invalid inputs, Idempotency-Key (replay, reuse, 20 concurrent retries), **50 concurrent adds end as one row with the exact sum**, concurrent edits (exactly one wins), ETag/If-Match, read-only fields, duplicate lot, logical delete, listing, paging, 404/405/413/415 |
| `StoreIT` (end-to-end) | Golden quotes over HTTP, breakdown lines, exact amounts, cheapest-first lots, deleted/empty lots ignored, no stock, insufficient stock, quotes never change stock, input validation |

Frontend (Node 22):

```bash
cd frontend
npm ci
npm test                          # unit and component tests: no backend needed
npx playwright install chromium   # once
npm run test:e2e                  # browser tests against the running stack (docker compose up first)
```

| Suite | What it proves |
|---|---|
| `WarehousePage.test.tsx` | Listing with the brief's columns, quantity sort, paging, empty and error states; adding (create and merge), every client validation message, server field errors under the right input, a **double click sends one Idempotency-Key**, a retry after a network failure **reuses the key**, a new key per opening; editing with locked color and size, If-Match, **reload prompt after someone else's change**, duplicate price, duck deleted elsewhere; delete with confirmation, cancel, already deleted, server error |
| `duckSchema.test.ts`, `client.test.ts` | Form limits matching the backend; Problem Details, non-JSON errors and network failures in the API client; money formatting; UUIDs on non-secure origins |
| `e2e/warehouse.spec.ts` (Playwright, real browser, real backend and database) | Create then merge, double click adds once, edit survives a reload, stale edit asks to reload then saves, duplicate price refused, delete only after confirmation, sort both ways, invalid input never sent |

Component tests run against an in-memory fake of the API (MSW) that follows the backend's rules; the browser tests use the real thing.

### Randomised testing (against the running stack)

```bash
python3 load-test/api_fuzz.py --ops 4000 --seed 3            # API: random valid, invalid, retried, stale and concurrent requests
cd frontend && RANDOM_SEED=7 RANDOM_STEPS=100 npm run test:e2e -- random-session   # UI: a random 100-step session in Chrome
```

- **`api_fuzz.py`** keeps its own model of what the warehouse must contain and an independently written price calculator. Every response is checked against both: merges, versions, ETags, idempotent replays, reused keys, stale edits, duplicate lots, overflow, listing order and paging, and every quote's lines and total to the cent. It also checks that every error is Problem Details with a `code` and `traceId` and leaks nothing internal, and runs concurrent rounds (40 threads adding to the same lots, 25 requests with one key, 20 edits with one ETag). Python standard library only.
- **`random-session.spec.ts`** clicks through random adds, merges, double clicks, edits, edits under a concurrent change, deletes (confirmed and cancelled), invalid input, sorting and paging. After every step the table must equal what the API returns, and the browser must not log any unexpected error.
- A failure prints the seed and the exact request or step, so it can be replayed.

Load test (optional): [`load-test/k6-ducks.js`](load-test/k6-ducks.js) runs concurrent adds and quotes, then checks the merge rule held.

---

## API

All bodies are JSON. Errors are [Problem Details](#errors).

| Method | Path | Success | Errors |
|---|---|---|---|
| `GET` | `/api/v1/ducks?sort=quantity,desc&page=0&size=20` | 200 page of active ducks | 400 `INVALID_PARAMETER` |
| `GET` | `/api/v1/ducks/{id}` | 200 duck + `ETag` | 404 `DUCK_NOT_FOUND` |
| `POST` | `/api/v1/ducks` + header `Idempotency-Key: <uuid>` | 201 created (+ `Location`) · 200 merged | 400 · 422 `QUANTITY_LIMIT` · 422 `IDEMPOTENCY_KEY_REUSED` |
| `PUT` | `/api/v1/ducks/{id}` + header `If-Match: "<version>"` | 200 updated + new `ETag` | 400 · 404 · 409 `DUPLICATE_LOT` · 412 `STALE_VERSION` · 428 `PRECONDITION_REQUIRED` |
| `DELETE` | `/api/v1/ducks/{id}` | 204 (again: 204) | 404 never existed |
| `POST` | `/api/v1/store/quotes` | 200 quote | 400 · 404 `NO_STOCK` / `DUCK_NOT_FOUND` · 409 `INSUFFICIENT_STOCK` |

### Warehouse

Add ducks (every add needs a new UUID as its `Idempotency-Key`):

```bash
curl -i -X POST http://localhost:8080/api/v1/ducks \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: $(uuidgen)" \
  -d '{"color":"Red","size":"Large","unitPrice":10.00,"quantity":100}'
```

On Windows PowerShell use `-H "Idempotency-Key: $([guid]::NewGuid())"`.

```json
{"id":2,"color":"Red","size":"Large","unitPrice":10.00,"quantity":100,"version":0,"merged":false}
```

`unitPrice` is the price of **one** duck in USD. Adding the same color, size and unit price again merges into the existing duck (`200`, `"merged": true`). Retrying with the same `Idempotency-Key` returns the first response (header `Idempotent-Replayed: true`) and adds nothing.

Edit price and quantity (color and size are read-only). Send the ETag you got from `GET`:

```bash
curl -i -X PUT http://localhost:8080/api/v1/ducks/2 \
  -H "Content-Type: application/json" -H 'If-Match: "0"' \
  -d '{"unitPrice":12.50,"quantity":80}'
```

Delete (logical: the row stays with `deleted = true` and never appears again):

```bash
curl -i -X DELETE http://localhost:8080/api/v1/ducks/2
```

### Store: quote an order

A ready Postman collection with 19 requests and built-in tests is in [`postman/duck-store-quotes.postman_collection.json`](postman/duck-store-quotes.postman_collection.json). Import it, then run it with the Collection Runner against a fresh demo database. From the command line: `npx newman run postman/duck-store-quotes.postman_collection.json`.

The order carries no price; the price comes from the warehouse.

```bash
curl -s -X POST http://localhost:8080/api/v1/store/quotes \
  -H "Content-Type: application/json" \
  -d '{"color":"Red","size":"Large","quantity":150,"country":"IN","shippingMode":"Air"}'
```

```json
{
  "request": {"color":"Red","size":"Large","quantity":150,"country":"IN","shippingMode":"Air"},
  "packageType": "Wood",
  "protections": ["Polystyrene balls"],
  "currency": "USD",
  "pricingPolicyVersion": "2026-12-v1",
  "lots": [{"duckId":7,"quantity":150,"unitPrice":10.00}],
  "baseCost": 1500.00,
  "breakdown": [
    {"rule":"BASE_COST","description":"150 x 10.00","amount":1500.00,"runningTotal":1500.00},
    {"rule":"VOLUME_DISCOUNT","description":"20% discount: more than 100 units","basis":1500.00,"rate":-0.20,"amount":-300.00,"runningTotal":1200.00},
    {"rule":"PACKAGE_WOOD","description":"+5% wood package","basis":1500.00,"rate":0.05,"amount":75.00,"runningTotal":1275.00},
    {"rule":"DESTINATION_IN","description":"+19% destination IN","basis":1500.00,"rate":0.19,"amount":285.00,"runningTotal":1560.00},
    {"rule":"SHIPPING_AIR","description":"Air shipping: 30.00 x 150 units","amount":4500.00,"runningTotal":6060.00}
  ],
  "total": 6060.00
}
```

---

## Pricing and packaging logic

### Packaging

| Size | Package |
|---|---|
| XLarge, Large | Wood |
| Medium | Cardboard |
| Small, XSmall | Plastic |

| Shipping mode | Wood or cardboard | Plastic |
|---|---|---|
| Air | Polystyrene balls | Bubble-wrap bags |
| Land | Polystyrene balls | Polystyrene balls |
| Sea | Moisture-absorbing beads + bubble-wrap bags | Moisture-absorbing beads + bubble-wrap bags |

### Formula

Every percentage is taken from the **base cost**, never from a running total ([ADR 3](docs/adr/0003-pricing-fixed-base.md)).

```
baseCost    = sum of (lot quantity x lot unit price)
adjustments = sum of (rate x baseCost)   for each rule below that applies
shipping    = flat charge by mode; no percentage applies to it
total       = round(baseCost + adjustments + shipping, 2 decimals, HALF_UP)   -- the only rounding
```

| Rule | Condition | Rate on base cost |
|---|---|---|
| Volume discount | quantity > 100 | -20% |
| Wood package | Large or XLarge | +5% |
| Plastic package | Small or XSmall | +10% |
| Cardboard package | Medium | -1% |
| Destination USA (`US`) | | +18% |
| Destination Bolivia (`BO`) | | +13% |
| Destination India (`IN`) | | +19% |
| Any other destination | | +15% |

| Shipping mode | Charge |
|---|---|
| Sea | 400.00 per order |
| Land | 10.00 x quantity |
| Air | 30.00 x quantity; above 1000 units the whole air charge is reduced by 15% (itemised as `AIR_BULK_REDUCTION`) |

Destination rates are configuration (`duckstore.pricing` in `application.yml`) and are validated at start-up.

### Worked examples (the golden tests)

| Order | Base | Volume | Package | Country | Shipping | Total |
|---|---|---|---|---|---|---|
| 150 Large @ 10.00, Air, India | 1,500.00 | -300.00 | +75.00 | +285.00 | +4,500.00 | **6,060.00** |
| 1,200 Small @ 5.00, Air, USA | 6,000.00 | -1,200.00 | +600.00 | +1,080.00 | +30,600.00 | **37,080.00** |
| 50 Medium @ 20.00, Sea, Bolivia | 1,000.00 | | -10.00 | +130.00 | +400.00 | **1,520.00** |
| 100 Medium @ 3.33, Land, Germany | 333.00 | (100 is not > 100) | -3.33 | +49.95 | +1,000.00 | **1,379.62** |
| 5 Small @ 2.49, Land, India | 12.45 | | +1.245 | +2.3655 | +50.00 | **66.06** (exact 66.0605) |

### Decisions where the brief is ambiguous

| Question | Decision | ADR |
|---|---|---|
| Percentages from the base cost or the running total? | Base cost | [3](docs/adr/0003-pricing-fixed-base.md) |
| When and how to round? | Only the total, once, HALF_UP; lines are exact | [4](docs/adr/0004-rounding.md) |
| Price is a `Double`, but the merge rule compares prices | `NUMERIC(10,2)` and `BigDecimal`; at most 2 decimals accepted | [1](docs/adr/0001-stack-java-spring-boot-postgresql.md) |
| Several prices for one color and size? | Cheapest lot first | [6](docs/adr/0006-cheapest-lot-first.md) |
| Does a quote reduce stock? | No; it is a quote, safe to repeat | [5](docs/adr/0005-quote-not-order.md) |
| "More than 100", "exceeds 1000" | Strictly greater: 101 and 1001 | [8](docs/adr/0008-input-and-errors.md) |
| Air reduction over 1000 units | 15% off the whole air charge | [8](docs/adr/0008-input-and-errors.md) |
| Edit a price to one another lot has | 409 `DUPLICATE_LOT` | [7](docs/adr/0007-concurrency-etag-idempotency.md) |
| Concurrent edits, retried adds | ETag/If-Match; required Idempotency-Key | [7](docs/adr/0007-concurrency-etag-idempotency.md) |
| Country format | ISO 3166-1 alpha-2, case-insensitive; `USA` accepted | [8](docs/adr/0008-input-and-errors.md) |
| Packages per order | One package type and one protection set | [8](docs/adr/0008-input-and-errors.md) |
| Data model | One `duck` table; each row is a lot | [2](docs/adr/0002-single-duck-table.md) |
| Frontend structure, retries, stale edits | One form; one key per dialog; reload prompt on 412 | [9](docs/adr/0009-frontend.md) |

The thresholds create price cliffs: 101 ducks can cost less than 100. This is implemented as specified; a real business might use tiered discounts.

---

## Errors

Every error has the same shape ([RFC 9457](https://www.rfc-editor.org/rfc/rfc9457) Problem Details). Clients should check `code`, never the wording.

```json
{
  "type": "https://duckstore.dev/errors/validation-failed",
  "title": "Validation failed",
  "status": 400,
  "detail": "2 fields are invalid",
  "instance": "/api/v1/ducks",
  "code": "VALIDATION_FAILED",
  "errors": [
    {"field": "color", "message": "must be one of Red, Green, Yellow, Black"},
    {"field": "unitPrice", "message": "must be greater than 0.00"}
  ],
  "traceId": "9ff5c937591048a5"
}
```

| Code | Status | When |
|---|---|---|
| `VALIDATION_FAILED` | 400 | A field is missing, has the wrong type, or breaks a rule; unknown fields |
| `MALFORMED_REQUEST` | 400 | The body is not valid JSON, is empty, or has duplicate keys |
| `INVALID_PARAMETER` | 400 | Bad `sort`, `page`, `size` or path id |
| `IDEMPOTENCY_KEY_REQUIRED` | 400 | Add without a UUID `Idempotency-Key` |
| `INVALID_PRECONDITION` | 400 | `If-Match` is not one quoted ETag or `*` |
| `DUCK_NOT_FOUND` | 404 | No active duck with that id |
| `NO_STOCK` | 404 | No active stock for that color and size |
| `NOT_FOUND` | 404 | Unknown path |
| `METHOD_NOT_ALLOWED` | 405 | Wrong HTTP method (see `Allow`) |
| `DUPLICATE_LOT` | 409 | Edit to a unit price another active lot already has |
| `INSUFFICIENT_STOCK` | 409 | Order larger than all active stock |
| `STALE_VERSION` | 412 | `If-Match` no longer matches: reload and retry |
| `PAYLOAD_TOO_LARGE` | 413 | Body over 16 KB |
| `UNSUPPORTED_MEDIA_TYPE` | 415 | Body not sent as `application/json` |
| `QUANTITY_LIMIT` | 422 | A merge would push stock past 2,147,483,647 |
| `IDEMPOTENCY_KEY_REUSED` | 422 | Same key, different request |
| `PRECONDITION_REQUIRED` | 428 | Edit without `If-Match` |
| `SERVICE_UNAVAILABLE` | 503 | Database unreachable; retry shortly |
| `INTERNAL_ERROR` | 500 | Unexpected; quote the `traceId` |

Every response carries `X-Request-Id`; the same id is the `traceId` in errors and in every server log line.

---

## Frontend

```
frontend/src
├─ api/            client.ts (fetch + Problem Details -> ApiError), ducks.ts (typed calls), types.ts
├─ components/     Modal, ConfirmDialog, Notice, Pagination: shared, no duck knowledge
├─ features/ducks/ WarehousePage, DuckTable, DuckForm (one form for add and edit), Add/Edit/Delete dialogs,
│                  duckSchema (Zod, same limits as the backend), useDucks (TanStack Query hooks)
└─ lib/            formatting, UUIDs
```

- **One form for add and edit** (`DuckForm`), as the brief asks: in edit mode color and size are shown but locked.
- **Server state in TanStack Query.** Every change refreshes the listing, so sorting and paging stay correct.
- **Errors where they belong.** The server's field errors appear under the matching input; a stale edit (412) offers "Reload the latest values"; a price clash (409) is explained on the price field; a duck deleted elsewhere closes the dialog with a message.
- **Safe adds.** Each opening of the Add dialog gets one `Idempotency-Key`, reused for retries and double clicks, so a duck is never added twice by accident.
- **Accessible.** Labelled fields with `aria-invalid` and linked messages, focus moves into dialogs and back, Escape closes, `aria-sort` on the quantity column, errors announced with `role="alert"`.
- **Same origin.** Vite (development) and NGINX (Docker) forward `/api` to the backend, so there is no CORS to configure.

---

## Backend architecture

```
backend/src/main/java/com/dh/duckstore
├─ warehouse            DuckCatalog: the only way other modules read stock
│  ├─ api               DuckController, request/response records, ETags, Idempotency-Key parsing
│  ├─ application       DuckService (add = merge-or-create, edit, delete, list)
│  ├─ domain            Duck, Color, Size
│  └─ infra             DuckRepository (JdbcClient, one atomic statement per write), idempotency
├─ store
│  ├─ api               QuoteController, QuoteRequest/QuoteResponse
│  ├─ application       QuoteService, wiring of the pricing domain, pricing configuration
│  ├─ domain            PackageType, Protection, ShippingMode, CountryCode, Adjustment
│  ├─ packaging         PackagingPolicy (size -> package), ShippingStrategy per mode
│  ├─ lots              LotAllocationStrategy, CheapestFirstAllocation
│  └─ pricing           PricingEngine + one class per rule
└─ shared               Money rules, error codes and handler, request id, body size limit, strict JSON
```

- **One stateless app, two modules.** Store depends on Warehouse only through the `DuckCatalog` port; a pricing change never touches warehouse code. `ArchitectureTest` enforces this.
- **The database guards the invariants.** The merge rule is a partial unique index plus an atomic upsert, so it holds across any number of app instances without locks.
- **Design patterns where the brief asks for them.** Packaging: a lookup table for size to package and the **Strategy** pattern per shipping mode. Pricing: a **rule pipeline** (each rule is one class implementing `PricingRule`), with the shipping charge delegated to the shipping strategy. Lot allocation is a replaceable strategy too.
- **Framework-free domain.** Pricing, packaging and allocation import no Spring or Jackson, so they are unit-tested in milliseconds.

### Data model

```sql
duck(id INTEGER identity, color, size, price NUMERIC(10,2), quantity INTEGER,
     deleted BOOLEAN, version BIGINT, created_at, updated_at, deleted_at)
UNIQUE (color, size, price) WHERE NOT deleted       -- the merge rule
INDEX  (quantity DESC, id)  WHERE NOT deleted       -- the listing
idempotency_key(idem_key UUID, request_hash, response_status, response_body, created_at)
```

### Operations

- `/actuator/health/liveness` and `/actuator/health/readiness` (readiness goes DOWN while the database is unreachable, so a load balancer stops routing to the instance).
- `/actuator/prometheus`: request metrics plus `duckstore_duck_added_total{result}` and `duckstore_quote_computed_total{mode}`.
- Idempotency keys older than 24 hours are purged hourly.

### Scaling path (designed, not built)

The app keeps no state, so it scales by running more copies behind a load balancer. Next steps, each only when measurements call for it: PgBouncer in front of PostgreSQL; a read replica for the listing (quotes stay on the primary so prices are never stale); a short-lived cache of active lots per color and size, evicted on every write. Not built because the brief rewards depth over breadth.
