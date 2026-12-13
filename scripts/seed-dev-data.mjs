#!/usr/bin/env node
// Seeds development data through the public API, so every rule (balance, lifecycle,
// validation) is enforced exactly as for a real client.
//
//   node --env-file=.env scripts/seed-dev-data.mjs         # against http://localhost:8080
//   BASE_URL=http://localhost:3000 node --env-file=.env scripts/seed-dev-data.mjs
//
// The API requires a token, so the script signs in as the settled-seed machine client
// (private_key_jwt, see scripts/system-token.mjs) before it sends anything.
//
// Safe to re-run: accounts are matched by code and transactions by reference, and
// anything that already exists is skipped.
//
// Waits (up to 2 minutes) for the backend to report UP first, so it can be started
// at the same time as the stack, for example as a one-shot Docker Compose service.

import { fetchSystemToken } from "./system-token.mjs";

const BASE = process.env.BASE_URL ?? "http://localhost:8080";
const KEYCLOAK = process.env.KEYCLOAK_BASE_URL ?? "http://localhost:8180";
const ISSUER = process.env.KEYCLOAK_ISSUER_URI;
const KEY_FILE =
  process.env.SETTLED_SYSTEM_KEY_FILE ?? ".keys/settled-system.key";
const DAY = 86_400_000;

let token;

const ACCOUNTS = [
  { code: "CHK-1001", name: "Everyday Checking", type: "CHECKING" },
  { code: "CHK-1002", name: "Joint Checking", type: "CHECKING" },
  { code: "SAV-2001", name: "Emergency Savings", type: "SAVINGS" },
  { code: "MMK-3001", name: "Money Market", type: "MONEY_MARKET" },
  { code: "CDP-4001", name: "12-Month CD", type: "CERTIFICATE_OF_DEPOSIT" },
  { code: "CCD-5001", name: "Rewards Credit Card", type: "CREDIT_CARD" },
  { code: "LON-6001", name: "Car Loan", type: "LOAN" },
  {
    code: "SAV-9001",
    name: "Old Savings (closed)",
    type: "SAVINGS",
    archive: true,
  },
];

// debit and credit are account codes. post: false leaves the transaction as a DRAFT.
const TRANSACTIONS = [
  {
    ref: "SEED-001",
    daysAgo: 120,
    desc: "Fund emergency savings",
    amount: "5000.00",
    debit: "SAV-2001",
    credit: "CHK-1001",
  },
  {
    ref: "SEED-002",
    daysAgo: 100,
    desc: "Open money market",
    amount: "2500.00",
    debit: "MMK-3001",
    credit: "SAV-2001",
  },
  {
    ref: "SEED-003",
    daysAgo: 90,
    desc: "Buy 12-month CD",
    amount: "1000.00",
    debit: "CDP-4001",
    credit: "SAV-2001",
  },
  {
    ref: "SEED-004",
    daysAgo: 75,
    desc: "Credit card payment",
    amount: "420.75",
    debit: "CCD-5001",
    credit: "CHK-1001",
  },
  {
    ref: "SEED-005",
    daysAgo: 60,
    desc: "Car loan payment",
    amount: "355.20",
    debit: "LON-6001",
    credit: "CHK-1001",
  },
  {
    ref: "SEED-006",
    daysAgo: 45,
    desc: "Move money to joint checking",
    amount: "800.00",
    debit: "CHK-1002",
    credit: "CHK-1001",
  },
  {
    ref: "SEED-007",
    daysAgo: 30,
    desc: "Credit card payment",
    amount: "389.10",
    debit: "CCD-5001",
    credit: "CHK-1001",
  },
  {
    ref: "SEED-008",
    daysAgo: 30,
    desc: "Car loan payment",
    amount: "355.20",
    debit: "LON-6001",
    credit: "CHK-1001",
  },
  {
    ref: "SEED-009",
    daysAgo: 14,
    desc: "Savings top-up",
    amount: "250.00",
    debit: "SAV-2001",
    credit: "CHK-1001",
  },
  {
    ref: "SEED-010",
    daysAgo: 7,
    desc: "Joint checking top-up",
    amount: "150.00",
    debit: "CHK-1002",
    credit: "CHK-1001",
  },
  // balanced but never posted: still a DRAFT
  {
    ref: "SEED-011",
    daysAgo: 3,
    desc: "Credit card payment (not posted yet)",
    amount: "512.40",
    debit: "CCD-5001",
    credit: "CHK-1001",
    post: false,
  },
  // one-sided draft: posting it would be rejected (POST_001)
  {
    ref: "SEED-012",
    daysAgo: 1,
    desc: "Unbalanced draft",
    amount: "75.00",
    debit: "SAV-2001",
    post: false,
  },
];

async function api(method, path, body) {
  const res = await fetch(BASE + path, {
    method,
    headers: {
      "Content-Type": "application/json",
      Accept: "application/json",
      Authorization: `Bearer ${token}`,
    },
    body: body ? JSON.stringify(body) : undefined,
  });
  const json = await res.json().catch(() => ({}));
  if (!res.ok) {
    throw new Error(
      `${method} ${path} -> ${res.status} ${JSON.stringify(json.error ?? json)}`,
    );
  }
  return json;
}

async function waitForBackend(timeoutMs = 120_000) {
  const deadline = Date.now() + timeoutMs;
  process.stdout.write(`Waiting for ${BASE}/actuator/health `);
  while (Date.now() < deadline) {
    try {
      const res = await fetch(`${BASE}/actuator/health`);
      if (res.ok && (await res.json()).status === "UP") {
        console.log("UP");
        return;
      }
    } catch {
      // not reachable yet
    }
    process.stdout.write(".");
    await new Promise((r) => setTimeout(r, 2000));
  }
  throw new Error(`backend not UP after ${timeoutMs / 1000}s`);
}

async function signIn() {
  if (!ISSUER) {
    throw new Error("KEYCLOAK_ISSUER_URI is not set (add it to .env)");
  }
  token = await fetchSystemToken({
    tokenUrl: `${KEYCLOAK}/realms/settled/protocol/openid-connect/token`,
    issuer: ISSUER,
    keyFile: KEY_FILE,
    clientId: "settled-seed",
  });
  console.log("Signed in as settled-seed");
}

async function seedAccounts() {
  const existing = new Map(
    (await api("GET", "/api/v1/accounts?size=100")).data.map((a) => [
      a.code,
      a,
    ]),
  );
  const ids = new Map();
  for (const spec of ACCOUNTS) {
    let account = existing.get(spec.code);
    if (account) {
      console.log(`  exists   ${spec.code}`);
    } else {
      account = (
        await api("POST", "/api/v1/accounts", {
          code: spec.code,
          name: spec.name,
          type: spec.type,
        })
      ).data;
      console.log(`  created  ${spec.code}  ${spec.name}`);
    }
    if (spec.archive && account.status !== "ARCHIVED") {
      await api("PUT", `/api/v1/accounts/${account.id}/archive`);
      console.log(`  archived ${spec.code}`);
    }
    ids.set(spec.code, account.id);
  }
  return ids;
}

async function seedTransactions(accountIds) {
  const existing = new Set(
    (
      await api("GET", "/api/v1/transactions?reference=SEED-&size=100")
    ).data.map((t) => t.reference),
  );
  for (const t of TRANSACTIONS) {
    if (existing.has(t.ref)) {
      console.log(`  exists   ${t.ref}`);
      continue;
    }
    const postedAt = new Date(Date.now() - t.daysAgo * DAY).toISOString();
    const txn = (
      await api("POST", "/api/v1/transactions", {
        reference: t.ref,
        description: t.desc,
        postedAt,
      })
    ).data;
    await api("POST", `/api/v1/transactions/${txn.id}/postings`, {
      accountId: accountIds.get(t.debit),
      amount: t.amount,
      direction: "DEBIT",
    });
    if (t.credit) {
      await api("POST", `/api/v1/transactions/${txn.id}/postings`, {
        accountId: accountIds.get(t.credit),
        amount: t.amount,
        direction: "CREDIT",
      });
    }
    if (t.post !== false) {
      await api("POST", `/api/v1/transactions/${txn.id}/post`);
    }
    console.log(
      `  created  ${t.ref}  ${t.post === false ? "DRAFT " : "POSTED"}  ${t.desc}`,
    );
  }
}

await waitForBackend();
await signIn();
console.log(`Seeding ${BASE}`);
console.log("Accounts");
const accountIds = await seedAccounts();
console.log("Transactions");
await seedTransactions(accountIds);
console.log("Done.");
