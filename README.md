# Settled

A double-entry ledger as a service. Settled records transactions against accounts that already exist, keeps every transaction balanced (total debits equal total credits), and never deletes history.

**Status:** P0 (local development foundation) is complete. P1 (securing the ledger) has started: the authentication design is in [Architecture](#architecture), but none of it is built yet. Idempotent posting, reversals and everything after that are also ahead; see [What is not built yet](#what-is-not-built-yet).

---

## Stack

| Layer               | Technology                                                           |
| ------------------- | -------------------------------------------------------------------- |
| Backend             | Java 25, Spring Boot 4.1, Spring Data JPA, Flyway, springdoc-openapi |
| Database            | PostgreSQL (UUID primary keys, `NUMERIC(19,4)` money, `TIMESTAMPTZ`) |
| Frontend            | Vue 3.5, TypeScript 6.0, Vite 8, Pinia, Vue Router, Tailwind CSS 4   |
| Tests               | JUnit 5, Mockito, Testcontainers (PostgreSQL), Vitest                |
| Tooling             | Maven, Spotless (Palantir Java Format), JaCoCo, ESLint, Prettier     |
| Local orchestration | Docker Compose                                                       |

---

## Project structure

```
settled/
├── settled-backend/     Spring Boot service (controllers, services, repositories, Flyway migrations)
├── settled-ui/          Vue 3 single-page app, served by nginx in Docker
├── bruno/               Bruno API collection for trying the endpoints
├── scripts/             Development helpers (seed-dev-data.mjs)
├── docker-compose.yaml  Local stack: postgres, redis, backend, seed, frontend
├── .github/             CI workflow and issue/PR templates
├── LICENSE
└── README.md
```

---

## Architecture

Decisions behind this section are recorded in [docs/adr](docs/adr/README.md).

### Today (P0)

```mermaid
flowchart LR
  B["Browser"] --> N["nginx :3000<br/>serves the UI, proxies /api/"]
  N --> L["Ledger API :8080<br/>Spring Boot"]
  L --> P[("PostgreSQL")]
```

There is no authentication. Anyone who can reach the backend can call the API.

### Planned (P1): auth behind a single gateway

Designed, not built. See [ADR 0012](docs/adr/0012-authentication-and-authorization.md) (tokens and roles), [ADR 0013](docs/adr/0013-edge-gateway-and-browser-sessions.md) (gateway and browser sessions) and [ADR 0014](docs/adr/0014-token-design.md) (token settings).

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
| 2   | A machine caller sends its Bearer token to the gateway. The gateway passes it through.        |
| 3   | A machine caller gets its token from Keycloak with a signed JWT. There is no shared secret.   |
| 4   | The proxy exposes `/realms/settled` only. The admin console and management port stay private. |
| 5   | The gateway signs users in via a `LoginProvider` adapter and keeps their tokens server-side.  |
| 6   | The gateway relays the Bearer token to the ledger.                                            |
| 7   | The ledger fetches Keycloak's public keys to verify token signatures.                         |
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
- **The gateway is the only way in** for every caller, human or machine. It holds no domain logic: routing, login and session only. Today it has one route, to the ledger. Extracted services later add routes.
- **The ledger always validates the token itself**, whoever sent it. The gateway is never the only check.
- **The token contract is what ties the pieces together.** Any issuer must provide `iss`, an `aud` the ledger is configured to accept (`settled-api` on Keycloak), a stable `sub`, and a role claim yielding `LEDGER_*` authorities. There are three roles, `LEDGER_READ`, `LEDGER_WRITE` and `LEDGER_ADMIN`, and none implies another. Keycloak access tokens last 10 minutes.
- **The issuer is swappable.** The same configuration keys are used in every profile and only the values change: `application-dev.yaml` holds the Keycloak values, and `application-gcp.yaml` is a keys-only placeholder. Moving human login to Google Identity Platform means a configuration change plus its `LoginProvider` adapter. Machine login would need a different mechanism, so the GCP issuer is not decided.
- **Direct access is closed.** The ledger is not reachable except through the gateway, enforced by network configuration.

---

## Quick start

### Prerequisites

- Docker with Docker Compose v2 (`docker compose`, with a space)
- Only if you run things outside Docker: Java 25, Maven 3.9+, Node.js 26

### 1. Create a `.env` file at the repository root

Compose reads these variables:

```bash
#Postgres
POSTGRES_DB=settled
POSTGRES_USER=postgres
POSTGRES_PASSWORD=change-me
POSTGRES_URL=jdbc:postgresql://postgres:5432/settled

#Redis
REDIS_HOST=redis
REDIS_PORT=6379

#Keycloak configs
KEYCLOAK_ADMIN_USER=admin
KEYCLOAK_ADMIN_PASSWORD=change-me
KEYCLOAK_HOSTNAME=http://localhost:8180
KEYCLOAK_ISSUER_URI=http://localhost:8180/realms/settled
KEYCLOAK_JWK_SET_URI=http://localhost:8180/realms/settled/protocol/openid-connect/certs
KEYCLOAK_GATEWAY_CLIENT_SECRET=<64 hex characters, see below>

#keycloak secrets
SETTLED_ADMIN_PASSWORD=change-me
SETTLED_WRITER_PASSWORD=change-me
SETTLED_READER_PASSWORD=change-me
```

Generate the gateway client secret once with `openssl rand -hex 32` and paste the result as the value. `.env` is not a shell script, so do not write `$(openssl ...)` in it: Compose and Node read it as plain text, and Bash would produce a different value each time. Every secret and password comes from this file; nothing is hardcoded and the setup refuses to start without them.

Do not `source .env` in the terminal you run `docker compose` from. Variables exported in your shell override `.env` in Compose, so a stale value can survive after you fix the file.

The Postgres healthcheck in `docker-compose.yaml` is hard-coded to user `postgres` and database `settled`, so keep those two values as shown or the backend will never start.

### 2. Generate the machine client's keys

```bash
./scripts/gen-dev-keys.sh
```

This creates a key pair in `.keys/` (gitignored). The private key signs the `settled-system` client's login; Keycloak only ever receives the public certificate. The script skips keys that already exist, so rerunning it is safe.

### 3. Start the stack

```bash
docker compose up --build
```

| Service     | URL                                   |
| ----------- | ------------------------------------- |
| Frontend    | http://localhost:3000                 |
| Backend API | http://localhost:8080/api/v1          |
| Swagger UI  | http://localhost:8080/swagger-ui.html |
| Health      | http://localhost:8080/actuator/health |
| PostgreSQL  | localhost:5432                        |

The frontend's nginx proxies `/api/` to the backend, so the browser only talks to port 3000.

Flyway applies the migrations in `settled-backend/src/main/resources/db/migration` on startup. To wipe the database and start clean:

```bash
docker compose down -v
```

### 4. Dummy data

A one-shot `seed` container starts once the backend is healthy, loads some dummy data through the public API (8 accounts of every type, 12 transactions: 10 posted, 2 drafts) and exits. It is safe to re-run, because anything that already exists is skipped. You can also run it by hand against a running stack:

```bash
node scripts/seed-dev-data.mjs
```

This is for local development only.

---

## Keycloak and tokens

`docker compose up -d` starts Keycloak, then a one-shot `keycloak-setup` container builds the `settled` realm (roles, clients, dev users). Only after that does `seed` load the dummy data. The realm lives in the script, not in a volume, so `docker compose down -v` is safe: the next `up` rebuilds it.

Dev users are `admin`, `writer` and `reader`, with the passwords from your `.env`.

Get a machine token and call the API:

```bash
TOKEN=$(node --env-file=.env scripts/system-token.mjs)
curl -H "Authorization: Bearer $TOKEN" localhost:8080/api/v1/accounts
```

The token comes from the `settled-system` client, which logs in by signing a request with the private key in `.keys/`. It has `LEDGER_READ` and `LEDGER_WRITE`, and lasts 10 minutes.

Keycloak gotchas:

- The ledger checks the issuer by its public name (`localhost:8180`) but fetches the signing keys from inside Docker (`keycloak:8080`). That is why the issuer and JWK URIs differ.
- Keycloak's port is published on `127.0.0.1` only.
- If the API returns 401 with no `error="invalid_token"` in the `WWW-Authenticate` header, the backend probably cannot reach the key endpoint.

## How a transaction works

A transaction is built up in steps, the way accounting systems do it, and is locked once posted.

1. **Create** a transaction. It starts in `DRAFT`.
2. **Add postings** one at a time. Each posting is a `DEBIT` or `CREDIT` of an amount against an account.
3. **Post** the transaction. This succeeds only if it is in `DRAFT`, has at least one posting, and total debits equal total credits. A posted transaction can no longer take postings.

Nothing is deleted. Statuses are `DRAFT`, `POSTED` and `REVERSED`.

```bash
# 1. Create two accounts
curl -X POST localhost:8080/api/v1/accounts -H 'Content-Type: application/json' \
  -d '{"code":"CHK001","name":"Main Checking","type":"CHECKING"}'
curl -X POST localhost:8080/api/v1/accounts -H 'Content-Type: application/json' \
  -d '{"code":"SAV001","name":"Savings","type":"SAVINGS"}'

# 2. Create a draft transaction
curl -X POST localhost:8080/api/v1/transactions -H 'Content-Type: application/json' \
  -d '{"reference":"TXN-001","description":"Move to savings","postedAt":"2026-11-03T10:00:00.000Z"}'

# 3. Add a debit and a credit (use the ids returned above)
curl -X POST localhost:8080/api/v1/transactions/<txn-id>/postings -H 'Content-Type: application/json' \
  -d '{"accountId":"<chk-id>","amount":"100.00","direction":"DEBIT"}'
curl -X POST localhost:8080/api/v1/transactions/<txn-id>/postings -H 'Content-Type: application/json' \
  -d '{"accountId":"<sav-id>","amount":"100.00","direction":"CREDIT"}'

# 4. Post it
curl -X POST localhost:8080/api/v1/transactions/<txn-id>/post
```

### Endpoints

| Method | Path                                 | Purpose                                                                                 |
| ------ | ------------------------------------ | --------------------------------------------------------------------------------------- |
| POST   | `/api/v1/accounts`                   | Create an account                                                                       |
| GET    | `/api/v1/accounts`                   | List accounts (paged, sortable; filter by `status`, `type`, `code` prefix)              |
| GET    | `/api/v1/accounts/{id}`              | Get an account by id                                                                    |
| GET    | `/api/v1/accounts/code/{code}`       | Get an account by code                                                                  |
| PUT    | `/api/v1/accounts/{id}/archive`      | Archive an account                                                                      |
| POST   | `/api/v1/transactions`               | Create a draft transaction                                                              |
| GET    | `/api/v1/transactions`               | List transactions (paged, sortable; filter by `status`, date range, `reference` prefix) |
| GET    | `/api/v1/transactions/{id}`          | Get a transaction                                                                       |
| POST   | `/api/v1/transactions/{id}/postings` | Add a posting to a draft transaction                                                    |
| POST   | `/api/v1/transactions/{id}/post`     | Post a balanced draft transaction                                                       |

Request and response schemas, and per-endpoint status codes, are in Swagger UI. A [Bruno](https://www.usebruno.com/) collection with ready-made requests and checks is in `bruno/`; open that folder with **Open Collection** and read its README.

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
curl 'localhost:8080/api/v1/transactions?status=POSTED&size=2&sort=postedAt,desc'

# savings accounts whose code starts with SAV, second page of 5
curl 'localhost:8080/api/v1/accounts?type=SAVINGS&code=SAV&size=5&page=1'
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

Errors carry a machine-readable `errorCode` and a human-readable `message`; validation errors also list each failing field.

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

## Development

### Backend

```bash
cd settled-backend
mvn test              # unit + integration tests (needs Docker for Testcontainers)
mvn spotless:apply    # format code
mvn verify            # tests, Spotless check, JaCoCo coverage gate (90% line coverage)
```

Integration tests run against a real PostgreSQL container with the real Flyway migrations; there is no in-memory database in the test path.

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

- Authentication and authorization, including the gateway and the Keycloak setup. The design is in [Architecture](#architecture) and ADRs 0012, 0013 and 0014.
- Idempotent posting. The `idempotency_keys` table exists, but nothing reads or writes it yet.
- Reversals of posted transactions
- Account balances and per-account ledger views
- Redis. The container is provisioned in Compose, but the backend does not use it yet.
- Cloud deployment. GCP is the target.

---

## License

GNU General Public License v3. See [LICENSE](LICENSE).
