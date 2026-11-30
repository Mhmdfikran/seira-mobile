// Shared App Store Connect API client for the scripts in this folder.
// It reads ASC_KEY_ID, ASC_ISSUER_ID and ASC_KEY_PATH when it makes a token.
import crypto from "node:crypto";
import { readFileSync } from "node:fs";

export const API_BASE = "https://api.appstoreconnect.apple.com";
const API_ORIGIN = new URL(API_BASE).origin;

export function env(name) {
  const v = process.env[name];
  if (!v) throw new Error(`Set ${name}`);
  return v;
}

export function token() {
  const b64u = (x) => Buffer.from(x).toString("base64url");
  const now = Math.floor(Date.now() / 1000);
  const head = b64u(JSON.stringify({ alg: "ES256", kid: env("ASC_KEY_ID"), typ: "JWT" }));
  const body = b64u(JSON.stringify({ iss: env("ASC_ISSUER_ID"), iat: now, exp: now + 1100, aud: "appstoreconnect-v1" }));
  const key = crypto.createPrivateKey(readFileSync(env("ASC_KEY_PATH")));
  const sig = crypto.sign("sha256", Buffer.from(`${head}.${body}`), { key, dsaEncoding: "ieee-p1363" });
  return `${head}.${body}.${b64u(sig)}`;
}

// Security invariant: the bearer token goes only to the App Store Connect API origin.
export function apiUrl(path) {
  const url = new URL(path, API_BASE);
  if (url.origin !== API_ORIGIN || url.username || url.password) {
    throw new Error(`Refused to send the API token to ${url.protocol}//${url.host}: it is not the App Store Connect API`);
  }
  return url;
}

// Security invariant: error text never shows a token, a private key or a query string.
export function redact(text, secret) {
  let out = String(text ?? "");
  if (secret) out = out.split(secret).join("[redacted]");
  return out
    .replace(/-----BEGIN [A-Z ]+-----[\s\S]*?(-----END [A-Z ]+-----|$)/g, "[redacted key]")
    .replace(/\bBearer\s+\S+/gi, "Bearer [redacted]")
    .replace(/\beyJ[\w-]*\.[\w-]+\.[\w-]*/g, "[redacted token]")
    .replace(/(https?:\/\/[^\s?#"']+)[?#][^\s"']*/g, "$1");
}

export function createClient({ fetchImpl = fetch, getToken = token } = {}) {
  async function api(method, path, body) {
    const url = apiUrl(path);
    const where = `${method} ${url.pathname}`;
    const bearer = getToken();
    let res;
    try {
      res = await fetchImpl(url.href, {
        method,
        headers: { Authorization: `Bearer ${bearer}`, "Content-Type": "application/json" },
        body: body ? JSON.stringify(body) : undefined,
      });
    } catch (e) {
      throw new Error(`${where} -> ${redact(e?.message, bearer)}`);
    }
    const text = await res.text();
    let json = null;
    try {
      json = text ? JSON.parse(text) : null;
    } catch {
      if (res.ok) throw new Error(`${where} -> ${res.status}, the response is not JSON`);
    }
    if (!res.ok) {
      const detail = (json?.errors ?? []).map((e) => `${e.code}: ${e.detail ?? e.title}`).join("; ");
      const err = new Error(`${where} -> ${res.status} ${redact(detail, bearer)}`.trimEnd());
      err.status = res.status;
      throw err;
    }
    return json;
  }

  async function listAll(path) {
    const out = [];
    let next = path;
    while (next) {
      const res = await api("GET", next);
      out.push(...res.data);
      next = res.links?.next ?? null;
    }
    return out;
  }

  // Asset upload URLs are presigned. They get only the headers that Apple lists, never the API token.
  async function uploadParts(operations, bytes, label) {
    for (const op of operations) {
      let url;
      try {
        url = new URL(op.url);
      } catch {
        throw new Error(`upload part of ${label}: the upload URL is not valid`);
      }
      if (url.protocol !== "https:") throw new Error(`upload part of ${label}: refused an upload URL that is not HTTPS`);
      const headers = Object.fromEntries((op.requestHeaders ?? []).map((h) => [h.name, h.value]));
      let res;
      try {
        res = await fetchImpl(url.href, { method: op.method, headers, body: bytes.subarray(op.offset, op.offset + op.length) });
      } catch (e) {
        throw new Error(`upload part of ${label} -> ${redact(e?.message)}`);
      }
      if (!res.ok) throw new Error(`upload part of ${label} -> ${res.status}`);
    }
  }

  return { api, listAll, uploadParts };
}

export const defaultClient = createClient();
export const api = defaultClient.api;
export const listAll = defaultClient.listAll;
