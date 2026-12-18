# Swish

Swish is a REST API for logging basketball shots: how many you took and made, by shot type and court spot. It is one Spring Boot service with its own PostgreSQL database and a Redis cache, running on AWS.

**Try it:** [Swagger UI](https://swish-alooa.duckdns.org/swagger-ui.html) · [all shots](https://swish-alooa.duckdns.org/swish/api/v1/shots). Reading is public; creating, updating and deleting need a login.

## What works today

- Create, read, update and delete shot records, with input validation and one error shape for every failure.
- Each response includes the shooting percentage and an assessment for that shot type.
- Redis caches lookups by id, and the database is used if Redis is down.
- HTTPS through Caddy, on AWS EC2 with a private RDS Postgres database.
- GitHub Actions runs the tests on every push; on `main` it publishes an ARM Docker image.

## What doesn't yet

- Deploys are not automatic: `deploy.sh` is run by hand on the server.
- There is one shared login, not user accounts.
- No web or mobile front end.
- Listing shots has no filtering or pagination.
- No rate limiting.

## Run it

You need Docker. Put these variables in a `.env` file in the repo root (choose your own values; the file is git-ignored):

```
SPRING_DATASOURCE_NAME
SPRING_DATASOURCE_USERNAME
SPRING_DATASOURCE_PASSWORD
SWISH_SECURITY_USERNAME
SWISH_SECURITY_PASSWORD
```

```bash
docker compose up --build
```

The API is then at `http://localhost:8080/swish/api/v1/shots`, with Swagger UI at `http://localhost:8080/swagger-ui.html`.

## Test it

With JDK 21:

```bash
./mvnw test          # Windows: .\mvnw.cmd test
```

[`load/shots.js`](load/shots.js) is a k6 load test; the run command is at the top of the file.

## Where things are

| Path | What is in it |
| --- | --- |
| `src/main/java/com/alooa/swish/` | Controller, service, repository, model, errors, security, cache |
| `src/test/` | Unit, controller and cache tests |
| `docker-compose.yml`, `docker-compose.prod.yml`, `Caddyfile` | Local and production setup |
| `.github/workflows/ci.yml` | Tests and image build |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | How it works, one request step by step |
| [docs/DECISIONS.md](docs/DECISIONS.md) | Why it works that way |
