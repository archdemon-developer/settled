#!/usr/bin/env node
// Fetches an access token for the settled-system machine client (private_key_jwt, RS256).
//
//   TOKEN=$(node --env-file=.env scripts/system-token.mjs)
//   curl -H "Authorization: Bearer $TOKEN" localhost:8080/api/v1/accounts
//
// Signs a 60 second client assertion with the private key from scripts/gen-dev-keys.sh and
// exchanges it for a token (client_credentials). Other scripts import fetchSystemToken.

import { createPrivateKey, createSign, randomUUID } from "node:crypto";
import { readFileSync } from "node:fs";
import { pathToFileURL } from "node:url";

const base64url = (value) => Buffer.from(value).toString("base64url");

export async function fetchSystemToken({
  tokenUrl,
  issuer,
  keyFile,
  clientId = "settled-system",
}) {
  const now = Math.floor(Date.now() / 1000);
  const signingInput = [
    { alg: "RS256", typ: "JWT" },
    {
      iss: clientId,
      sub: clientId,
      aud: issuer,
      jti: randomUUID(),
      iat: now,
      exp: now + 60,
    },
  ]
    .map((part) => base64url(JSON.stringify(part)))
    .join(".");

  const signature = createSign("RSA-SHA256")
    .update(signingInput)
    .sign(createPrivateKey(readFileSync(keyFile)));

  const res = await fetch(tokenUrl, {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "client_credentials",
      client_id: clientId,
      client_assertion_type:
        "urn:ietf:params:oauth:client-assertion-type:jwt-bearer",
      client_assertion: `${signingInput}.${base64url(signature)}`,
    }),
  });
  if (!res.ok) {
    throw new Error(`token request failed: ${res.status} ${await res.text()}`);
  }
  return (await res.json()).access_token;
}

if (import.meta.url === pathToFileURL(process.argv[1]).href) {
  const issuer = process.env.KEYCLOAK_ISSUER_URI;
  if (!issuer) {
    throw new Error("KEYCLOAK_ISSUER_URI is not set (add it to .env)");
  }
  const base = process.env.KEYCLOAK_BASE_URL ?? "http://localhost:8180";
  const token = await fetchSystemToken({
    tokenUrl: `${base}/realms/settled/protocol/openid-connect/token`,
    issuer,
    keyFile: process.env.SETTLED_SYSTEM_KEY_FILE ?? ".keys/settled-system.key",
    clientId: process.env.SETTLED_CLIENT_ID ?? "settled-system",
  });
  console.log(token);
}
