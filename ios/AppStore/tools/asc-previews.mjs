#!/usr/bin/env node
// Uploads, submits and places the App Store app previews in ios/AppStore/previews.
// Apple deprecated appPreviewSets (read 2026-11-30). This tool uses the App Asset Library.
//
//   node ios/AppStore/tools/asc-previews.mjs status
//   node ios/AppStore/tools/asc-previews.mjs upload
//   node ios/AppStore/tools/asc-previews.mjs submit
//   node ios/AppStore/tools/asc-previews.mjs place [--live] [--replace]
//
// "status" only reads. It prints the iOS versions, the library videos, the open
// review submissions and the placements.
// "upload" puts each preview in the App Asset Library with the poster frame at 5 seconds.
// It reuses a video with the same content. It changes no version.
// "submit" sends the uploaded videos to App Review alone. It adds no app version.
// It stops while another submission without an app version is in review.
// "place" puts the videos on the editable iOS version. They go to review with that version.
// "place --live" puts the videos on the READY_FOR_SALE version. It needs videos in the state APPROVED.
// --replace changes a group that holds other previews. Without it the tool keeps them.
// "place" adds and orders the new previews before it removes old ones. If a step fails,
// it removes what it added and keeps the old previews.
// The commands read:
//   ASC_KEY_ID, ASC_ISSUER_ID   the API key (App Manager or Admin role)
//   ASC_KEY_PATH                path to the AuthKey_<id>.p8 file
//   ASC_APP_ID                  the Apple ID of the app
import crypto from "node:crypto";
import { readFileSync, statSync } from "node:fs";
import { basename, dirname, extname, resolve } from "node:path";
import { fileURLToPath, pathToFileURL } from "node:url";
import { defaultClient, env } from "./asc-api.mjs";
import { MAX_BYTES, MAX_PER_SET, checkTree } from "./previews.mjs";

export const GROUPS = {
  "iphone-6.9": "IPHONE_DYNAMIC_ISLAND_LARGE_PROFILE",
  "ipad-13": "IPAD_13_PROFILE",
};
export const POSTER_FRAME = "00:00:05:00";

const DEFAULT_DIR = resolve(dirname(fileURLToPath(import.meta.url)), "../previews");
const READY = new Set(["PREPARE_FOR_SUBMISSION", "READY_FOR_REVIEW", "WAITING_FOR_REVIEW", "IN_REVIEW", "ACCEPTED", "APPROVED"]);
const BAD = new Set(["FAILED", "REJECTED"]);
const EDITABLE = new Set(["PREPARE_FOR_SUBMISSION", "DEVELOPER_REJECTED", "REJECTED", "METADATA_REJECTED", "INVALID_BINARY"]);
const NOT_YET_LIVE = new Set(["WAITING_FOR_REVIEW", "IN_REVIEW", "ACCEPTED", "PENDING_DEVELOPER_RELEASE", "PENDING_APPLE_RELEASE", "PROCESSING_FOR_APP_STORE"]);
const IN_REVIEW_STATES = ["READY_FOR_REVIEW", "WAITING_FOR_REVIEW", "IN_REVIEW", "UNRESOLVED_ISSUES"];
const BUSY = new Set(["WAITING_FOR_REVIEW", "IN_REVIEW", "UNRESOLVED_ISSUES"]);

const labelOf = (e) => `${e.locale} ${e.folder}/${e.name}`;

export function repoPreviews(dir = DEFAULT_DIR) {
  const { files, problems } = checkTree(dir);
  const big = files.filter((f) => statSync(f.abs).size > MAX_BYTES).map((f) => `${f.rel}: larger than ${MAX_BYTES} bytes`);
  const all = [...problems, ...big];
  if (all.length) throw new Error(`Preview files are not ready:\n${all.map((p) => `- ${p}`).join("\n")}`);
  return files
    .map((f) => {
      const name = basename(f.rel);
      const stem = basename(name, extname(name));
      const hash = crypto.createHash("sha256").update(readFileSync(f.abs)).digest("hex").slice(0, 12);
      return {
        locale: f.locale,
        folder: f.folder,
        name,
        file: f.abs,
        group: GROUPS[f.folder],
        referenceName: `${f.locale} previews/${f.folder}/${stem} ${hash}`,
      };
    })
    .sort((a, b) => a.locale.localeCompare(b.locale) || a.folder.localeCompare(b.folder) || a.name.localeCompare(b.name));
}

async function libraryId(client, appId) {
  return (await client.api("GET", `/v1/apps/${appId}/assetLibrary`)).data.id;
}

async function libraryVideos(client, libId) {
  const list = await client.listAll(`/v1/appAssetLibraries/${libId}/videos?limit=200`);
  return new Map(list.map((v) => [v.attributes.referenceName, v]));
}

async function previewSpecs(client) {
  const res = await client.api("GET", "/v1/appAssetLibraryRefData");
  const root = Array.isArray(res.data) ? res.data[0] : res.data;
  const specs = new Map();
  for (const type of root?.attributes?.placementTypes ?? []) {
    if (type.placementTypeId !== "APP_PREVIEW") continue;
    for (const m of type.specMappings ?? []) {
      if (!specs.has(m.placementGroupId)) specs.set(m.placementGroupId, new Set());
      for (const id of m.specs ?? []) specs.get(m.placementGroupId).add(id);
    }
  }
  return specs;
}

const videoBody = (id, attributes) => ({ data: { type: "appAssetLibraryVideos", id, attributes } });

export async function uploadPreviews(client, appId, entries, { log = () => {}, wait = (ms) => new Promise((r) => setTimeout(r, ms)), polls = 90, interval = 10000 } = {}) {
  const libId = await libraryId(client, appId);
  const videos = await libraryVideos(client, libId);
  const specs = await previewSpecs(client);

  async function settle(entry, label, id, first, strict) {
    let attrs = first;
    for (let i = 0; i < polls; i++) {
      if (i > 0) await wait(interval);
      if (i > 0 || !attrs) attrs = (await client.api("GET", `/v1/appAssetLibraryVideos/${id}`)).data.attributes;
      if (BAD.has(attrs.state)) throw new Error(`${label}: ${attrs.state} ${JSON.stringify(attrs.stateDetails ?? null)}`);
      if (READY.has(attrs.state)) {
        if ((strict || attrs.specId) && !specs.get(entry.group)?.has(attrs.specId)) {
          throw new Error(`${label}: spec ${attrs.specId ?? "none"} does not fit ${entry.group}`);
        }
        return attrs;
      }
    }
    throw new Error(`${label}: not processed after ${polls} checks`);
  }

  for (const entry of entries) {
    const label = labelOf(entry);
    let old = videos.get(entry.referenceName);
    if (old && old.attributes.state !== "AWAITING_UPLOAD" && old.attributes.state !== "FAILED") {
      log(`${label}: reused ${old.id} ${old.attributes.state}`);
      await settle(entry, label, old.id, old.attributes, false);
      continue;
    }
    if (old) await client.api("DELETE", `/v1/appAssetLibraryVideos/${old.id}`);
    const bytes = readFileSync(entry.file);
    const made = (
      await client.api("POST", "/v1/appAssetLibraryVideos", {
        data: {
          type: "appAssetLibraryVideos",
          attributes: {
            fileName: entry.name,
            fileSize: bytes.length,
            category: "APP_SCREENSHOTS_AND_PREVIEWS",
            referenceName: entry.referenceName,
            previewFrameTimeCode: POSTER_FRAME,
          },
          relationships: { assetLibrary: { data: { type: "appAssetLibraries", id: libId } } },
        },
      })
    ).data;
    await client.uploadParts(made.attributes.uploadOperations, bytes, label);
    await client.api("PATCH", `/v1/appAssetLibraryVideos/${made.id}`, videoBody(made.id, { uploaded: true }));
    const attrs = await settle(entry, label, made.id, null, true);
    log(`${label}: uploaded ${made.id} ${attrs.state}`);
  }
}

async function openSubmissions(client, appId) {
  const list = await client.listAll(
    `/v1/apps/${appId}/reviewSubmissions?filter[platform]=IOS&filter[state]=${IN_REVIEW_STATES.join(",")}&limit=50`,
  );
  const out = [];
  for (const s of list) {
    const items = await client.listAll(`/v1/reviewSubmissions/${s.id}/items?include=appStoreVersion,appAssetLibraryVideo&limit=50`);
    const info = { id: s.id, state: s.attributes.state, hasVersion: false, videoIds: [], other: false };
    // Apple fills only the included relationships, so an image or event item shows no data (checked 2026-11-30).
    for (const item of items) {
      const rels = item.relationships ?? {};
      if (rels.appStoreVersion?.data) info.hasVersion = true;
      else if (rels.appAssetLibraryVideo?.data) info.videoIds.push(rels.appAssetLibraryVideo.data.id);
      else info.other = true;
    }
    out.push(info);
  }
  return out;
}

export async function submitPreviews(client, appId, entries, { log = () => {} } = {}) {
  const libId = await libraryId(client, appId);
  const videos = await libraryVideos(client, libId);
  const found = entries.map((entry) => {
    const label = labelOf(entry);
    const video = videos.get(entry.referenceName);
    const state = video?.attributes.state;
    if (!video || !READY.has(state)) throw new Error(`${label}: run "upload" first (${state ?? "missing"})`);
    return { label, id: video.id, state };
  });
  const pending = found.filter((f) => f.state === "PREPARE_FOR_SUBMISSION");
  for (const f of found) if (f.state !== "PREPARE_FOR_SUBMISSION") log(`${f.label}: already ${f.state}`);
  if (pending.length === 0) {
    log("No video needs review. Nothing sent.");
    return { status: "none" };
  }
  const repoIds = new Set(found.map((f) => f.id));
  const open = await openSubmissions(client, appId);
  const busy = open.find((s) => !s.hasVersion && BUSY.has(s.state));
  if (busy) {
    throw new Error(`Submission ${busy.id} has no app version and is ${busy.state}. Nothing sent. Run submit again after it is complete.`);
  }
  const drafts = open.filter((s) => s.state === "READY_FOR_REVIEW");
  const foreign = drafts.find((s) => s.hasVersion || s.other || s.videoIds.some((id) => !repoIds.has(id)));
  if (foreign) {
    throw new Error(`Draft submission ${foreign.id} holds an app version or other items. Nothing sent. Send or delete that draft first.`);
  }
  let draft = drafts[0];
  let id = draft?.id;
  if (!draft) {
    id = (
      await client.api("POST", "/v1/reviewSubmissions", {
        data: { type: "reviewSubmissions", attributes: { platform: "IOS" }, relationships: { app: { data: { type: "apps", id: appId } } } },
      })
    ).data.id;
    draft = { videoIds: [] };
  }
  const held = new Set(draft.videoIds);
  for (const f of pending) {
    if (held.has(f.id)) continue;
    await client.api("POST", "/v1/reviewSubmissionItems", {
      data: {
        type: "reviewSubmissionItems",
        relationships: {
          reviewSubmission: { data: { type: "reviewSubmissions", id } },
          appAssetLibraryVideo: { data: { type: "appAssetLibraryVideos", id: f.id } },
        },
      },
    });
    held.add(f.id);
  }
  await client.api("PATCH", `/v1/reviewSubmissions/${id}`, { data: { type: "reviewSubmissions", id, attributes: { submitted: true } } });
  log(`submission ${id} sent to App Review with ${held.size} video(s)`);
  return { status: "submitted", submissionId: id, count: held.size };
}

const versionList = (versions) => versions.map((v) => `${v.attributes.versionString} is ${v.attributes.appStoreState}`).join(", ") || "none found";

export async function placePreviews(client, appId, entries, { live = false, replace = false, log = () => {} } = {}) {
  const versions = (await client.api("GET", `/v1/apps/${appId}/appStoreVersions?filter[platform]=IOS&limit=50`)).data;
  const version = live
    ? versions.find((v) => v.attributes.appStoreState === "READY_FOR_SALE")
    : versions.find((v) => EDITABLE.has(v.attributes.appStoreState));
  if (!version) {
    log(`No ${live ? "live" : "editable"} iOS version: ${versionList(versions)}. Nothing placed.`);
    return { ok: false };
  }
  if (live) {
    for (const v of versions) {
      if (NOT_YET_LIVE.has(v.attributes.appStoreState)) {
        log(`${v.attributes.versionString} is ${v.attributes.appStoreState}. When it goes live, run "place --live" again.`);
      }
    }
  }
  const locs = (await client.api("GET", `/v1/appStoreVersions/${version.id}/appStoreVersionLocalizations?limit=50`)).data;
  const libId = await libraryId(client, appId);
  const videos = await libraryVideos(client, libId);
  const groups = new Map();
  for (const e of entries) {
    const key = `${e.locale} ${e.folder}`;
    if (!groups.has(key)) groups.set(key, []);
    groups.get(key).push(e);
  }
  let failed = false;
  const plans = [];
  for (const [label, list] of groups) {
    const { locale, group } = list[0];
    const loc = locs.find((l) => l.attributes.locale === locale);
    if (!loc) {
      log(`${label}: no ${locale} text on version ${version.attributes.versionString}`);
      failed = true;
      continue;
    }
    const ids = [];
    let skip = false;
    for (const e of list) {
      const video = videos.get(e.referenceName);
      const state = video?.attributes.state;
      if (!video) {
        log(`${label}: ${e.name}: run "upload" first`);
        skip = true;
      } else if (live && state !== "APPROVED") {
        log(`${label}: ${e.name} is ${state}, needs APPROVED`);
        skip = true;
      } else if (!live && !READY.has(state)) {
        log(`${label}: ${e.name} is ${state}, not ready`);
        skip = true;
      } else {
        ids.push(video.id);
      }
    }
    if (skip) {
      failed = true;
      continue;
    }
    const query = `filter[placementType]=APP_PREVIEW&filter[placementGroup]=${group}&sort=placementGroupPosition&include=video&limit=50`;
    const placed = (await client.api("GET", `/v1/appStoreVersionLocalizations/${loc.id}/placements?${query}`)).data.map((p) => ({
      id: p.id,
      video: p.relationships?.video?.data?.id,
    }));
    if (placed.length === ids.length && placed.every((p, i) => p.video === ids[i])) {
      log(`${label}: already placed`);
      continue;
    }
    const keep = new Map();
    for (const p of placed) if (ids.includes(p.video) && !keep.has(p.video)) keep.set(p.video, p.id);
    const others = placed.filter((p) => keep.get(p.video) !== p.id).map((p) => p.id);
    if (others.length && !replace) {
      log(`${label}: has ${others.length} other placement(s), use --replace`);
      continue;
    }
    const missing = ids.filter((id) => !keep.has(id));
    if (placed.length + missing.length > MAX_PER_SET) {
      log(
        `${label}: has ${placed.length} placement(s) and needs ${missing.length} more, but a group holds ${MAX_PER_SET}. ` +
          "Nothing changed. Remove old previews in App Store Connect, then run place again.",
      );
      failed = true;
      continue;
    }
    plans.push({ label, loc, group, ids, keep, missing, others, current: placed.map((p) => p.id) });
  }
  for (const plan of plans) await applyPlan(client, plan, log);
  return { ok: !failed };
}

// Apple allows 3 previews in a group (read 2026-11-30), so the new placements go in before the old ones go out.
async function applyPlan(client, { label, loc, group, ids, keep, missing, others, current }, log) {
  const created = new Map();
  try {
    for (const id of missing) {
      const made = await client.api("POST", "/v1/appAssetLibraryPlacements", {
        data: {
          type: "appAssetLibraryPlacements",
          attributes: { placementType: "APP_PREVIEW", placementGroup: group },
          relationships: {
            video: { data: { type: "appAssetLibraryVideos", id } },
            appStoreVersionLocalization: { data: { type: "appStoreVersionLocalizations", id: loc.id } },
          },
        },
      });
      created.set(id, made.data.id);
    }
    const order = [...ids.map((id) => keep.get(id) ?? created.get(id)), ...others];
    const inOrder = created.size === 0 && order.every((id, i) => id === current[i]);
    if (order.length > 1 && !inOrder) {
      await client.api("POST", "/v1/appAssetLibraryPlacementOrderingRequests", {
        data: {
          type: "appAssetLibraryPlacementOrderingRequests",
          attributes: { placementGroup: group },
          relationships: {
            orderedPlacements: { data: order.map((id) => ({ type: "appAssetLibraryPlacements", id })) },
            appStoreVersionLocalization: { data: { type: "appStoreVersionLocalizations", id: loc.id } },
          },
        },
      });
    }
  } catch (e) {
    const left = await deletePlacements(client, [...created.values()]);
    const undo = left.length
      ? `Could not remove the new placement(s) ${left.join(", ")}. Remove them in App Store Connect.`
      : "The new placements were removed.";
    throw new Error(`${label}: ${e.message}. ${undo} The old previews did not change. The tool stopped before the next group.`);
  }
  const left = await deletePlacements(client, others);
  if (left.length) {
    throw new Error(
      `${label}: the new previews are in place and come first, but the old placement(s) ${left.join(", ")} are still there. ` +
        'Run "place --replace" again, or remove them in App Store Connect.',
    );
  }
  log(`${label}: placed ${created.size} video(s)${others.length ? `, removed ${others.length} old` : ""}`);
}

async function deletePlacements(client, ids) {
  const left = [];
  for (const id of ids) {
    try {
      await client.api("DELETE", `/v1/appAssetLibraryPlacements/${id}`);
    } catch {
      left.push(id);
    }
  }
  return left;
}

export async function previewStatus(client, appId, entries, { log = () => {} } = {}) {
  const versions = (await client.api("GET", `/v1/apps/${appId}/appStoreVersions?filter[platform]=IOS&limit=50`)).data;
  log(`iOS versions: ${versionList(versions)}`);
  const libId = await libraryId(client, appId);
  const videos = await libraryVideos(client, libId);
  for (const e of entries) {
    const v = videos.get(e.referenceName);
    log(`${labelOf(e)}: ${v ? `${v.id} ${v.attributes.state} spec ${v.attributes.specId ?? "none"}` : "not uploaded"}`);
  }
  const open = await openSubmissions(client, appId);
  if (open.length === 0) log("Open review submissions: none");
  for (const s of open) log(`submission ${s.id}: ${s.state}, ${s.hasVersion ? "with" : "without"} app version`);
  const targets = [
    ["live", versions.find((v) => v.attributes.appStoreState === "READY_FOR_SALE")],
    ["editable", versions.find((v) => EDITABLE.has(v.attributes.appStoreState))],
  ];
  const locales = [...new Set(entries.map((e) => e.locale))];
  for (const [kind, version] of targets) {
    if (!version) continue;
    const locs = (await client.api("GET", `/v1/appStoreVersions/${version.id}/appStoreVersionLocalizations?limit=50`)).data;
    for (const locale of locales) {
      const loc = locs.find((l) => l.attributes.locale === locale);
      if (!loc) {
        log(`${kind} ${version.attributes.versionString} ${locale}: no text`);
        continue;
      }
      const placements = await client.listAll(`/v1/appStoreVersionLocalizations/${loc.id}/placements?filter[placementType]=APP_PREVIEW&limit=50`);
      log(`${kind} ${version.attributes.versionString} ${locale}: ${placements.length} preview placement(s)`);
    }
  }
}

async function main(argv) {
  const [cmd, ...rest] = argv;
  const live = rest.includes("--live");
  const replace = rest.includes("--replace");
  const log = (line) => console.log(line);
  const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
  const run = {
    status: async () => previewStatus(defaultClient, env("ASC_APP_ID"), repoPreviews(), { log }),
    upload: async () => uploadPreviews(defaultClient, env("ASC_APP_ID"), repoPreviews(), { log, wait: sleep }),
    submit: async () => submitPreviews(defaultClient, env("ASC_APP_ID"), repoPreviews(), { log }),
    place: async () => placePreviews(defaultClient, env("ASC_APP_ID"), repoPreviews(), { live, replace, log }),
  }[cmd];
  if (!run) {
    console.log("usage: asc-previews.mjs status | upload | submit | place [--live] [--replace]");
    process.exit(2);
  }
  try {
    const res = await run();
    if (res && res.ok === false) process.exit(1);
  } catch (e) {
    console.error(e.message);
    process.exit(1);
  }
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) main(process.argv.slice(2));
