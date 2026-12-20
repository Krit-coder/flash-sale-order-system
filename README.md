# Flash Sale Order System

![CI](https://github.com/Krit-coder/flash-sale-order-system/actions/workflows/ci.yml/badge.svg)

An event-driven microservices system that sells limited stock to a sudden crowd of buyers
**without overselling**, using a choreographed Saga over Kafka, the transactional outbox
pattern, and idempotent consumers.

> **Live demo:** _coming soon_

![Flash sale demo: 200 buyers, 10 units, live dashboard, 0 oversold](docs/demo.gif)

## Highlights
- **0 oversold** in every test: 200 concurrent buyers for 10 units → exactly 10 sold
- **Saga p95 1.04 s** at 50 orders/s; capacity ~80 orders/s on a laptop (k6)
- **16× faster** end-to-end after finding and fixing the real bottleneck (serial outbox publisher)
- **Exactly-once effect** on top of at-least-once Kafka: outbox + inbox (deduplication)
- **Live dashboard** over Server-Sent Events; rate limiting, circuit breaker, idempotency keys
- **CI** on every push: ~70 tests incl. Testcontainers (real MySQL + Kafka), Docker image builds

## Architecture

```mermaid
flowchart LR
    U[Browser<br/>Angular 22] -->|HTTPS| C[Caddy]
    C --> N[Nginx<br/>static + /api proxy]
    N --> G[API Gateway<br/>rate limit · circuit breaker · CORS]
    G -. lookup .-> E[Eureka]
    G --> O[Order Service]
    G --> I[Inventory Service]
    G --> P[Payment Service]
    G --- R[(Redis)]
    O <-->|events| K{{Kafka}}
    I <-->|events| K
    P <-->|events| K
    O --- DB1[(order_db)]
    I --- DB2[(inventory_db)]
    P --- DB3[(payment_db)]
```

### Order flow (choreographed Saga)
1. `POST /api/orders` → Order Service saves the order as **PENDING** and an `OrderCreated` event in the **same transaction** (outbox) → returns **202 Accepted** + `Location`.
2. Inventory reserves stock with an **atomic conditional UPDATE** → `StockReserved` or `StockRejected`.
3. Payment charges → `PaymentSucceeded` or `PaymentFailed`.
4. Order becomes **CONFIRMED**, or **CANCELLED** with compensation (reserved stock released).
5. Every state change is pushed live to the dashboard via **SSE**.

## Tech stack
| Layer | Technology |
|---|---|
| Backend | Java 21, Spring Boot 4.1, Spring Cloud 2025.1 (Gateway, Eureka), Spring Kafka, JPA, Flyway, Resilience4j |
| Messaging / data | Apache Kafka 4.3 (KRaft), MySQL 8.4 (database per service), Redis 8 |
| Frontend | Angular 22 (standalone, signals, zoneless), RxJS, EventSource (SSE) |
| Testing | JUnit 5, Mockito, AssertJ, Testcontainers, Awaitility, JaCoCo, k6 |
| Delivery | Docker (multi-stage, layered jars, non-root), Docker Compose, Nginx, Caddy, GitHub Actions, Dependabot |

## Key design decisions
| Problem | Solution |
|---|---|
| Overselling under concurrency | Atomic `UPDATE ... WHERE available_qty >= ?` (also OPTIMISTIC and NAIVE strategies for comparison) |
| DB write and Kafka publish can't be atomic | **Transactional outbox** + batched publisher with exponential backoff |
| Kafka delivers at least once | **Inbox table** (`INSERT IGNORE` on event id) makes consumers idempotent |
| Events can arrive out of order | Retryable `OrderNotReadyException` until the order exists |
| Poison messages | Retries, then a dead-letter topic `<topic>.<service>.dlt` |
| Double clicks / client retries | `Idempotency-Key` header + unique constraint |
| Traffic spikes | Redis token-bucket rate limiter at the gateway (429) |
| Slow or failing inventory | Circuit breaker with fallback |

## Performance (k6)
| Scenario | Result |
|---|---|
| Flash crowd: 200 buyers, 10 units | 10 sold, **0 oversold**, drained in ~5.6 s (was 39 s) |
| Steady 50 orders/s | Placement p95 **16.5 ms**, end-to-end Saga p95 **1.04 s** (was 16.4 s) |
| Steady 100 orders/s | Saga p95 11.9 s → capacity ≈ **80 orders/s** on one laptop |

**Bottleneck story:** the first guess (payment partitions) was wrong. Raising Kafka partitions 3 → 12 only cut p95 from 16.4 s to 12.5 s. Measuring showed the outbox publisher sent one event at a time and waited for each ack. Batching (send up to 100, wait for all acks once, one `UPDATE`) cut p95 to 1.04 s.

## Test coverage (JaCoCo)
| Service | Line coverage |
|---|---|
| order-service | 74% |
| inventory-service | 77% |
| payment-service | 86% |

## Run locally
**Requirements:** Docker Desktop. (For development without Docker for the services: JDK 21 and Node 24.)

```bash
git clone https://github.com/Krit-coder/flash-sale-order-system.git
cd flash-sale-order-system
cp .env.example .env          # then set your own passwords
docker compose --profile app up -d --build
```
| URL | What |
|---|---|
| http://localhost:3000 | App: Sale page, Live dashboard, Load simulator |
| http://localhost:8080 | API Gateway |
| http://localhost:8761 | Eureka dashboard |
| http://localhost:8090 | Kafka UI |

**Development mode:** `docker compose up -d` starts only the infrastructure (MySQL, Kafka, Redis, Kafka UI). Then run the services from your IDE and the frontend with `npm start` in `frontend/` (http://localhost:4200).

**Production:** `docker compose -f docker-compose.yml -f docker-compose.prod.yml --profile app up -d --build`. Only Caddy (80/443, automatic HTTPS) is published; set `DOMAIN` and `CORS_ALLOWED_ORIGINS` in `.env`.

## API (through the gateway)
| Method | Path | Notes |
|---|---|---|
| POST | `/api/orders` | Headers `Idempotency-Key`, `X-User-Id`; returns 202 + `Location`; rate limited |
| GET | `/api/orders/{id}` | Order status |
| GET | `/api/orders/stream` | SSE stream of order changes |
| GET | `/api/orders/recent`, `/api/orders/stats` | Dashboard data |
| GET / POST | `/api/products` | List / create products |
| GET | `/api/payments/**` | Read-only |

A Postman collection is in [`postman/`](postman/), and the k6 scripts are in [`load-tests/`](load-tests/).

## Project structure
```
api-gateway/         Spring Cloud Gateway: routing, rate limit, circuit breaker, CORS
discovery-server/    Eureka
order-service/       Orders, Saga state, outbox, SSE dashboard
inventory-service/   Products, stock reservation strategies
payment-service/     Simulated payment gateway
frontend/            Angular app + Nginx config
load-tests/          k6 scripts and HTML reports
docker/              MySQL init script, Caddy config
.github/             CI workflow, Dependabot
```