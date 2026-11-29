# Swish architecture

Swish is a REST API for logging basketball shots: how many you took and made, by shot type and court spot.
One Spring Boot service that owns its data. Live at https://swish-alooa.duckdns.org (Swagger UI: `/swagger-ui.html`).

Status: live on AWS since 2026-11-22. CD (auto-deploy) not built yet; deploys run `deploy.sh` by hand on the server.

## The picture

```
push -> GitHub Actions: tests -> ARM image -> GHCR (public)

Internet --HTTPS--> EC2 t4g.micro (us-east-2, 1 GB RAM + 2 GB swap, Elastic IP)
                    Docker Compose:
                      Caddy :80/:443 (DuckDNS cert)
                        -> Swish :8080 (not published to the internet)
                             -> Redis (cache, 64 MB container)
                --> RDS Postgres 17 (private; port 5432 only from swish-ec2-sg)
```

## One request, step by step (GET /swish/api/v1/shots/7)

1. The client calls `https://swish-alooa.duckdns.org/swish/api/v1/shots/7`.
2. **Caddy** ends HTTPS (certificate for the DuckDNS name) and forwards plain HTTP to `swish:8080` inside
   Docker's network, adding `X-Forwarded-*` headers.
3. **Spring Security** (`config/SecurityConfig.java`): GET is public, so it passes.
4. **`ShotsController`** calls `ShotsService.findById(7)`.
5. **`ShotsServiceImpl.findById`** has `@Cacheable(cacheNames = "shots", key = "#id")`, so Spring checks **Redis** first.
   - Hit: return the cached `ShotsResponse`. No database call.
   - Miss: `ShotsRepository` reads the row from **RDS Postgres**, `ShotsMapper` turns it into a
     `ShotsResponse`, and Spring stores it in Redis (10 min TTL).
   - Redis down: the `CacheErrorHandler` in `config/CacheConfig.java` logs a warning and the request uses Postgres.
6. The response goes back as JSON. A missing id → `ShotsNotFoundException` → 404 `ErrorResponse`.

## The pieces

| Piece | What it does | Why it exists | Where |
| --- | --- | --- | --- |
| Controller | Endpoints under `/swish/api/v1/shots`: GET all, GET by id, POST, PATCH, DELETE | Thin HTTP layer | `controller/ShotsController.java` |
| Service | Business logic + cache annotations | Keeps rules out of the controller | `service/ShotsServiceImpl.java` |
| Repository | Database access (Spring Data JPA) | No hand-written SQL for CRUD | `repository/ShotsRepository.java` |
| Mapper | Request → entity, entity → response | API shape stays separate from the table | `mapper/ShotsMapper.java` |
| Model `Shots` | The table row + rules (`checkIfValid`, shooting %, assessment) | Domain rules live with the data | `model/Shots.java` |
| Enums | `Category`, `Location`, lenient `fromString` | Accept any case and surrounding spaces | `model/` |
| Validation | `@ValueOfEnum` on request fields | 400 before bad enum text reaches the service | `validation/` |
| Errors | `GlobalExceptionHandler` → one `ErrorResponse` shape | Every error looks the same | `exception/`, `dto/response/ErrorResponse.java` |
| Security | HTTP Basic for POST/PATCH/DELETE, GET public | Simple now, JWT later | `config/SecurityConfig.java` |
| Cache | Redis, cache-aside | Fewer database reads on GET by id | `config/CacheConfig.java`, `application.properties` |
| Swagger | springdoc OpenAPI UI | People can try the API | `config/OpenApiConfig.java` |
| Caddy | Reverse proxy + automatic HTTPS | The only door from the internet | `Caddyfile` |
| CI | Tests on every push; ARM image to GHCR on `main` | Broken code never becomes an image | `.github/workflows/ci.yml` |
| Deploy | `git pull`, compose `pull`, `up -d`, image prune | One command updates the server | `deploy.sh` |

## Data model

Table `shots`: `id` (auto), `category` (FREE_THROW, LAYUP, THREE, MIDDY, DUNK), `location`, `shots_taken`,
`shots_made`, `notes` (max 255), `timestamp`. Rules (`Shots.checkIfValid`): taken > 0, made ≥ 0, made ≤ taken.
The response adds `shootingPercentage` and `assessment` (thresholds per category in `Shots.thresholds`).

## Build, run, numbers

- Build `./mvnw compile`, tests `./mvnw test`. Local: `docker-compose.yml`. Prod: `docker-compose.prod.yml` (no Postgres; RDS instead).
- Env var names: `SPRING_DATASOURCE_*`, `SWISH_SECURITY_USERNAME/PASSWORD`, `REDIS_HOST`. Values live in `.env` (git-ignored).
- Memory limits: Swish 450 MB (`-XX:MaxRAMPercentage=65`, Tomcat 50 threads, Hikari pool 5), Redis 64 MB
  (`maxmemory 48mb`, `allkeys-lru`), Caddy 64 MB. Measured 2026-11-22: Swish ~294 MB, Redis ~5 MB, Caddy ~19 MB.
- k6 (`load/shots.js`: 10 virtual users, 30 s, GET by id, run from Calgary, 2026-11-22):
  before Redis p95 104.81 ms, median 57.13 ms, 123 req/s; after Redis (cold JVM) p95 96.71 ms, median 60.03 ms,
  113 req/s; Redis 4310 hits / 26 misses (99.4%). See DECISIONS.md, "k6 finding".
