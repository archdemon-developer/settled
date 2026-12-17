# 0006. API contract and error handling

**Status:** Accepted

## Context

For a ledger, a vague error is a dishonest one. Clients need to react to failures programmatically, operators need to trace a single failure, and internal details must never leak to callers.

Lists also have to stay usable as the data grows, so list endpoints need a single, predictable way to page, sort and filter.

## Decision

**One envelope for every response:** `status` (`SUCCESS` or `ERROR`), `code` (the HTTP status), `timestamp`, `requestId`, and either `data` or `error`. Each request has one `requestId`: the caller's `X-Request-ID` if it is valid (`[A-Za-z0-9-]{1,64}`), otherwise a generated UUID. It appears in the response body, the `X-Request-ID` response header and every log line written while the request is handled.

**Errors are structured.** `ErrorCode` is the single source of truth. Each entry has a stable code, a message and an HTTP status:

| Prefix  | Meaning                          |
| ------- | -------------------------------- |
| `ACC_`  | accounts                         |
| `TXN_`  | transactions                     |
| `POST_` | postings and balance             |
| `VAL_`  | validation and malformed input   |
| `IDEM_` | idempotency (reserved)           |
| `AUTH_` | authentication and authorization |

Services throw a typed exception (`SettledException` and its subclasses `ResourceNotFoundException`, `DuplicateResourceException`, `InvalidPostingException`, `InvalidParameterException`), and `GlobalExceptionHandler` turns it into the envelope.

**Handler mapping:**

| Failure                                                                                                      | Result                                                                                             |
| ------------------------------------------------------------------------------------------------------------ | -------------------------------------------------------------------------------------------------- |
| `SettledException`                                                                                           | the status and code from its `ErrorCode`                                                           |
| Bean validation failure                                                                                      | 400, `VAL_001`, with a per-field `violations` list                                                 |
| Unreadable body, such as broken JSON or a bad enum value                                                     | 400, `VAL_002`                                                                                     |
| Bad path or query value, such as a non-UUID id, an invalid `status` or an out-of-range `page` or `size`      | 400, `VAL_003`, with the parameter name in `field`                                                 |
| Missing, invalid or expired bearer token (written by `SecurityErrorResponder`, not `GlobalExceptionHandler`) | 401, `AUTH_001`, generic message; the failure reason appears only in the `WWW-Authenticate` header |
| Authenticated caller without the required role (`AccessDeniedException` from `@PreAuthorize`)                | 403, `AUTH_002`, generic message                                                                   |
| Anything else                                                                                                | 500, `INTERNAL_ERROR`, with no internal message                                                    |

Authentication failures happen in the filter chain before MVC, so `@ControllerAdvice` never sees them, and `SecurityErrorResponder` writes the same envelope for them. Role checks are different: `@PreAuthorize` throws `AccessDeniedException` inside the controller call, so `GlobalExceptionHandler` maps it to 403 `AUTH_002`, with its own handler ahead of the catch-all.

Parser and framework messages are logged on the server and are never returned to the client.

**List endpoints are paginated and filterable.** `GET /accounts` and `GET /transactions` take these query parameters:

| Parameter | Meaning                                                            |
| --------- | ------------------------------------------------------------------ |
| `page`    | 0-based page number, default 0                                     |
| `size`    | page size, default 20, maximum 100                                 |
| `sort`    | `field[,asc\|desc]`, a single field from a per-resource allow-list |

The response keeps the usual envelope and adds `paginationInfo`: `totalElements`, `totalPages`, `page` (0-based) and `pageSize`. The request parameter is `size` and the response field is `pageSize`. Single-resource responses omit `paginationInfo`.

| Resource     | Sortable fields                                | Default sort          | Filters                                                                   |
| ------------ | ---------------------------------------------- | --------------------- | ------------------------------------------------------------------------- |
| accounts     | `code`, `name`, `type`, `status`, `createdAt`  | `code` ascending      | `status`, `type`, `code` (prefix)                                         |
| transactions | `reference`, `status`, `postedAt`, `createdAt` | `postedAt` descending | `status`, `postedFrom`, `postedTo` (both inclusive), `reference` (prefix) |

- Every sort gets an `id` tiebreaker, so page boundaries stay stable when the sort field has duplicates.
- Prefix filters treat `%`, `_` and `\` as literal characters.
- A reversed date range (`postedFrom` after `postedTo`) returns an empty page, not an error.
- A bad `page`, `size` or `sort` value, or an unparseable filter value, returns 400 `VAL_003` with the parameter name in `field`. Messages for `sort` list the allowed fields and do not echo the input.
- Filters are built with JPA `Specification`s. Derived query methods would need one method per filter combination.

## Consequences

- Error codes are part of the public contract. Renaming or renumbering one is a breaking change.
- `requestId` is generated but not yet logged, so a client-reported id cannot yet be matched to a server log line. Correlating the two is a follow-up.
- Some codes are defined but unused today (for example `ACC_004`, `POST_002` and `IDEM_001`) and should be removed or put to use.
- Pagination is offset-based and runs a count query per request. That is fine at this size. Very deep pages or very large tables would call for keyset pagination.
- Prefix filters only: there is no "contains" search. Transactions have an index for it (`idx_transactions_reference_prefix`, V5, `varchar_pattern_ops`). On 200k rows it took a reference-prefix query from 5.6 ms (sequential scan) to 0.05 ms.
- Default list, status filter and date range queries are served by the existing `posted_at` index with an incremental sort on `id`, so no composite index was needed.
- Clients that read `data` as the whole list now get at most 20 items until the UI adds paging.
