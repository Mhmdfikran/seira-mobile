import assert from "node:assert/strict";
import { test } from "node:test";
import { certificatesToRevoke, revokeRunnerCertificates, splitPem } from "./asc-runner-cert.mjs";

const cert = (id, certificateType, certificateContent) => ({ id, attributes: { certificateType, certificateContent } });

function fakeClient(certs) {
  const calls = [];
  return {
    calls,
    listAll: async (path) => {
      calls.push(["GET", path]);
      return certs;
    },
    api: async (method, path) => {
      calls.push([method, path]);
      return null;
    },
  };
}

test("splitPem returns each certificate block", () => {
  const block = (x) => `-----BEGIN CERTIFICATE-----\n${x}\n-----END CERTIFICATE-----`;
  assert.deepEqual(splitPem(`junk\n${block("AAA")}\nmore\n${block("BBB")}\n`), [block("AAA"), block("BBB")]);
  assert.deepEqual(splitPem("no certificates"), []);
});

test("only a development certificate with this runner's content is revoked", () => {
  const certs = [
    cert("mine", "DEVELOPMENT", "RUNNER"),
    cert("other-runner", "DEVELOPMENT", "OTHER"),
    cert("distribution", "DISTRIBUTION", "RUNNER"),
    cert("developer-id", "DEVELOPER_ID_APPLICATION_G2", "RUNNER"),
  ];
  assert.deepEqual(certificatesToRevoke(certs, new Set(["RUNNER"])).map((c) => c.id), ["mine"]);
});

test("a runner without a development certificate asks Apple nothing", async () => {
  const client = fakeClient([cert("a", "DEVELOPMENT", "X")]);
  assert.deepEqual(await revokeRunnerCertificates(client, new Set(), () => {}), []);
  assert.deepEqual(client.calls, []);
});

test("the matching certificate is deleted and the others stay", async () => {
  const client = fakeClient([cert("a", "DEVELOPMENT", "OTHER"), cert("b", "DEVELOPMENT", "RUNNER")]);
  assert.deepEqual(await revokeRunnerCertificates(client, new Set(["RUNNER"]), () => {}), ["b"]);
  assert.deepEqual(
    client.calls.filter(([m]) => m === "DELETE"),
    [["DELETE", "/v1/certificates/b"]],
  );
});
