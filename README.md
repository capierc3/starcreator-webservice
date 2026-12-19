# Stellar Foundry API

Spring Boot service that generates scientifically grounded star systems: stars, planets, moons, rings and belts.

- **App:** https://stellarfoundry.brickroadsoftware.com
- **API docs:** https://stellarfoundry.brickroadsoftware.com/swagger-ui.html

## Access

| Endpoint | Without a key | With `X-Api-Key` |
|---|---|---|
| `GET /api/v1/solarsystem` | 150 requests per IP per day, shared with the row below | Unlimited |
| `GET /api/v1/solarsystem/{id}` | Shared with the row above | Unlimited |
| `POST /api/v1/solarsystem` (saves to the database) | 401 | Unlimited |

The limit resets at midnight UTC. Change it with the `RATE_LIMIT_DAILY` environment variable.

## Running locally

Needs JDK 23, Maven and PostgreSQL.

1. Copy `.env.example` to `.env` and fill it in. Docker Compose needs all four values.
2. Run `mvn spring-boot:run -Dspring-boot.run.profiles=dev`
3. Open http://localhost:8080/swagger-ui.html

Set `SPRING_DATASOURCE_URL` if your database isn't at the default address.

## Tests

`mvn test -DexcludeTags=integration` runs the tests that don't need a database.
