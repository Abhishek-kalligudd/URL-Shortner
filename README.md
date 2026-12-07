# URL Shortener with Real-Time Analytics

A full-stack URL Shortener and Click Analytics platform built with **Java 17**, **Spring Boot 3**, **MySQL 8**, **Flyway**, **Redis**, **React 18**, and **Docker**.

## Project Structure

```text
URL-Shortner/
├── backend/              # Java 17 + Spring Boot 3 REST API, Flyway migrations, tests
│   ├── src/
│   ├── pom.xml
│   └── Dockerfile
├── frontend/             # React 18 + Vite glassmorphism dashboard + Nginx config
│   ├── src/
│   ├── package.json
│   ├── vite.config.js
│   ├── nginx.conf
│   └── Dockerfile
├── docker-compose.yml    # Orchestrates mysql, redis, backend, and frontend
├── .env.example          # Environment configuration template
├── requests.http         # Sample HTTP requests
└── README.md
```

## Features
- **Short Link Creation**: Base62 encoding of auto-increment IDs or custom aliases (`4-20` alphanumeric chars) with optional UTC expiration.
- **Fast Cache-Aside Redirects (`302`)**: Redis lookup (`url:cache:{shortCode}`) with TTL matching remaining link expiry (24h default). Returns `404` if missing and `410 Gone` if expired.
- **Non-Blocking Enriched Click Analytics**: Bounded `@Async` thread pool increments Redis click counters (`url:clicks:{shortCode}`), parses `User-Agent` into `Browser · OS · Device`, resolves GeoIP (`country`, `city` with 24h Redis caching), and persists `click_events` in MySQL. A `@Scheduled` job flushes Redis counters into MySQL every 30s via atomic `GETDEL`.
- **Fixed-Window IP Rate Limiting**: Atomic Redis Lua-scripted limiter (`10` creates/min, `100` redirects/min, configurable) returning `429 Too Many Requests` with `Retry-After`.
- **Glassmorphism ReactJS Dashboard**: Create & copy short links, view paginated link status, and inspect 7d/30d click charts, browsers/devices, locations, and referrers.
- **API Docs & Observability**: Swagger UI at `/swagger-ui.html`, uniform `@RestControllerAdvice` JSON error responses, Flyway migrations (`V1` & `V2`), and Spring Boot Actuator (`/actuator/health`).

## Architecture

```mermaid
flowchart LR
    Browser["Browser / Client"] -->|"HTTP :8080"| Nginx["Frontend Container (React + Nginx)"]
    Nginx -->|"/ & /assets/*"| ReactSPA["React 18 Dashboard"]
    Nginx -->|"/api/* & /{shortCode}"| Interceptor["RateLimitInterceptor (Redis Lua)"]
    Interceptor -->|"Exceeded"| Rate429["429 + Retry-After"]
    Interceptor -->|"Allowed"| Controller["ShortUrlController (Spring Boot)"]

    Controller -->|"GET /{shortCode}"| Cache["UrlCacheService (Redis)"]
    Cache -->|"Hit"| Redirect["302 Redirect"]
    Cache -->|"Miss"| MySQL["ShortUrlRepository (MySQL 8)"]
    MySQL -->|"Populate TTL"| Cache

    Controller -.->|"@Async Bounded Pool"| ClickSvc["ClickTrackingService + GeoIpService"]
    ClickSvc -->|"INCR url:clicks:{code}"| RedisCounters["Redis Counters & Geo Cache"]
    ClickSvc -->|"INSERT click_events"| MySQLClicks["MySQL click_events"]

    Scheduler["ClickFlushScheduler (30s)"] -->|"GETDEL + Update"| RedisCounters
    Scheduler -->|"UPDATE short_urls.total_clicks"| MySQL
```

### Redirect Flow
1. Nginx forwards `/{shortCode}` to the Spring Boot backend, preserving `X-Forwarded-For` and `X-Real-IP`.
2. `RateLimitInterceptor` checks the client IP against the Redis fixed-window limit (`100` req/min).
3. `ShortUrlService` checks Redis (`url:cache:{shortCode}`). On cache miss, it queries MySQL, validates expiry (`410` if expired), and caches the URL with remaining TTL.
4. `ClickTrackingService` runs asynchronously on a bounded executor (`DiscardOldestPolicy`) to increment `url:clicks:{shortCode}`, parse `Browser · OS · Device`, resolve GeoIP, and save a `ClickEvent` row without blocking the `302` response.
5. Every 30 seconds, `ClickFlushScheduler` atomically drains `url:clicks:*` into `short_urls.total_clicks`.

## Tech Stack
- **Backend**: Java 17, Spring Boot 3.4.x, Maven, Spring Data JPA, Flyway
- **Frontend**: React 18, Vite, Nginx
- **Data & Cache**: MySQL 8.4, Redis 7 (Lettuce + Lua script)
- **Docs & Ops**: springdoc-openapi (Swagger UI), Spring Boot Actuator, Docker & Docker Compose
- **Testing**: JUnit 5, Mockito, MockMvc, Testcontainers (MySQL 8.4 + Redis 7)

## How to Run

### Option 1: Docker Compose (Recommended)
1. Copy `.env.example` to `.env` and set strong database passwords:
   ```bash
   cp .env.example .env
   ```
2. Start all four services (`mysql`, `redis`, `backend`, `frontend`):
   ```bash
   docker-compose up --build -d
   ```
3. Open in your browser (using your configured `SERVER_PORT`, default `8080`):
   - **React Dashboard**: `http://localhost:8080/`
   - **Swagger UI**: `http://localhost:8080/swagger-ui.html`
   - **Health Check**: `http://localhost:8080/actuator/health`

### Option 2: Local Development (Separate Backend & Frontend Terminals)
1. Start MySQL 8 and Redis 7 locally, then run the backend (`:8080`):
   ```bash
   cd backend
   export DB_USERNAME=urlshortener
   export DB_PASSWORD=your_password
   mvn spring-boot:run
   ```
2. In a second terminal, start the React dev server (`:5173`, proxied to `:8080`):
   ```bash
   cd frontend
   npm install
   npm run dev
   ```
   Open `http://localhost:5173/`.

### Running Tests
```bash
cd backend
mvn test
```
*(Runs unit, MockMvc slice, and Testcontainers MySQL + Redis integration tests; requires Docker running.)*

## API Examples (`curl`)

**Create a short URL:**
```bash
curl -i -X POST http://localhost:8080/api/urls \
  -H "Content-Type: application/json" \
  -d '{"originalUrl": "https://spring.io/projects/spring-boot", "customAlias": "springboot25"}'
```

**Redirect (`302`):**
```bash
curl -i -A "Mozilla/5.0" -e "https://news.ycombinator.com" http://localhost:8080/springboot25
```

**Analytics stats (last 7 or 30 days):**
```bash
curl -s "http://localhost:8080/api/urls/springboot25/stats?days=7"
```

**Paginated link listing:**
```bash
curl -s "http://localhost:8080/api/urls?page=0&size=20&sort=createdAt,desc"
```

**Delete link:**
```bash
curl -i -X DELETE http://localhost:8080/api/urls/springboot25
```

## Design Decisions
- **Base62 of Auto-Increment ID**: Guarantees collision-free, compact short codes (`62^6 ≈ 56.8B` combinations in 6 characters) without collision-retry loops.
- **Async Click Tracking + Redis Flush**: Decouples `click_events` inserts, GeoIP calls, and `total_clicks` updates from the `302` redirect path to keep redirect latency low and avoid DB row-lock contention.
- **Redis for Caching, Counters & Rate Limiting**: Combines TTL-bounded URL caching, atomic `INCR`/`GETDEL` counters, GeoIP response caching, and atomic Lua fixed-window rate limiting in one in-memory store.

## Future Improvements
- **Authentication & Multi-Tenancy**: JWT/API key auth so users own private links and per-key rate limits.
- **Distributed ID Generation**: Snowflake IDs or pre-allocated ID segments for horizontally sharded databases.
- **Streaming Analytics Pipeline**: Kafka + ClickHouse for high-throughput click ingestion.
- **QR Code Generation**: Downloadable SVG/PNG QR codes for each short link.
