# Settled Bruno collection

Open in Bruno: **Open Collection** and pick this folder. Select the `local` environment (top right).

| Environment | baseUrl |
|---|---|
| `local` | http://localhost:8080 (backend direct) |
| `via-ui-proxy` | http://localhost:3000 (through the UI's nginx proxy) |

Both environments carry starting values for the seeded data: `seedCheckingCode`,
`seedSavingsCode`, `seedArchivedCode`, `seedPostedRef`, `seedDraftRef`, `seedUnbalancedRef`.

## Start here

1. Start the stack. The compose `seed` service loads the dummy data
   (or run `node scripts/seed-dev-data.mjs` yourself).
2. Run the `00 Setup` folder with the Runner. It looks up the real ids of the seeded
   rows and stores them as variables. Once per Bruno session is enough.

| Variable | Set by `00 Setup` | Meaning |
|---|---|---|
| `accountId` | yes | seeded checking account (CHK-1001) |
| `savingsAccountId` | yes | seeded savings account (SAV-2001) |
| `archivedAccountId` | yes | seeded archived account (SAV-9001) |
| `txnId` | yes | seeded POSTED transaction (SEED-001) |
| `draftTxnId` | yes | seeded balanced DRAFT (SEED-011) |
| `unbalancedTxnId` | yes | seeded one-sided DRAFT (SEED-012) |
| `scratchAccountId` | no, `Create Account` | throwaway account made by this collection |
| `scratchTxnId` | no, `Create Transaction` | throwaway transaction made by this collection |

Requests that change data (archive, add posting, post) only use the `scratch*` ids, so
they can never alter the seeded data. If a variable is missing, the request stops with a
message saying which request to run first.

## Folders

| Folder | What it does |
|---|---|
| `00 Setup` | Health check, then load the seeded ids |
| `01 Accounts` | Create, get, list (paginated and filtered), archive |
| `02 Transactions` | Create, get, list (paginated and filtered), add posting, post, and post the unbalanced seed draft (expects POST_001) |
| `03 Happy Path Flow` | Two accounts, a balanced transaction, post it, find it in the list, post again (409). Self-contained, run it with the Runner |
| `04 Validation Errors` | Bad paging, sort, filters, ids and JSON. Each request asserts the exact error code and field |

Every request has tests. Run a whole folder with the Runner to see pass or fail.
