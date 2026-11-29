#!/usr/bin/env node
// Xcode automatic signing with an API key makes a new Apple Development
// certificate on each fresh CI runner, and the private key leaves with the
// runner. Apple caps the team's development certificates, and the archive then
// fails with "Your account has reached the maximum number of certificates".
// This revokes the development certificates whose private key is on this runner.
//
//   node asc-runner-cert.mjs revoke
//
// Reads ASC_KEY_ID, ASC_ISSUER_ID and ASC_KEY_PATH. The key needs the Admin role.
import { execFileSync } from "node:child_process";
import { X509Certificate } from "node:crypto";
import { pathToFileURL } from "node:url";
import { createClient } from "./asc-api.mjs";

export function splitPem(text) {
  return text.match(/-----BEGIN CERTIFICATE-----[\s\S]+?-----END CERTIFICATE-----/g) ?? [];
}

// ascCerts: [{ id, attributes: { certificateType, certificateContent } }].
// local: Set of base64 DER certificates found in this runner's keychains.
export function certificatesToRevoke(ascCerts, local) {
  return ascCerts.filter(
    (c) => c.attributes?.certificateType === "DEVELOPMENT" && local.has(c.attributes?.certificateContent),
  );
}

export async function revokeRunnerCertificates(client, local, log = console.log) {
  if (!local.size) {
    log("This runner has no Apple Development certificate. Nothing to revoke.");
    return [];
  }
  const certs = await client.listAll(
    "/v1/certificates?filter[certificateType]=DEVELOPMENT&fields[certificates]=certificateType,certificateContent&limit=200",
  );
  const revoke = certificatesToRevoke(certs, local);
  for (const c of revoke) {
    await client.api("DELETE", `/v1/certificates/${c.id}`);
    log(`Revoked the development certificate ${c.id} of this runner.`);
  }
  if (!revoke.length) log("No development certificate of this runner is on the team.");
  return revoke.map((c) => c.id);
}

function localCertificates() {
  let pem = "";
  try {
    pem = execFileSync("security", ["find-certificate", "-a", "-c", "Apple Development", "-p"], { encoding: "utf8" });
  } catch {
    return new Set();
  }
  return new Set(splitPem(pem).map((p) => new X509Certificate(p).raw.toString("base64")));
}

if (import.meta.url === pathToFileURL(process.argv[1] ?? "").href) {
  const [command] = process.argv.slice(2);
  if (command !== "revoke") {
    console.error("Usage: node asc-runner-cert.mjs revoke");
    process.exit(2);
  }
  await revokeRunnerCertificates(createClient(), localCertificates());
}
