# Settled

A double-entry ledger as a service. Settled records transactions against accounts that already exist, keeps every transaction balanced (total debits equal total credits), and never deletes history.

**Status:** P0 (local development foundation) is complete. P1 (securing the ledger) is under way. The ledger now rejects every call without a valid token, checks a role on every endpoint, and Keycloak runs in Compose with a realm that is built by a script. The gateway now sits in front of the ledger and routes API calls to it. Login and browser sessions are not built yet, so the UI cannot call the API for now. See [Architecture](#architecture) and [What is not built yet](#what-is-not-built-yet).

---

## Stack

| Layer               | Technology                                                             |
| ------------------- | ---------------------------------------------------------------------- |
| Backend             | Java 25, Spring Boot 4.2, Spring Data JPA, Flyway, springdoc-openapi   |
| Gateway             | Spring Cloud Gateway Server MVC (Spring Cloud 2026.0), Spring Boot 4.2 |
| Security            | Spring Security (OAuth2 resource server, JWT), Keycloak 26 in dev      |
| Database            | PostgreSQL (UUID primary keys, `NUMERIC(19,4)` money, `TIMESTAMPTZ`)   |
| Frontend            | Vue 3.5, TypeScript 6.0, Vite 8, Pinia, Vue Router, Tailwind CSS 4     |
| Tests               | JUnit 5, Mockito, Testcontainers (PostgreSQL), Vitest                  |
| Tooling             | Maven, Spotless (Palantir Java Format), JaCoCo, ESLint, Prettier       |
| Local orchestration | Docker Compose                                                         |

---

## Project structure

```
settled/
├── settled-backend/        Spring Boot service (controllers, services, repositories, security, Flyway migrations)
├── settled-gateway/        Spring Cloud Gateway service: routing, request IDs, clean upstream errors
├── settled-ui/             Vue 3 single-page app, served by nginx in Docker
├── settled-api-collection/ Bruno API collection for trying the endpoints
├── scripts/                Development helpers: seed-dev-data.mjs, setup-keycloak.mjs, system-token.mjs, gen-dev-keys.sh
├── docs/adr/               Architecture decision records
├── docker-compose.yaml     Local stack: postgres, redis, keycloak, keycloak-setup, backend, gateway, seed, frontend
├── .env.example            Template for the local .env: every variable Compose reads
├── .github/                CI workflow and issue/PR templates
├── LICENSE
└── README.md
```

---

## Architecture

Decisions behind this section are recorded in [docs/adr](docs/adr/README.md).

### Today

```mermaid
flowchart LR
  B["Browser"] --> N["nginx :3000<br/>serves the UI, proxies /api/"]
  N -->|"no token, so 401"| L["Ledger API<br/>validates JWTs"]
  M["Machine callers<br/>Bearer token"] --> G["Gateway :8080<br/>routes /api/**"]
  G --> L
  M -->|"token request"| K["Keycloak :8180"]
  L -->|"public keys, JWKS"| K
  L --> P[("PostgreSQL")]
```

The ledger is a resource server. It checks every request's JWT (signature, issuer, audience) and returns `401` with the standard error envelope if the token is missing or invalid. Only the health endpoints and, in dev, Swagger are open. Every endpoint also requires one role (`LEDGER_READ`, `LEDGER_WRITE` or `LEDGER_ADMIN`, see [Endpoints](#endpoints)). A valid token without it gets `403` with error code `AUTH_002`.

Callers that can get a token work. Bruno and the seed script both do. The browser UI cannot, because it has no login and sends no token. That gap is what the gateway's login closes.

The gateway is the first piece of that. Machine callers reach the ledger through it on port 8080. It routes `/api/**` and the Swagger paths to the ledger, passes `Authorization` and `Idempotency-Key` through, and answers in the standard error envelope when the ledger cannot: `503` with `GW_001` if it is unreachable, `504` with `GW_002` if it does not answer in time (2 seconds to connect, 10 to respond). The browser path is unchanged: nginx still calls the ledger directly over the Docker network until the login exists.

### Planned (P1): auth behind a single gateway

Designed, not built, apart from the Keycloak and ledger parts described above and the gateway's routing (rows 2 and 6 below). See [ADR 0012](docs/adr/0012-authentication-and-authorization.md) (tokens and roles), [ADR 0013](docs/adr/0013-edge-gateway-browser-sessions.md) (gateway and browser sessions) and [ADR 0014](docs/adr/0014-token-design.md) (token settings).

```mermaid
flowchart TB
  B["Browser<br/>Admin UI"]
  M["Machine callers"]
  N["nginx<br/>UI static files, same origin"]
  G["Gateway<br/>the only way in"]
  KP["Keycloak proxy<br/>/realms/settled only"]
  K["Identity provider<br/>Keycloak in dev"]
  L["Ledger API<br/>validates tokens only"]
  P[("PostgreSQL")]
  B -->|"1 session cookie"| N
  N --> G
  M -->|"2 Bearer token"| G
  M -->|"3 signed-JWT login"| KP
  KP -->|"4 realm paths only"| K
  G -->|"5 user login via adapter, keeps tokens"| K
  G -->|"6 relays Bearer token"| L
  L -->|"7 public keys, JWKS"| K
  L -->|"8 reads and writes"| P
```

| #   | What happens                                                                                  |
| --- | --------------------------------------------------------------------------------------------- |
| 1   | The browser holds only an `HttpOnly` session cookie. It never sees a token.                   |
| 2   | A machine caller sends its Bearer token to the gateway. The gateway passes it through. Built. |
| 3   | A machine caller gets its token from Keycloak with a signed JWT. There is no shared secret.   |
| 4   | The proxy exposes `/realms/settled` only. The admin console and management port stay private. |
| 5   | The gateway signs users in via a `LoginProvider` adapter and keeps their tokens server-side.  |
| 6   | The gateway relays the Bearer token to the ledger. Built.                                     |
| 7   | The ledger fetches Keycloak's public keys to verify token signatures. Built.                  |
| 8   | The ledger reads and writes its data.                                                         |

#### Login and request flow

A user's login and the requests after it. Only the sign-in step changes when the identity provider changes. Machine callers skip the login: they get a token from the identity provider with a signed JWT and send it to the gateway.

```mermaid
sequenceDiagram
  participant V as Vue app
  participant G as Gateway
  participant I as Identity provider
  participant L as Ledger
  V->>G: post credentials over HTTPS
  G->>I: sign in via adapter
  I-->>G: tokens
  G-->>V: session cookie only
  Note over V,L: later requests
  V->>G: API call with cookie
  G->>L: Bearer token
  Note over L: validates signature, iss, aud and role, keys via JWKS
  L-->>G: response
  G-->>V: response
```

**Principles**

- **We do not write authentication.** The identity provider (Keycloak in dev) checks the credentials and issues the tokens. The ledger is a resource server: it validates the JWT (signature, issuer, audience) and maps the role claim to `LEDGER_*` authorities. It has no login, no passwords and no sessions.
- **The login form is ours, in the Vue app.** It posts the credentials to the gateway over HTTPS. The gateway signs in at the identity provider through a `LoginProvider` adapter, one per provider, and keeps the tokens. The browser only ever receives a session cookie. This uses the provider's password sign-in, so there is no redirect to a provider-hosted page, and MFA support depends on the provider.
- **The gateway is the only way in** for every caller, human or machine. It holds no domain logic: routing, login and session only. Today it routes `/api/**` and the Swagger paths, both to the ledger. It tags every request with an `X-Request-ID` (it keeps a valid one from the caller, otherwise it makes a UUID), sends it on to the ledger and returns it in the response. It exposes only `/actuator/health`. Extracted services later add routes.
- **The ledger always validates the token itself**, whoever sent it. The gateway is never the only check.
- **The token contract is what ties the pieces together.** Any issuer must provide `iss`, an `aud` the ledger is configured to accept (`settled-api` on Keycloak), a stable `sub`, and a role claim yielding `LEDGER_*` authorities. There are three roles, `LEDGER_READ`, `LEDGER_WRITE` and `LEDGER_ADMIN`, and none implies another. Keycloak access tokens last 10 minutes.
- **The issuer is swappable.** The same configuration keys are used in every environment and only the values change: the ledger's base `application.yaml` reads the issuer and key-set URIs from `KEYCLOAK_ISSUER_URI` and `KEYCLOAK_JWK_SET_URI`, and `application-gcp.yaml` is a keys-only placeholder. Moving human login to Google Identity Platform means a configuration change plus its `LoginProvider` adapter. Machine login would need a different mechanism, so the GCP issuer is not decided.
- **Direct access is closed.** The ledger is not reachable except through the gateway, enforced by network configuration. Locally, Compose publishes port 8080 for the gateway only, not for the ledger. The UI's nginx and the seed container still call the ledger directly over the Docker network, which moves behind the gateway later.

---

## Quick start

### Prerequisites

- Docker with Docker Compose v2 (`docker compose`, with a space)
- OpenSSL, to generate the dev keys and secrets
- Node.js 26, to run the helper scripts from your own shell (the seed and the Keycloak setup run in containers)
- Only if you run things outside Docker: Java 25, Maven 3.9+

### 1. Create a `.env` file at the repository root

Copy the template and fill in the values that suit you:

```bash
cp .env.example .env
```

`.env.example` lists every variable Compose reads. `.env` is never committed.

The Postgres healthcheck in `docker-compose.yaml` is hard-coded to the database `settled`, so keep `POSTGRES_DB=settled` or the backend will never start.

Generate the gateway client secret once with `openssl rand -hex 32` and paste the result as the value of `KEYCLOAK_GATEWAY_CLIENT_SECRET`. `.env` is not a shell script, so do not write `$(openssl ...)` in it: Compose and Node read it as plain text, and Bash would produce a different value each time. Every secret and password comes from this file. Nothing is hardcoded, and the Keycloak setup refuses to start without them. The passwords in the template are sample values for local use only, so change them if anything beyond your own machine can reach the stack.

Do not `source .env` in the terminal you run `docker compose` from. Variables exported in your shell override `.env` in Compose, so a stale value can survive after you fix the file.

### 2. Generate the machine client's keys

```bash
./scripts/gen-dev-keys.sh
```

This creates a key pair in `.keys/` (gitignored). The private key signs the machine clients' logins (`settled-system` and the dev-only `settled-seed`). Keycloak only ever receives the public certificate. The script skips keys that already exist, so running it again is safe.

### 3. Start the stack

```bash
docker compose up --build
```

| Service       | URL                                   |
| ------------- | ------------------------------------- |
| Frontend      | http://localhost:3000                 |
| API (gateway) | http://localhost:8080/api/v1          |
| Swagger UI    | http://localhost:8080/swagger-ui.html |
| Health        | http://localhost:8080/actuator/health |
| Keycloak      | http://localhost:8180                 |
| PostgreSQL    | localhost:5432                        |

Keycloak listens on `127.0.0.1` only. Its admin console logs in with `KEYCLOAK_ADMIN_USER` and `KEYCLOAK_ADMIN_PASSWORD`.

Port 8080 is the gateway. The ledger's own port is not published. The frontend's nginx proxies `/api/` to the ledger over the Docker network, so the browser only talks to port 3000. Until the gateway's login exists the UI has no token, so its API calls are rejected with `401`. Health on 8080 is the gateway's own.

Swagger is a dev-profile feature, and Compose starts the backend and gateway with the `dev` profile (see [Configuration and secrets](#configuration-and-secrets)). To use it, press **Authorize** and paste a token (see [Keycloak and tokens](#keycloak-and-tokens)).

Flyway applies the migrations in `settled-backend/src/main/resources/db/migration` on startup. To wipe the database and the Keycloak realm and start clean:

```bash
docker compose down -v
```

The next `up` rebuilds everything, because the realm is created by a script, not kept in a volume.

### 4. Dummy data

A one-shot `seed` container starts once the backend is healthy and the Keycloak setup has finished. It signs in as the dev-only `settled-seed` client (creating accounts needs `LEDGER_ADMIN`), loads some dummy data through the public API (8 accounts of every type, 12 transactions: 10 posted, 2 drafts) and exits. It is safe to re-run, because anything that already exists is skipped. You can also run it by hand against a running stack:

```bash
node --env-file=.env scripts/seed-dev-data.mjs
```

This is for local development only.

### Keycloak and tokens

`docker compose up -d` starts Keycloak, then a one-shot `keycloak-setup` container builds the `settled` realm: the roles, the clients and the dev users. Only after that does `seed` run. The script is idempotent, so you can also rerun it against a running stack:

```bash
docker compose run --rm keycloak-setup
```

| Who                                | Roles                                         | How it logs in                               |
| ---------------------------------- | --------------------------------------------- | -------------------------------------------- |
| `admin` (user)                     | `LEDGER_READ`, `LEDGER_WRITE`, `LEDGER_ADMIN` | password, from `SETTLED_ADMIN_PASSWORD`      |
| `writer` (user)                    | `LEDGER_READ`, `LEDGER_WRITE`                 | password, from `SETTLED_WRITER_PASSWORD`     |
| `reader` (user)                    | `LEDGER_READ`                                 | password, from `SETTLED_READER_PASSWORD`     |
| `settled-system` (machine)         | `LEDGER_READ`, `LEDGER_WRITE`                 | signed JWT, using `.keys/settled-system.key` |
| `settled-seed` (machine, dev only) | `LEDGER_READ`, `LEDGER_WRITE`, `LEDGER_ADMIN` | signed JWT, using `.keys/settled-system.key` |

Users sign in through the `settled-gateway` client, the only client with password sign-in enabled. Machine callers use `settled-system`, which has no secret to leak: it proves itself with a signed request. `settled-seed` is the same kind of client with all three roles, for the seed script only. It exists in dev and must not be created in production.

Get a machine token and call the API:

```bash
TOKEN=$(node --env-file=.env scripts/system-token.mjs)
curl -H "Authorization: Bearer $TOKEN" localhost:8080/api/v1/accounts
```

Tokens last 10 minutes. The access token carries roles and the audience `settled-api`, and no personal data.

Keycloak gotchas:

- The ledger checks the issuer by its public name (`localhost:8180`) but fetches the signing keys from inside Docker (`keycloak:8080`). That is why the issuer and the JWK set URI differ. If the API returns `401` with no `error="invalid_token"` in the `WWW-Authenticate` header, the backend probably cannot reach the key endpoint.
- `docker compose down -v` removes the realm. The next `up` rebuilds it, and your `.env` secrets and the keys in `.keys/` still apply.
- Keycloak's port is published on `127.0.0.1` only.

---

## How a transaction works

A transaction is built up in steps, the way accounting systems do it, and is locked once posted.

1. **Create** a transaction. It starts in `DRAFT`.
2. **Add postings** one at a time. Each posting is a `DEBIT` or `CREDIT` of an amount against an account.
3. **Post** the transaction. This succeeds only if it is in `DRAFT`, has at least one posting, and total debits equal total credits. A posted transaction can no longer take postings.

Nothing is deleted. Statuses are `DRAFT`, `POSTED` and `REVERSED`.

Every request needs a token with the right role. Get one as shown in [Keycloak and tokens](#keycloak-and-tokens), then:

```bash
# 0. Get a token (valid for 10 minutes). Creating accounts needs LEDGER_ADMIN, which only
#    the dev-only settled-seed client holds, so ask for that one.
TOKEN=$(SETTLED_CLIENT_ID=settled-seed node --env-file=.env scripts/system-token.mjs)

# 1. Create two accounts
curl -X POST localhost:8080/api/v1/accounts -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"code":"CHK001","name":"Main Checking","type":"CHECKING"}'
curl -X POST localhost:8080/api/v1/accounts -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"code":"SAV001","name":"Savings","type":"SAVINGS"}'

# 2. Create a draft transaction
curl -X POST localhost:8080/api/v1/transactions -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"reference":"TXN-001","description":"Move to savings","postedAt":"2026-11-03T10:00:00.000Z"}'

# 3. Add a debit and a credit (use the ids returned above)
curl -X POST localhost:8080/api/v1/transactions/<txn-id>/postings -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"accountId":"<chk-id>","amount":"100.00","direction":"DEBIT"}'
curl -X POST localhost:8080/api/v1/transactions/<txn-id>/postings -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"accountId":"<sav-id>","amount":"100.00","direction":"CREDIT"}'

# 4. Post it
curl -X POST localhost:8080/api/v1/transactions/<txn-id>/post -H "Authorization: Bearer $TOKEN"
```

### Endpoints

| Method | Path                                 | Role           | Purpose                                                                                 |
| ------ | ------------------------------------ | -------------- | --------------------------------------------------------------------------------------- |
| POST   | `/api/v1/accounts`                   | `LEDGER_ADMIN` | Create an account                                                                       |
| GET    | `/api/v1/accounts`                   | `LEDGER_READ`  | List accounts (paged, sortable; filter by `status`, `type`, `code` prefix)              |
| GET    | `/api/v1/accounts/{id}`              | `LEDGER_READ`  | Get an account by id                                                                    |
| GET    | `/api/v1/accounts/code/{code}`       | `LEDGER_READ`  | Get an account by code                                                                  |
| PUT    | `/api/v1/accounts/{id}/archive`      | `LEDGER_ADMIN` | Archive an account                                                                      |
| POST   | `/api/v1/transactions`               | `LEDGER_WRITE` | Create a draft transaction                                                              |
| GET    | `/api/v1/transactions`               | `LEDGER_READ`  | List transactions (paged, sortable; filter by `status`, date range, `reference` prefix) |
| GET    | `/api/v1/transactions/{id}`          | `LEDGER_READ`  | Get a transaction                                                                       |
| POST   | `/api/v1/transactions/{id}/postings` | `LEDGER_WRITE` | Add a posting to a draft transaction                                                    |
| POST   | `/api/v1/transactions/{id}/post`     | `LEDGER_WRITE` | Post a balanced draft transaction                                                       |

All of them need a valid Bearer token. A missing or invalid token returns `401` with error code `AUTH_001`. A valid token without the role in the table returns `403` with error code `AUTH_002`. No role implies another, so a caller that writes and also reads needs both. A request with a bad body from a caller without the role gets `400` first, because the request is validated before the role is checked.

Request and response schemas, and per-endpoint status codes, are in Swagger UI. A [Bruno](https://www.usebruno.com/) collection with ready-made requests and checks is in `settled-api-collection/`. Open that folder with **Open Collection**, fill in the two secret variables of the `local` environment, run the `00 Setup` folder (it gets a token for you), and read the collection's README.

### Paging, sorting and filtering

Both list endpoints take the same paging and sorting parameters.

| Parameter | Meaning                                                  |
| --------- | -------------------------------------------------------- |
| `page`    | 0-based page number, default `0`                         |
| `size`    | page size, default `20`, maximum `100`                   |
| `sort`    | `field[,asc\|desc]`, one field from the allow-list below |

| Resource     | Sortable fields                                | Default sort          | Filters                                                                                      |
| ------------ | ---------------------------------------------- | --------------------- | -------------------------------------------------------------------------------------------- |
| Accounts     | `code`, `name`, `type`, `status`, `createdAt`  | `code` ascending      | `status`, `type`, `code` (prefix)                                                            |
| Transactions | `reference`, `status`, `postedAt`, `createdAt` | `postedAt` descending | `status`, `postedFrom`, `postedTo` (ISO-8601 instants, both inclusive), `reference` (prefix) |

Filters combine with AND. Every sort also orders by `id`, so pages never overlap or skip rows when the sort field has duplicates.

```bash
# the two newest posted transactions
curl -H "Authorization: Bearer $TOKEN" 'localhost:8080/api/v1/transactions?status=POSTED&size=2&sort=postedAt,desc'

# savings accounts whose code starts with SAV, second page of 5
curl -H "Authorization: Bearer $TOKEN" 'localhost:8080/api/v1/accounts?type=SAVINGS&code=SAV&size=5&page=1'
```

A list response adds `paginationInfo` next to `data`:

```json
{
  "status": "SUCCESS",
  "code": 200,
  "timestamp": "2026-11-30T10:00:00.123Z",
  "requestId": "…",
  "data": [
    { "id": "…", "reference": "SEED-010", "status": "POSTED", "…": "…" },
    { "id": "…", "reference": "SEED-009", "status": "POSTED", "…": "…" }
  ],
  "paginationInfo": {
    "totalElements": 10,
    "totalPages": 5,
    "page": 0,
    "pageSize": 2
  }
}
```

A bad value (`size=0`, `size=101`, a field outside the allow-list, `status=BOGUS`, an unparseable date) returns `400` with error code `VAL_003` and the parameter name in `error.field`.

### Response format

Every response uses the same envelope.

```json
{
  "status": "SUCCESS",
  "code": 201,
  "timestamp": "2026-11-03T10:00:00.123Z",
  "requestId": "…",
  "data": {}
}
```

Errors carry a machine-readable `errorCode` and a human-readable `message`; validation errors also list each failing field. This includes authentication and authorization errors: a missing or invalid token returns `401` in the same envelope with `AUTH_001`, and a missing role returns `403` with `AUTH_002`.

```json
{
  "status": "ERROR",
  "code": 409,
  "timestamp": "2026-11-03T10:00:00.123Z",
  "requestId": "…",
  "error": {
    "errorCode": "ACC_003",
    "message": "Account code already exists",
    "details": "…",
    "field": "code"
  }
}
```

Money amounts are sent and returned as JSON strings (`"100.00"`), never numbers, so no client ever rounds them through a float. Timestamps are UTC ISO-8601.

---

### Logging

Both services log one INFO line per request and share one request ID, so a single request can be followed across the gateway and the ledger.

**Request ID.** The `X-Request-ID` header. A valid incoming value (`[A-Za-z0-9-]`, up to 64 characters) is kept, anything else is replaced by a generated UUID. The same ID appears in the response header, the response body's `requestId` and every log line for that request, including `401` and `403` responses. The gateway forwards it to the ledger.

**Format.** The `dev` profile, which Compose sets, prints readable lines: `time LEVEL [requestId] logger - message key="value"`. Any other profile, or none, switches the console to JSON (ECS format), with `requestId` and every key-value as top-level fields for search and dashboards. There is no default profile (see [Configuration and secrets](#configuration-and-secrets)): an environment that sets none gets the base configuration, which logs JSON at INFO.

**What gets logged where.**

| Level | Contents                                                                                                                                                                                                         | Never                                                                                                                                      |
| ----- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------ |
| ERROR | Unexpected failures (`INTERNAL_ERROR`), with a stack trace                                                                                                                                                       |                                                                                                                                            |
| WARN  | `Authentication failed` (`AUTH_001`), `Request rejected` for a missing role (`AUTH_002`), `Ledger call failed` (`GW_001`, `GW_002`). Each carries `errorCode` only                                               |                                                                                                                                            |
| INFO  | `Request completed` (method, route template, status, duration), `Request rejected` (`errorCode`), and lifecycle events with ids only: account created, account archived, transaction created, transaction posted | The raw path or query, request or response bodies, amounts, account codes or names, tokens, the `Authorization` header, exception messages |
| DEBUG | The raw path and query, the detail behind a rejection (field names, the offending parameter, the failure reason), intermediate steps such as `Posting added`, and SQL (`org.hibernate.SQL`)                      | Request bodies, bind values and tokens                                                                                                     |

INFO is for lifecycle and state changes someone may need after the fact. DEBUG is for the steps in between. The audit trail, not the logs, is the record of who did what.

`route` is the route template (`/api/v1/accounts/{id}`) on the ledger, and the route name (`ledger`, `ledger-docs`) on the gateway. A request that matches no route logs `unmatched`.

**Writing a log line.** Use the fluent API and keep values out of the message:

```java
log.atInfo().addKeyValue("accountId", saved.getId()).log("Account created");
```

Log ids and error codes at INFO. Put anything a client typed at DEBUG. Never enable `org.hibernate.orm.jdbc.bind`, because it prints money amounts.

**Changing levels.** Set `logging.level.<logger>` in an `application-*.yaml`, or override one logger at deploy time with an environment variable such as `LOGGING_LEVEL_COM_SETTLED_BACKEND_SERVICES_LEDGERSERVICE=DEBUG`.

**Testing.** `LogCaptor` (a test helper in each service) captures a logger's events so tests can assert the level, the message and the key-values.

---

## Configuration and secrets

### Profiles

There is no default profile. The base `application.yaml` of each service holds all the shared settings and is production-shaped: every environment-specific value is a `${VAR}` with no default, Swagger is off and logs are JSON. A service started without its variables refuses to start and names the one it could not resolve.

| Profile | Set by                                        | What it adds                                                                                     |
| ------- | --------------------------------------------- | ------------------------------------------------------------------------------------------------ |
| none    | any real environment                          | nothing: the base configuration only                                                             |
| `dev`   | Docker Compose (`SPRING_PROFILES_ACTIVE=dev`) | readable logs, DEBUG levels, Swagger, health details, and Flyway `baseline-on-migrate` (backend) |
| `test`  | the backend tests                             | test-only settings from `src/test/resources`                                                     |

A per-cloud file such as `application-gcp.yaml` is added only when a cloud needs values that really differ.

Variables each service needs:

| Service | Variables                                                                                                                           |
| ------- | ----------------------------------------------------------------------------------------------------------------------------------- |
| Backend | `POSTGRES_URL`, `POSTGRES_USERNAME`, `POSTGRES_PASSWORD`, `REDIS_HOST`, `REDIS_PORT`, `KEYCLOAK_ISSUER_URI`, `KEYCLOAK_JWK_SET_URI` |
| Gateway | `LEDGER_URL`                                                                                                                        |

Compose fills these from `.env` (it maps `POSTGRES_USER` to `POSTGRES_USERNAME`). To run a service outside Docker, export them yourself and set `SPRING_PROFILES_ACTIVE=dev` if you want the dev behaviour.

`BaseConfigurationTests` in each service checks that the base file holds these settings and sets no active profile, and `SecurityPropertiesParityTests` checks that the test configuration keeps the same token contract as the base.

### Secrets

- `.env` and `.keys/` are gitignored. Only `.env.example` is committed, and its passwords are sample values for local use.
- No committed config, Compose file or workflow contains a credential. Config reads `${VAR}` with no default, and the CI workflow uses no secrets today.
- GitHub secret scanning with push protection is on for the repository.
- CI runs gitleaks over the full history on every run. If it finds anything, the deploy-stage jobs do not run. The workflow token is read-only (`permissions: contents: read`).

To scan the history yourself:

```bash
docker run --rm -v "$(pwd):/repo" ghcr.io/gitleaks/gitleaks:latest git /repo --log-opts="--all" --redact
```

### Rotating a secret

Rotate first, then clean up. A secret that has been pushed is compromised even after it is removed from history.

- **Postgres password:** change `POSTGRES_PASSWORD` in `.env`. An existing database volume keeps the old password, so also run `ALTER USER` in Postgres, or start clean with `docker compose down -v` in dev.
- **Keycloak admin password:** it is only read the first time Keycloak starts. Change it in the admin console, or start clean with `docker compose down -v` in dev.
- **Gateway client secret and dev user passwords:** generate a new value (`openssl rand -hex 32` for the client secret), update `.env`, then rebuild the realm with `docker compose down -v` and `docker compose up`.
- **Machine client keys:** delete `.keys/`, run `./scripts/gen-dev-keys.sh`, then `docker compose run --rm keycloak-setup`.

### Where secrets will live

GCP Secret Manager is the target for deployed environments. Services already read plain environment variables, so the configuration does not change: the platform supplies the values from Secret Manager at deploy time. A rotation there is a new secret version, a redeploy, and disabling the old version. CI will authenticate to GCP with OIDC (workload identity) instead of a stored key.

## Development

### Backend

```bash
cd settled-backend
mvn test              # unit + integration tests (needs Docker for Testcontainers)
mvn spotless:apply    # format code
mvn verify            # tests, Spotless check, JaCoCo coverage gate (90% line coverage)
```

Integration tests run against a real PostgreSQL container with the real Flyway migrations; there is no in-memory database in the test path. The security tests run a stub key server and sign their own tokens, so they need no Keycloak. `AuthorizationMatrixTests` checks every endpoint against every role and fails if a controller method has no role rule.

### Gateway

```bash
cd settled-gateway
mvn verify            # tests, Spotless check, JaCoCo coverage gate (90% line coverage)
```

The gateway tests start the gateway and a small stub that stands in for the ledger, so they need neither Docker nor Keycloak. They cover pass-through of the auth headers, request IDs, the Swagger routes, unrouted paths returning `404`, and the `503` and `504` errors.

### Frontend

```bash
cd settled-ui
npm ci
npm run dev           # Vite dev server
npm run test:run      # Vitest
npm run lint
npm run format:check
npm run build         # type-check + production build
```

---

## What is not built yet

- The gateway's login, the login page and browser sessions. Until they exist the UI cannot call the API. The gateway today only routes. The design is in [Architecture](#architecture) and ADRs 0012, 0013 and 0014.
- The Keycloak proxy for machine token requests, and sending the UI and the seed through the gateway so the ledger is unreachable except through it.
- Idempotent posting. The `idempotency_keys` table exists, but nothing reads or writes it yet.
- Reversals of posted transactions
- Account balances and per-account ledger views
- Redis. The container is provisioned in Compose, but the backend does not use it yet.
- Cloud deployment. GCP is the target, with secrets in GCP Secret Manager.

---

## License

GNU General Public License v3. See [LICENSE](LICENSE).
