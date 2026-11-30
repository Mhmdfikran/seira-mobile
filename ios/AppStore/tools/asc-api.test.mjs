import assert from "node:assert/strict";
import { test } from "node:test";
import { API_BASE, createClient, redact } from "./asc-api.mjs";

// A made-up value in the shape of a JWT. It is not a credential.
const TOKEN = "eyJhbGciOiJFUzI1NiJ9.eyJpc3MiOiJmYWtlIn0.ZmFrZS1zaWduYXR1cmU";
const KEY = "-----BEGIN PRIVATE KEY-----\nZmFrZSBrZXk=\n-----END PRIVATE KEY-----";

function fakeFetch(respond = () => ({ status: 200, body: { data: [] } })) {
  const calls = [];
  let tokens = 0;
  const fetchImpl = async (url, init) => {
    calls.push({ url, method: init.method, headers: init.headers ?? {}, body: init.body });
    const res = await respond(url, init);
    const text = res.raw ?? (res.body === undefined ? "" : JSON.stringify(res.body));
    return { ok: res.status < 400, status: res.status, text: async () => text };
  };
  const getToken = () => {
    tokens += 1;
    return TOKEN;
  };
  return { calls, tokens: () => tokens, client: createClient({ fetchImpl, getToken }) };
}

const hasAuth = (headers) => Object.keys(headers).some((k) => k.toLowerCase() === "authorization");

test("api sends the token to the App Store Connect API", async () => {
  const { calls, client } = fakeFetch();
  await client.api("GET", "/v1/apps?limit=1");
  await client.api("GET", `${API_BASE}/v1/apps/1`);
  assert.deepEqual(
    calls.map((c) => c.url),
    [`${API_BASE}/v1/apps?limit=1`, `${API_BASE}/v1/apps/1`],
  );
  for (const c of calls) assert.equal(c.headers.Authorization, `Bearer ${TOKEN}`);
});

test("api refuses another origin before it makes a token", async () => {
  const { calls, tokens, client } = fakeFetch();
  for (const url of [
    "https://example.test/v1/apps",
    "http://api.appstoreconnect.apple.com/v1/apps",
    "https://api.appstoreconnect.apple.com.example.test/v1/apps",
    "https://api.appstoreconnect.apple.com:8443/v1/apps",
    "//example.test/v1/apps",
    "https://user:pass@api.appstoreconnect.apple.com/v1/apps",
  ]) {
    await assert.rejects(() => client.api("GET", url), /Refused to send the API token/, url);
  }
  assert.equal(calls.length, 0);
  assert.equal(tokens(), 0);
});

test("listAll follows next links on the API origin", async () => {
  const { calls, client } = fakeFetch((url) => {
    const page = new URL(url).searchParams.get("cursor");
    if (!page) return { status: 200, body: { data: [1], links: { next: `${API_BASE}/v1/apps?cursor=2` } } };
    return { status: 200, body: { data: [2], links: {} } };
  });
  assert.deepEqual(await client.listAll("/v1/apps"), [1, 2]);
  assert.equal(calls.length, 2);
  for (const c of calls) assert.equal(c.headers.Authorization, `Bearer ${TOKEN}`);
});

test("listAll stops at a next link on another origin", async () => {
  const { calls, client } = fakeFetch(() => ({ status: 200, body: { data: [1], links: { next: "https://example.test/v1/apps?cursor=2" } } }));
  await assert.rejects(() => client.listAll("/v1/apps"), /Refused to send the API token to https:\/\/example\.test/);
  assert.equal(calls.length, 1);
  assert.ok(calls.every((c) => new URL(c.url).origin === API_BASE));
});

test("uploadParts sends no API token", async () => {
  const { calls, tokens, client } = fakeFetch(() => ({ status: 200 }));
  const bytes = Buffer.from("0123456789");
  const ops = [
    { method: "PUT", url: "https://upload.example.test/part?sig=abc", offset: 0, length: 4, requestHeaders: [{ name: "Content-Type", value: "video/mp4" }] },
    { method: "PUT", url: "https://upload.example.test/part?sig=def", offset: 4, length: 6, requestHeaders: [{ name: "Content-Type", value: "video/mp4" }] },
  ];
  await client.uploadParts(ops, bytes, "a file");
  assert.equal(calls.length, 2);
  assert.equal(tokens(), 0);
  for (const c of calls) {
    assert.equal(hasAuth(c.headers), false);
    assert.deepEqual(c.headers, { "Content-Type": "video/mp4" });
  }
  assert.equal(Buffer.from(calls[0].body).toString(), "0123");
  assert.equal(Buffer.from(calls[1].body).toString(), "456789");
});

test("uploadParts refuses a URL that is not HTTPS", async () => {
  const { calls, client } = fakeFetch(() => ({ status: 200 }));
  const op = { method: "PUT", url: "http://upload.example.test/part", offset: 0, length: 1, requestHeaders: [] };
  await assert.rejects(() => client.uploadParts([op], Buffer.from("x"), "a file"), /not HTTPS/);
  assert.equal(calls.length, 0);
});

test("an upload error shows no upload URL", async () => {
  const { client } = fakeFetch(() => ({ status: 403 }));
  const op = { method: "PUT", url: "https://upload.example.test/part?X-Amz-Signature=secret-sig", offset: 0, length: 1, requestHeaders: [] };
  await assert.rejects(
    () => client.uploadParts([op], Buffer.from("x"), "a file"),
    (e) => e.message === "upload part of a file -> 403",
  );
});

test("api errors show no token, key or query string", async () => {
  const { client } = fakeFetch(() => ({
    status: 401,
    body: { errors: [{ code: "NOT_AUTHORIZED", detail: `Bearer ${TOKEN} was refused. Token ${TOKEN}. ${KEY} See ${API_BASE}/v1/x?token=abc` }] },
  }));
  await assert.rejects(
    () => client.api("GET", "/v1/apps?filter[x]=secret-query"),
    (e) => {
      assert.equal(e.status, 401);
      assert.ok(e.message.startsWith("GET /v1/apps -> 401 NOT_AUTHORIZED: "), e.message);
      for (const bad of [TOKEN, "ZmFrZSBrZXk=", "secret-query", "token=abc", "BEGIN PRIVATE KEY"]) assert.ok(!e.message.includes(bad), bad);
      return true;
    },
  );
});

test("api errors survive a body that is not JSON", async () => {
  const { client } = fakeFetch(() => ({ status: 502, raw: "<html>bad gateway</html>" }));
  await assert.rejects(
    () => client.api("GET", "/v1/apps"),
    (e) => e.message === "GET /v1/apps -> 502" && e.status === 502,
  );
});

test("a network error shows no token", async () => {
  const fetchImpl = async () => {
    throw new Error(`connect failed with Authorization: Bearer ${TOKEN}`);
  };
  const client = createClient({ fetchImpl, getToken: () => TOKEN });
  await assert.rejects(
    () => client.api("GET", "/v1/apps"),
    (e) => e.message.startsWith("GET /v1/apps -> ") && !e.message.includes(TOKEN),
  );
});

test("redact removes the secret, tokens and keys", () => {
  assert.equal(redact("value s3cret here", "s3cret"), "value [redacted] here");
  assert.equal(redact(`Bearer ${TOKEN}`), "Bearer [redacted]");
  assert.equal(redact(`t=${TOKEN}`), "t=[redacted token]");
  assert.equal(redact(`a ${KEY} b`), "a [redacted key] b");
  assert.equal(redact("see https://x.test/p?sig=1#f now"), "see https://x.test/p now");
});
