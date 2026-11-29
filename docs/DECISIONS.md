# Swish decisions

Each decision: what we chose, what we rejected, and why.

## API

**Custom `ErrorResponse`, not Spring's ProblemDetail**
- Chose: `ErrorResponse(statusCode, errors, message)`; `errors` is always a list, never null; `message` is a short headline.
- Why: every error has the same shape.

**One global exception handler**
- `GlobalExceptionHandler` maps each exception to a status (404, 400, 405, 415, 500). The catch-all 500 sends a
  generic message and logs the real error. Bad JSON never echoes the raw `ex.getMessage()`.
- Rule: a client mistake that shows up as a 500 in the logs = a missing handler.

**Lenient enum input**
- Chose: trim + `equalsIgnoreCase` in `Category.fromString` / `Location.fromString`. `ValueOfEnumValidator` follows
  the same rule; keep the two in sync.
- Rejected: `toUpperCase()`, because it is locale-dependent.

**HTTP Basic now, JWT later**
- GET public; POST/PATCH/DELETE need one Basic user. CSRF disabled: stateless API, no cookie login.
- Later, at the "auth" step: JWT (or OAuth2, e.g. Cognito) to learn it.
- Gotcha: WRONG Basic credentials get 401 even on a public GET (the login filter runs before the rules).

## Hosting (cheapest possible is a standing rule)

**Region us-east-2 (Ohio)** (2026-11-22)
- Why: the SWISH AWS project fixes it. Canada was considered and dropped.

**EC2 t4g.micro (ARM)** (2026-11-22)
- Why (researched 2026-11-28; Tomi didn't remember): cheapest. t4g.micro is about 20% cheaper per hour than
  t3.micro (x86), and AWS claims up to 40% better price-performance for T4g. Consequence: the image must be built for ARM (`linux/arm64`); an x86 image built on a PC fails
  on it with `exec format error`.

**RDS Postgres, not Postgres in a container** (2026-11-22)
- Chose: RDS `db.t4g.micro`, Single-AZ, private, while AWS credits last.
- Fallback: move to a container with `pg_dump` if credits run out.

**Caddy + free DuckDNS name, not API Gateway or nginx** (2026-11-22)
- Why (Tomi, 2026-11-28): free. Caddy gets and renews HTTPS certificates by itself. API Gateway bills per request;
  nginx is free but needs certbot for certificates. Given up: API Gateway's throttling (rate limiting).
  Own domain later (Tomi worried DuckDNS looks tacky).

**Swish has no `ports:` in prod; only Caddy does**
- Why: the only way in is through Caddy. That also makes `server.forward-headers-strategy=framework` safe:
  nobody can skip Caddy and send fake `X-Forwarded-*` headers.

**Image in GHCR, not ECR** (2026-11-22)
- ECR = AWS's own image registry. Why GHCR (researched 2026-11-28; Tomi didn't remember): free for public
  images, and CI logs in with the built-in `GITHUB_TOKEN`, so no AWS keys are stored in GitHub. Package is public,
  tagged commit SHA + `latest`. Later option: ECR + an IAM role on EC2 (pull with no stored password).

**Logs: `docker logs` with size caps + restart policy + free EC2 status alarm; CloudWatch logs later**

**Secrets in `.env` on the server (chmod 600), never in git**

## Cache

**Redis cache-aside on GET by id** (2026-11-22)
- `@Cacheable` on `findById`, `@CachePut` on update (the cache gets the new value), `@CacheEvict` on delete. TTL 10 min.
- Redis down → `CacheErrorHandler` logs and falls back to Postgres. Short timeouts (300 ms connect, 500 ms command)
  stop hangs. Redis health indicator is off, so a cache outage doesn't mark Swish unhealthy.

**JDK serialization for cached values**
- `ShotsResponse implements Serializable`, so the Redis cache can store it.
- Why (researched 2026-11-28; Tomi didn't remember): it is Spring's default for the Redis cache. Weak spots: no `serialVersionUID`, so changing `ShotsResponse`
  can break old cached entries; Redis shows binary instead of readable JSON; Java-only. Better: a JSON serializer
  (arch-challenger, 2026-11-28: change soon, small change).

**k6 finding** (2026-11-22)
- Redis barely moved p95 (104.81 → 96.71 ms). k6 times the whole request from the client, so ~42 ms of
  network dominates a ~1 ms primary-key lookup.

## Delivery

**CI: GitHub Actions**
- Every push runs `./mvnw -B verify`. On `main`, an ARM image (build stage `--platform=$BUILDPLATFORM`) goes to GHCR.

**CD: option A** (2026-11-25, to be re-confirmed)
- Chose: port 22 open to everyone, key-only, with a new key used only by Actions; the job runs `deploy.sh`.
- Rejected for now: allow only GitHub's address ranges (huge list, changes often); the job opens 22 for its own
  address (needs AWS credentials in GitHub); AWS Systems Manager, no SSH (most secure, most new concepts). Maybe later.
