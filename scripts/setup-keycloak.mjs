#!/usr/bin/env node
// Sets up the local Keycloak realm through the Admin REST API, following ADR 0012 and ADR 0014.
//
//   node --env-file=.env scripts/setup-keycloak.mjs
//   KEYCLOAK_BASE_URL=http://localhost:8180 node --env-file=.env scripts/setup-keycloak.mjs
//
// Safe to re-run: everything is created if missing and brought back to the values below if it
// already exists. Secrets and passwords come only from the environment (.env), never from this file.
// The machine clients' public certificate comes from SETTLED_SYSTEM_CERT_FILE (see
// scripts/gen-dev-keys.sh); its private key is never read here.
//
// Waits (up to 2 minutes) for Keycloak to answer first, so it can be started together with the
// stack, for example as a one-shot Docker Compose service.

import { readFileSync } from "node:fs";

const BASE = process.env.KEYCLOAK_BASE_URL ?? "http://localhost:8180";
const REALM = "settled";

function required(name) {
  const value = process.env[name];
  if (!value) {
    throw new Error(`${name} is not set (add it to .env)`);
  }
  return value;
}

const ADMIN_USER = required("KEYCLOAK_ADMIN_USER");
const ADMIN_PASSWORD = required("KEYCLOAK_ADMIN_PASSWORD");
const GATEWAY_SECRET = required("KEYCLOAK_GATEWAY_CLIENT_SECRET");
const SYSTEM_CERT_FILE =
  process.env.SETTLED_SYSTEM_CERT_FILE ?? ".keys/settled-system.crt";

const ROLES = [
  {
    name: "LEDGER_READ",
    description: "Read accounts, transactions and postings. No changes.",
  },
  {
    name: "LEDGER_WRITE",
    description:
      "Create transactions, add postings and post them. Does not include read access, so grant both.",
  },
  {
    name: "LEDGER_ADMIN",
    description:
      "Create and archive accounts, reverse transactions and read the audit log. Does not include read or write access.",
  },
];

const USERS = [
  {
    username: "admin",
    firstName: "Settled",
    lastName: "Admin",
    password: required("SETTLED_ADMIN_PASSWORD"),
    roles: ["LEDGER_READ", "LEDGER_WRITE", "LEDGER_ADMIN"],
  },
  {
    username: "writer",
    firstName: "Settled",
    lastName: "Writer",
    password: required("SETTLED_WRITER_PASSWORD"),
    roles: ["LEDGER_READ", "LEDGER_WRITE"],
  },
  {
    username: "reader",
    firstName: "Settled",
    lastName: "Reader",
    password: required("SETTLED_READER_PASSWORD"),
    roles: ["LEDGER_READ"],
  },
];

const MACHINE_CLIENTS = [
  {
    clientId: "settled-system",
    name: "Settled System",
    description:
      "Machine client. Authenticates with a signed JWT (private_key_jwt, RS256). Holds only the roles it needs.",
    roles: ["LEDGER_READ", "LEDGER_WRITE"],
  },
  {
    clientId: "settled-seed",
    name: "Settled Seed",
    description:
      "Development only. Loads dummy data through the API, which needs to create accounts. Do not create this client in production.",
    roles: ["LEDGER_READ", "LEDGER_WRITE", "LEDGER_ADMIN"],
  },
];

const REALM_SETTINGS = {
  realm: REALM,
  enabled: true,
  accessTokenLifespan: 600,
  ssoSessionIdleTimeout: 1800,
  ssoSessionMaxLifespan: 28800,
  revokeRefreshToken: true,
  refreshTokenMaxReuse: 0,
};

const AUDIENCE_SCOPE = "settled-api";
const REMOVED_CLIENT_SCOPES = ["email", "profile"];

let accessToken;

async function waitForKeycloak(timeoutMs = 120_000) {
  const deadline = Date.now() + timeoutMs;
  process.stdout.write(`Waiting for ${BASE} `);
  while (Date.now() < deadline) {
    try {
      const res = await fetch(`${BASE}/realms/master`);
      if (res.ok) {
        console.log("UP");
        return;
      }
    } catch {
      // not reachable yet
    }
    process.stdout.write(".");
    await new Promise((r) => setTimeout(r, 2000));
  }
  throw new Error(`keycloak not up after ${timeoutMs / 1000}s`);
}

async function adminLogin() {
  const res = await fetch(
    `${BASE}/realms/master/protocol/openid-connect/token`,
    {
      method: "POST",
      headers: { "Content-Type": "application/x-www-form-urlencoded" },
      body: new URLSearchParams({
        grant_type: "password",
        client_id: "admin-cli",
        username: ADMIN_USER,
        password: ADMIN_PASSWORD,
      }),
    },
  );
  if (!res.ok) {
    throw new Error(`admin login failed: ${res.status} ${await res.text()}`);
  }
  accessToken = (await res.json()).access_token;
}

async function kc(method, path, body, tolerated = []) {
  const res = await fetch(`${BASE}/admin/realms${path}`, {
    method,
    headers: {
      Authorization: `Bearer ${accessToken}`,
      ...(body !== undefined && { "Content-Type": "application/json" }),
    },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  if (!res.ok && !tolerated.includes(res.status)) {
    throw new Error(`${method} ${path} -> ${res.status} ${await res.text()}`);
  }
  return res;
}

async function getJson(path) {
  return (await kc("GET", path)).json();
}

async function setupRealm() {
  const exists = (await kc("GET", `/${REALM}`, undefined, [404])).ok;
  if (exists) {
    await kc("PUT", `/${REALM}`, REALM_SETTINGS);
    console.log(`  updated  realm ${REALM}`);
  } else {
    await kc("POST", "", REALM_SETTINGS);
    console.log(`  created  realm ${REALM}`);
  }
}

async function setupRoles() {
  const reps = new Map();
  for (const role of ROLES) {
    const res = await kc("POST", `/${REALM}/roles`, role, [409]);
    if (res.status === 409) {
      await kc("PUT", `/${REALM}/roles/${role.name}`, role);
    }
    console.log(
      `  ${res.status === 409 ? "updated " : "created "} ${role.name}`,
    );
    reps.set(role.name, await getJson(`/${REALM}/roles/${role.name}`));
  }

  const defaultRole = `/${REALM}/roles/default-roles-${REALM}`;
  const composites = await getJson(`${defaultRole}/composites`);
  const offline = composites.find((r) => r.name === "offline_access");
  if (offline) {
    await kc("DELETE", `${defaultRole}/composites`, [offline]);
    console.log("  removed  offline_access from default roles");
  }
  return reps;
}

async function setupAudienceScope() {
  const find = async () =>
    (await getJson(`/${REALM}/client-scopes`)).find(
      (s) => s.name === AUDIENCE_SCOPE,
    );

  let scope = await find();
  if (!scope) {
    await kc("POST", `/${REALM}/client-scopes`, {
      name: AUDIENCE_SCOPE,
      protocol: "openid-connect",
      attributes: {
        "include.in.token.scope": "false",
        "display.on.consent.screen": "false",
      },
    });
    scope = await find();
    console.log(`  created  client scope ${AUDIENCE_SCOPE}`);
  }

  const mappers = await getJson(
    `/${REALM}/client-scopes/${scope.id}/protocol-mappers/models`,
  );
  if (!mappers.some((m) => m.name === "settled-api-audience")) {
    await kc(
      "POST",
      `/${REALM}/client-scopes/${scope.id}/protocol-mappers/models`,
      {
        name: "settled-api-audience",
        protocol: "openid-connect",
        protocolMapper: "oidc-audience-mapper",
        config: {
          "included.custom.audience": AUDIENCE_SCOPE,
          "id.token.claim": "false",
          "access.token.claim": "true",
          "introspection.token.claim": "true",
          "lightweight.claim": "false",
        },
      },
    );
    console.log("  created  audience mapper settled-api-audience");
  }
  return scope;
}

async function findClient(clientId) {
  return (await getJson(`/${REALM}/clients?clientId=${clientId}`))[0];
}

async function upsertClient(rep, existing) {
  if (existing) {
    await kc("PUT", `/${REALM}/clients/${existing.id}`, rep);
    console.log(`  updated  client ${rep.clientId}`);
    return existing.id;
  }
  await kc("POST", `/${REALM}/clients`, rep);
  console.log(`  created  client ${rep.clientId}`);
  return (await findClient(rep.clientId)).id;
}

async function reconcileScopes(id, audienceScope) {
  const scopes = await getJson(`/${REALM}/clients/${id}/default-client-scopes`);
  for (const scope of scopes.filter((s) =>
    REMOVED_CLIENT_SCOPES.includes(s.name),
  )) {
    await kc(
      "DELETE",
      `/${REALM}/clients/${id}/default-client-scopes/${scope.id}`,
    );
    console.log(`  removed  default scope ${scope.name}`);
  }
  if (!scopes.some((s) => s.name === AUDIENCE_SCOPE)) {
    await kc(
      "PUT",
      `/${REALM}/clients/${id}/default-client-scopes/${audienceScope.id}`,
    );
    console.log(`  added    default scope ${AUDIENCE_SCOPE}`);
  }
}

async function setupGatewayClient(audienceScope) {
  const rep = {
    clientId: "settled-gateway",
    name: "Settled Gateway",
    description:
      "Confidential client used by settled-gateway to sign users in. The only client with direct access grants.",
    protocol: "openid-connect",
    enabled: true,
    publicClient: false,
    clientAuthenticatorType: "client-secret",
    secret: GATEWAY_SECRET,
    standardFlowEnabled: false,
    implicitFlowEnabled: false,
    directAccessGrantsEnabled: true,
    serviceAccountsEnabled: false,
  };

  let existing = await findClient(rep.clientId);
  if (existing) {
    const current = await getJson(
      `/${REALM}/clients/${existing.id}/client-secret`,
    );
    if (current.value !== GATEWAY_SECRET) {
      await kc("DELETE", `/${REALM}/clients/${existing.id}`);
      console.log(
        `  deleted  client ${rep.clientId} (secret differs from .env)`,
      );
      existing = undefined;
    }
  }

  const id = await upsertClient(rep, existing);
  await reconcileScopes(id, audienceScope);
}

function certificateBody(file) {
  return readFileSync(file, "utf8")
    .replace(/-----(BEGIN|END) CERTIFICATE-----/g, "")
    .replace(/\s+/g, "");
}

async function setupMachineClient(spec, audienceScope, roleReps) {
  const rep = {
    clientId: spec.clientId,
    name: spec.name,
    description: spec.description,
    protocol: "openid-connect",
    enabled: true,
    publicClient: false,
    clientAuthenticatorType: "client-jwt",
    standardFlowEnabled: false,
    implicitFlowEnabled: false,
    directAccessGrantsEnabled: false,
    serviceAccountsEnabled: true,
    attributes: {
      "use.jwks.url": "false",
      "jwt.credential.certificate": certificateBody(SYSTEM_CERT_FILE),
      "token.endpoint.auth.signing.alg": "RS256",
    },
  };

  const id = await upsertClient(rep, await findClient(rep.clientId));
  await reconcileScopes(id, audienceScope);

  const serviceAccount = await getJson(
    `/${REALM}/clients/${id}/service-account-user`,
  );
  await kc(
    "POST",
    `/${REALM}/users/${serviceAccount.id}/role-mappings/realm`,
    spec.roles.map((name) => roleReps.get(name)),
  );
  console.log(`  roles    ${rep.clientId}: ${spec.roles.join(", ")}`);
}

async function closeBuiltInClients() {
  const adminCli = await findClient("admin-cli");
  if (adminCli?.directAccessGrantsEnabled) {
    await kc("PUT", `/${REALM}/clients/${adminCli.id}`, {
      ...adminCli,
      directAccessGrantsEnabled: false,
    });
    console.log("  closed   direct access grants on admin-cli");
  }
}

async function setupUsers(roleReps) {
  for (const spec of USERS) {
    const find = async () =>
      (
        await getJson(`/${REALM}/users?username=${spec.username}&exact=true`)
      )[0];

    let user = await find();
    if (user) {
      await kc("PUT", `/${REALM}/users/${user.id}/reset-password`, {
        type: "password",
        value: spec.password,
        temporary: false,
      });
      console.log(`  exists   ${spec.username} (password reset from .env)`);
    } else {
      await kc("POST", `/${REALM}/users`, {
        username: spec.username,
        email: `${spec.username}@settled.local`,
        emailVerified: true,
        firstName: spec.firstName,
        lastName: spec.lastName,
        enabled: true,
        credentials: [
          { type: "password", value: spec.password, temporary: false },
        ],
      });
      user = await find();
      console.log(`  created  ${spec.username}`);
    }

    await kc(
      "POST",
      `/${REALM}/users/${user.id}/role-mappings/realm`,
      spec.roles.map((name) => roleReps.get(name)),
    );
    console.log(`  roles    ${spec.username}: ${spec.roles.join(", ")}`);
  }
}

await waitForKeycloak();
await adminLogin();
console.log(`Setting up realm ${REALM} on ${BASE}`);
console.log("Realm");
await setupRealm();
console.log("Roles");
const roleReps = await setupRoles();
console.log("Audience scope");
const audienceScope = await setupAudienceScope();
console.log("Clients");
await setupGatewayClient(audienceScope);
for (const spec of MACHINE_CLIENTS) {
  await setupMachineClient(spec, audienceScope, roleReps);
}
await closeBuiltInClients();
console.log("Users");
await setupUsers(roleReps);
console.log("Done.");
