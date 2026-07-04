# GitHub User Service

A small Spring Boot service that exposes a single endpoint. Given a GitHub username it
fetches the user's profile and repositories from the GitHub REST API, merges them, and
returns a JSON payload in the shape agreed with the customer.

```
GET /api/v1/users/{username}
```

### Example

```bash
curl http://localhost:8080/api/v1/users/octocat
```

```json
{
  "user_name": "octocat",
  "display_name": "The Octocat",
  "avatar": "https://avatars.githubusercontent.com/u/583231?v=4",
  "geo_location": "San Francisco",
  "email": null,
  "url": "https://api.github.com/users/octocat",
  "created_at": "Tue, 25 Jan 2011 18:44:36 GMT",
  "repos": [
    { "name": "boysenberry-repo-1", "url": "https://api.github.com/repos/octocat/boysenberry-repo-1" }
  ]
}
```

The response is built by merging two GitHub endpoints
(`/users/{username}` and `/users/{username}/repos`) and translating them to the
customer's contract, which differs from GitHub's in two ways:

| Contract field | GitHub field  | Transformation                                              |
|----------------|---------------|-------------------------------------------------------------|
| `user_name`    | `login`       | rename                                                      |
| `display_name` | `name`        | rename                                                      |
| `avatar`       | `avatar_url`  | rename                                                      |
| `geo_location` | `location`    | rename                                                      |
| `created_at`   | `created_at`  | reformat ISO-8601 (`2011-01-25T18:44:36Z`) → RFC-1123 GMT   |
| `repos[].url`  | repo `url`    | the GitHub API URL (not the `html_url` browser link)        |

---

## Running the service

**Requirements:** JDK 21 (the Gradle build pins a Java 21 toolchain, so any locally
installed JDK 21+ works). No database or other infrastructure is required.

```bash
# Run it
./gradlew bootRun

# In another terminal
curl http://localhost:8080/api/v1/users/octocat
```

Build a runnable jar or a container image:

```bash
./gradlew clean build          # produces build/libs/github-user-service-0.0.1-SNAPSHOT.jar
java -jar build/libs/github-user-service-0.0.1-SNAPSHOT.jar

./gradlew bootBuildImage       # builds an OCI image via Cloud Native Buildpacks (no Dockerfile)
```

### Docker

A `Dockerfile` is provided for running the service without a local JDK — it builds and
packages the jar inside a multi-stage image (JDK to build, slim JRE to run, as a non-root
user):

```bash
docker build -t github-user-service .
docker run --rm -p 8080:8080 -e GITHUB_TOKEN=$GITHUB_TOKEN github-user-service
```

`GITHUB_TOKEN` is optional (omit it to run anonymously). `./gradlew bootBuildImage` above
is the equivalent Buildpacks route if you'd rather not maintain a Dockerfile. There is
deliberately no Docker Compose: the service is stateless with no backing infrastructure
to orchestrate.

### API documentation

Interactive OpenAPI docs are served while the app is running:

- Swagger UI: <http://localhost:8080/swagger-ui.html>
- OpenAPI spec: <http://localhost:8080/v3/api-docs>

### Health

Actuator exposes liveness/readiness at <http://localhost:8080/actuator/health>.

---

## Configuration

All settings live in `src/main/resources/application.yml` and are bound to the
`GitHubProperties` record. Defaults work out of the box; override via environment
variables or `-D` system properties.

| Property                | Default                  | Purpose                                             |
|-------------------------|--------------------------|-----------------------------------------------------|
| `github.base-url`       | `https://api.github.com` | GitHub REST API base URL                            |
| `github.token`          | `${GITHUB_TOKEN:}`       | Optional token; raises the rate limit 60→5000/hr    |
| `github.connect-timeout`| `3s`                     | Connect timeout for outbound calls                  |
| `github.read-timeout`   | `5s`                     | Read timeout for outbound calls                     |
| `github.repos-per-page` | `100`                    | Page size requested from the repos endpoint (max 100)|
| `github.repos-max-pages`| `10`                     | Safety cap on repo pages per lookup (10×100 = 1000) |
| `github.cache.ttl`      | `10m`                    | How long a merged response is cached                |
| `github.cache.max-size` | `1000`                   | Max cached users (bounds memory)                    |

The GitHub APIs need no authentication, but anonymous calls are rate limited to 60/hour.
To raise that limit, provide a token:

```bash
GITHUB_TOKEN=ghp_xxx ./gradlew bootRun
```

---

## Architecture

The code is organized by responsibility so each piece is small and independently
testable:

```
web/     UserController          – thin HTTP layer; validates input, delegates
         GlobalExceptionHandler  – maps exceptions → RFC 9457 ProblemDetail responses
service/ GitHubUserService       – orchestrates the two calls, caches, translates errors
         UserMapper              – GitHub models → contract (renames + date reformat)
client/  GitHubApi               – declarative @HttpExchange interface for GitHub
         GitHubClientConfig      – RestClient wiring (base URL, timeouts, optional token)
         dto/                    – inbound GitHub records
api/dto/ UserResponse, RepoResponse – outbound contract records
config/  GitHubProperties, CacheConfig
```

Request flow: `UserController → GitHubUserService → GitHubApi` (two calls) →
`UserMapper` → `UserResponse`.

### Key decisions & trade-offs

- **Spring Boot 4.1 / Java 21.** The exercise's skeleton was already on the latest
  Spring Boot 4.x line. I stayed there rather than dropping to 3.5.x because
  Spring Boot 3.5 reached open-source end-of-life on 2026-06-30 and no longer receives
  security patches — running on the actively-supported release is the production-ready
  choice. Java 21 lets the DTOs be immutable `record`s and keeps the mapping code terse.

- **Declarative HTTP client (`@HttpExchange` + `RestClient`).** GitHub access is
  expressed as a typed Java interface (`GitHubApi`); Spring generates the implementation.
  This keeps transport details out of the service layer, reads clearly, and is trivial
  to stub in tests. `RestClient` is the modern synchronous client — a reactive
  `WebClient` would add complexity this simple service doesn't need.

- **Caching with Caffeine.** GitHub rate limits anonymous callers to 60 requests/hour.
  Merged responses are cached in-memory (`@Cacheable`) with a bounded TTL and size, so
  repeat lookups don't re-hit GitHub. Caffeine keeps this dependency-free; a distributed
  cache (Redis) would be the next step for a multi-instance deployment but is overkill
  here.

- **Errors as RFC 9457 `ProblemDetail`.** A single `@RestControllerAdvice` maps failures
  to standard problem responses: `404` (unknown user), `400` (invalid username), `429`
  (GitHub rate limit exhausted), `502` (GitHub unavailable / timeouts). The controller
  and service never format responses themselves. When GitHub reports a rate-limit reset
  time (`Retry-After` or `X-RateLimit-Reset`), that hint is propagated as a standard
  `Retry-After` header on the `429` so callers can back off politely.

- **Repository pagination.** GitHub paginates the repos endpoint (30/page by default,
  100 max), signalling further pages with a `Link: rel="next"` header. The service
  requests `per_page=100` and follows `rel="next"` until GitHub reports no more pages,
  so users with more than 100 public repos are returned in full. A configurable page cap
  (`github.repos-max-pages`, default 10) bounds worst-case upstream calls for accounts
  with very large repo counts.

- **Defensive input handling.** Usernames are validated against GitHub's rules
  (alphanumeric plus non-consecutive hyphens, ≤39 chars) before any outbound call, so
  bad input fails fast with a 400. Connect/read timeouts prevent a slow GitHub from
  hanging request threads, and unknown JSON fields are ignored so upstream additions
  never break deserialization.

### Scope decisions

- **Repositories:** full `Link`-header pagination is implemented (`per_page=100`,
  following `rel="next"`), bounded by `github.repos-max-pages`. Raising the cap or making
  it unbounded is a one-line config change if huge accounts must be fully enumerated.
- **Rate limits:** GitHub's reset hint is surfaced via a `Retry-After` header, but the
  service does **not** retry upstream itself — blocking a request thread to wait out a
  reset would harm throughput, so retries are left to the caller. Conditional requests
  (ETags) were considered but skipped: the in-memory cache already absorbs repeat lookups,
  which is where they'd help most.

---

## Testing

```bash
./gradlew test
```

The tests form a small pyramid:

- **`UserMapperTest`** — pure unit tests for the field renames and the ISO-8601 →
  RFC-1123 date reformat, including null/edge cases.
- **`GitHubUserServiceTest`** — mocks the GitHub client and verifies orchestration and,
  importantly, that each upstream HTTP failure is translated to the right domain
  exception (404, 429, 403-with-exhausted-limit, 5xx, timeout).
- **`UserControllerIntegrationTest`** — a full `@SpringBootTest` slice that runs the real
  controller, service, mapper, cache, and HTTP client against a **WireMock** stand-in for
  GitHub. It asserts the exact contract JSON, the error statuses, and that a second
  lookup is served from cache (WireMock sees only one request).
```
