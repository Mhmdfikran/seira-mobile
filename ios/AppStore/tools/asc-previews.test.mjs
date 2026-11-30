import assert from "node:assert/strict";
import { mkdirSync, mkdtempSync, rmSync, statSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { after, test } from "node:test";
import { createClient } from "./asc-api.mjs";
import { GROUPS, POSTER_FRAME, placePreviews, previewStatus, repoPreviews, submitPreviews, uploadPreviews } from "./asc-previews.mjs";

const APP = "app1";
const UPLOAD_HOST = "upload.test";
const IPHONE_SPEC = "1861fdcb-eb99-59e6-8c6c-5a07479d9a84";
const IPAD_SPEC = "baf53ff6-a9b2-5fe0-ad1e-e1d1bd1740b7";
const SPEC_OF = { IPHONE_DYNAMIC_ISLAND_LARGE_PROFILE: IPHONE_SPEC, IPAD_13_PROFILE: IPAD_SPEC };

const dir = mkdtempSync(join(tmpdir(), "previews-"));
for (const locale of ["en-US", "id"]) {
  for (const folder of ["iphone-6.9", "ipad-13"]) {
    mkdirSync(join(dir, locale, folder), { recursive: true });
    writeFileSync(join(dir, locale, folder, "01-approval.mp4"), `dummy ${locale} ${folder} `.repeat(20));
  }
}
after(() => rmSync(dir, { recursive: true, force: true }));

const entries = repoPreviews(dir);
const labelOf = (e) => `${e.locale} ${e.folder}/${e.name}`;
const wait = async () => {};

const refData = {
  data: [
    {
      attributes: {
        placementTypes: [
          {
            placementTypeId: "APP_PREVIEW",
            specMappings: [
              { placementGroupId: "IPHONE_DYNAMIC_ISLAND_LARGE_PROFILE", specs: [IPHONE_SPEC, "a7adff12-330a-5fa5-97d4-c5c7953edb0c"] },
              { placementGroupId: "IPAD_13_PROFILE", specs: [IPAD_SPEC, "ae0e7d41-be5b-5e2f-8f6e-e590b9e39d0e"] },
            ],
          },
          { placementTypeId: "OTHER", specMappings: [{ placementGroupId: "IPAD_13_PROFILE", specs: ["not-a-preview-spec"] }] },
        ],
      },
    },
  ],
};

// A small in-memory App Store Connect. It answers only the calls the tool makes.
function fakeAsc(seed = {}) {
  const state = {
    videos: [],
    versions: seed.versions ?? [],
    placements: [],
    submissions: seed.submissions ?? [],
    items: seed.items ?? {},
    finalState: seed.finalState ?? "PREPARE_FOR_SUBMISSION",
    finalSpec: seed.finalSpec,
    created: [],
    patched: [],
    createdPlacements: [],
    createdSubmissions: [],
    createdItems: [],
    sent: [],
    uploads: [],
    calls: [],
    next: 100,
  };
  const ok = (data) => ({ status: 200, body: { data, links: {} } });
  const noContent = { status: 204 };
  const locsOf = (versionId) => ["en-US", "id"].map((locale) => ({ id: `loc-${versionId}-${locale}`, attributes: { locale } }));
  const videoJson = (v) => ({ id: v.id, attributes: v.attributes });
  const route = (method, url, body) => {
    const u = new URL(url);
    const path = u.pathname;
    const q = u.searchParams;
    let m;
    if (u.host === UPLOAD_HOST) {
      state.uploads.push({ id: path.slice(1), length: body.length });
      return { status: 200 };
    }
    if (method === "GET" && path === `/v1/apps/${APP}/assetLibrary`) return ok({ id: "lib1" });
    if (method === "GET" && path === "/v1/appAssetLibraries/lib1/videos") return ok(state.videos.map(videoJson));
    if (method === "GET" && path === "/v1/appAssetLibraryRefData") return { status: 200, body: refData };
    if (method === "POST" && path === "/v1/appAssetLibraryVideos") {
      const id = `vid${state.next++}`;
      const attributes = { ...body.data.attributes, state: "AWAITING_UPLOAD" };
      const half = Math.floor(attributes.fileSize / 2);
      attributes.uploadOperations = [
        { method: "PUT", url: `https://${UPLOAD_HOST}/${id}`, offset: 0, length: half, requestHeaders: [{ name: "Content-Type", value: "video/mp4" }] },
        { method: "PUT", url: `https://${UPLOAD_HOST}/${id}`, offset: half, length: attributes.fileSize - half, requestHeaders: [{ name: "Content-Type", value: "video/mp4" }] },
      ];
      state.videos.push({ id, attributes, polls: 1 });
      state.created.push(body);
      return ok({ id, attributes });
    }
    if (method === "PATCH" && (m = path.match(/^\/v1\/appAssetLibraryVideos\/([\w-]+)$/))) {
      const v = state.videos.find((x) => x.id === m[1]);
      state.patched.push({ id: m[1], body });
      if (body.data.attributes.uploaded) v.attributes.state = "UPLOAD_COMPLETE";
      return ok(videoJson(v));
    }
    if (method === "GET" && (m = path.match(/^\/v1\/appAssetLibraryVideos\/([\w-]+)$/))) {
      const v = state.videos.find((x) => x.id === m[1]);
      if (v.attributes.state === "UPLOAD_COMPLETE" && v.polls-- <= 0) {
        const folder = v.attributes.referenceName.split("/")[1];
        v.attributes.state = state.finalState;
        v.attributes.specId = state.finalSpec ?? SPEC_OF[GROUPS[folder]];
        if (state.finalState === "FAILED") v.attributes.stateDetails = { errors: [{ code: "BAD_CODEC" }] };
      }
      return ok(videoJson(v));
    }
    if (method === "DELETE" && (m = path.match(/^\/v1\/appAssetLibraryVideos\/([\w-]+)$/))) {
      state.videos = state.videos.filter((x) => x.id !== m[1]);
      return noContent;
    }
    if (method === "GET" && path === `/v1/apps/${APP}/appStoreVersions`) {
      return ok(state.versions.filter((v) => v.attributes.platform === q.get("filter[platform]")));
    }
    if (method === "GET" && (m = path.match(/^\/v1\/appStoreVersions\/([\w-]+)\/appStoreVersionLocalizations$/))) return ok(locsOf(m[1]));
    if (method === "GET" && (m = path.match(/^\/v1\/appStoreVersionLocalizations\/([\w-]+)\/placements$/))) {
      const list = state.placements
        .filter((p) => p.locId === m[1] && p.type === q.get("filter[placementType]") && (!q.get("filter[placementGroup]") || p.group === q.get("filter[placementGroup]")))
        .map((p) => ({ id: p.id, relationships: { video: { data: { id: p.videoId } } } }));
      return ok(list);
    }
    if (method === "POST" && path === "/v1/appAssetLibraryPlacements") {
      const p = {
        id: `pl${state.next++}`,
        locId: body.data.relationships.appStoreVersionLocalization.data.id,
        type: body.data.attributes.placementType,
        group: body.data.attributes.placementGroup,
        videoId: body.data.relationships.video.data.id,
      };
      state.placements.push(p);
      state.createdPlacements.push(p);
      return ok({ id: p.id });
    }
    if (method === "DELETE" && (m = path.match(/^\/v1\/appAssetLibraryPlacements\/([\w-]+)$/))) {
      state.placements = state.placements.filter((p) => p.id !== m[1]);
      return noContent;
    }
    if (method === "POST" && path === "/v1/appAssetLibraryPlacementOrderingRequests") return ok({ id: "order" });
    if (method === "GET" && path === `/v1/apps/${APP}/reviewSubmissions`) {
      const states = q.get("filter[state]").split(",");
      return ok(state.submissions.filter((s) => s.attributes.platform === q.get("filter[platform]") && states.includes(s.attributes.state)));
    }
    if (method === "GET" && (m = path.match(/^\/v1\/reviewSubmissions\/([\w-]+)\/items$/))) {
      return ok((state.items[m[1]] ?? []).map((relationships, i) => ({ id: `i${i}`, relationships })));
    }
    if (method === "POST" && path === "/v1/reviewSubmissions") {
      const s = { id: `rs${state.next++}`, attributes: { ...body.data.attributes, state: "READY_FOR_REVIEW" } };
      state.submissions.push(s);
      state.createdSubmissions.push(body);
      return ok({ id: s.id });
    }
    if (method === "POST" && path === "/v1/reviewSubmissionItems") {
      const sid = body.data.relationships.reviewSubmission.data.id;
      (state.items[sid] ??= []).push({ appAssetLibraryVideo: { data: body.data.relationships.appAssetLibraryVideo.data } });
      state.createdItems.push(body);
      return ok({ id: "item" });
    }
    if (method === "PATCH" && (m = path.match(/^\/v1\/reviewSubmissions\/([\w-]+)$/))) {
      state.sent.push({ id: m[1], body });
      return ok({ id: m[1] });
    }
    return { status: 500, body: { errors: [{ code: "UNEXPECTED", title: `${method} ${path}` }] } };
  };
  const fetchImpl = async (url, init) => {
    const upload = new URL(url).host === UPLOAD_HOST;
    const body = init.body && !upload ? JSON.parse(init.body) : (init.body ?? null);
    const res = route(init.method, url, body);
    state.calls.push(upload ? `${init.method} upload${new URL(url).pathname}` : `${init.method} ${new URL(url).pathname}`);
    return { ok: res.status < 400, status: res.status, text: async () => (res.body === undefined ? "" : JSON.stringify(res.body)) };
  };
  return { state, client: createClient({ fetchImpl, getToken: () => "token" }) };
}

const ver = (id, versionString, appStoreState) => ({ id, attributes: { platform: "IOS", versionString, appStoreState } });
const wrote = (state) => state.calls.filter((c) => !c.startsWith("GET"));
const logger = () => {
  const lines = [];
  return { lines, log: (l) => lines.push(l) };
};

function seedVideos(state, stateOf = () => "PREPARE_FOR_SUBMISSION") {
  const map = new Map();
  for (const e of entries) {
    const v = { id: `seed${state.next++}`, attributes: { referenceName: e.referenceName, state: stateOf(e), specId: SPEC_OF[e.group] } };
    state.videos.push(v);
    map.set(e.referenceName, v.id);
  }
  return map;
}
const locId = (versionId, locale) => `loc-${versionId}-${locale}`;

test("repoPreviews lists the files in order with group and reference name", () => {
  assert.deepEqual(
    entries.map((e) => `${e.locale}/${e.folder}`),
    ["en-US/ipad-13", "en-US/iphone-6.9", "id/ipad-13", "id/iphone-6.9"],
  );
  for (const e of entries) {
    assert.equal(e.group, GROUPS[e.folder]);
    assert.equal(e.name, "01-approval.mp4");
    assert.match(e.referenceName, new RegExp(`^${e.locale} previews/${e.folder.replace(".", "\\.")}/01-approval [0-9a-f]{12}$`));
  }
  assert.equal(entries[0].group, "IPAD_13_PROFILE");
  assert.equal(entries[1].group, "IPHONE_DYNAMIC_ISLAND_LARGE_PROFILE");
  assert.equal(new Set(entries.map((e) => e.referenceName)).size, 4);
});

test("repoPreviews throws when a set is missing", () => {
  const empty = mkdtempSync(join(tmpdir(), "previews-empty-"));
  try {
    assert.throws(() => repoPreviews(empty), /missing set en-US\/iphone-6\.9/);
  } finally {
    rmSync(empty, { recursive: true, force: true });
  }
});

test("upload creates one video per file", async () => {
  const { state, client } = fakeAsc();
  const { lines, log } = logger();
  await uploadPreviews(client, APP, entries, { log, wait });
  assert.equal(state.created.length, 4);
  for (const [i, e] of entries.entries()) {
    const { attributes, relationships } = state.created[i].data;
    assert.equal(attributes.category, "APP_SCREENSHOTS_AND_PREVIEWS");
    assert.equal(attributes.previewFrameTimeCode, POSTER_FRAME);
    assert.equal(POSTER_FRAME, "00:00:05:00");
    assert.equal(attributes.referenceName, e.referenceName);
    assert.match(attributes.referenceName, /^(en-US|id) previews\/(iphone-6\.9|ipad-13)\/01-approval [0-9a-f]{12}$/);
    assert.equal(attributes.fileName, "01-approval.mp4");
    assert.equal(attributes.fileSize, statSync(e.file).size);
    assert.deepEqual(relationships.assetLibrary.data, { type: "appAssetLibraries", id: "lib1" });
  }
  assert.equal(state.patched.length, 4);
  for (const p of state.patched) {
    assert.deepEqual(p.body, { data: { type: "appAssetLibraryVideos", id: p.id, attributes: { uploaded: true } } });
    const parts = state.uploads.filter((u) => u.id === p.id);
    assert.equal(parts.length, 2);
    const fileSize = state.videos.find((v) => v.id === p.id).attributes.fileSize;
    assert.equal(parts[0].length + parts[1].length, fileSize);
    assert.ok(state.calls.lastIndexOf(`PUT upload/${p.id}`) < state.calls.indexOf(`PATCH /v1/appAssetLibraryVideos/${p.id}`));
  }
  assert.ok(!state.calls.some((c) => c.startsWith("DELETE")));
  assert.equal(lines.filter((l) => /: uploaded vid\d+ PREPARE_FOR_SUBMISSION$/.test(l)).length, 4);
});

test("upload reuses a processed video", async () => {
  const { state, client } = fakeAsc();
  const first = entries[0];
  state.videos.push({ id: "old1", attributes: { referenceName: first.referenceName, state: "PREPARE_FOR_SUBMISSION", specId: SPEC_OF[first.group] } });
  const { lines, log } = logger();
  await uploadPreviews(client, APP, entries, { log, wait });
  assert.equal(state.calls.filter((c) => c === "POST /v1/appAssetLibraryVideos").length, 3);
  assert.ok(!state.calls.includes("PUT upload/old1"));
  assert.ok(!state.calls.some((c) => c.includes("old1")));
  assert.ok(lines.includes(`${labelOf(first)}: reused old1 PREPARE_FOR_SUBMISSION`));
});

test("upload replaces a video that never finished uploading", async () => {
  const { state, client } = fakeAsc();
  const first = entries[0];
  state.videos.push({ id: "stuck1", attributes: { referenceName: first.referenceName, state: "AWAITING_UPLOAD" } });
  await uploadPreviews(client, APP, entries, { log: () => {}, wait });
  assert.ok(state.calls.includes("DELETE /v1/appAssetLibraryVideos/stuck1"));
  assert.equal(state.created.length, 4);
});

test("upload stops on FAILED", async () => {
  const { state, client } = fakeAsc({ finalState: "FAILED" });
  await assert.rejects(
    () => uploadPreviews(client, APP, entries, { log: () => {}, wait }),
    (e) => e instanceof Error && e.message.includes(labelOf(entries[0])) && e.message.includes("FAILED") && e.message.includes("BAD_CODEC"),
  );
  assert.equal(state.created.length, 1);
});

test("upload stops on a wrong spec", async () => {
  const { client } = fakeAsc({ finalSpec: "not-a-preview-spec" });
  await assert.rejects(
    () => uploadPreviews(client, APP, entries, { log: () => {}, wait }),
    (e) => e instanceof Error && e.message.includes(labelOf(entries[0])) && e.message.includes("not-a-preview-spec"),
  );
});

test("upload stops when a video stays in processing", async () => {
  let waits = 0;
  const slow = fakeAsc();
  slow.state.finalState = "UPLOAD_COMPLETE";
  await assert.rejects(
    () => uploadPreviews(slow.client, APP, entries, { log: () => {}, wait: async () => void waits++, polls: 3 }),
    /not processed after 3 checks/,
  );
  assert.equal(waits, 2);
});

test("place puts videos on the editable version", async () => {
  const { state, client } = fakeAsc({ versions: [ver("v1", "1.0", "READY_FOR_SALE"), ver("v2", "1.1", "PREPARE_FOR_SUBMISSION")] });
  const ids = seedVideos(state);
  const { ok } = await placePreviews(client, APP, entries, { log: () => {} });
  assert.equal(ok, true);
  assert.equal(state.calls.filter((c) => c === "POST /v1/appAssetLibraryPlacements").length, 4);
  for (const e of entries) {
    const p = state.createdPlacements.find((x) => x.locId === locId("v2", e.locale) && x.group === e.group);
    assert.ok(p, labelOf(e));
    assert.equal(p.type, "APP_PREVIEW");
    assert.equal(p.videoId, ids.get(e.referenceName));
  }
  assert.ok(state.createdPlacements.every((p) => p.locId.includes("-v2-")));
});

test("place refuses without an editable version", async () => {
  const { state, client } = fakeAsc({ versions: [ver("v1", "1.0", "READY_FOR_SALE"), ver("v2", "1.4.1", "WAITING_FOR_REVIEW")] });
  seedVideos(state);
  const { lines, log } = logger();
  const { ok } = await placePreviews(client, APP, entries, { log });
  assert.equal(ok, false);
  assert.deepEqual(wrote(state), []);
  assert.ok(lines.some((l) => l.includes("1.4.1 is WAITING_FOR_REVIEW")));
});

test("place --live uses only approved videos", async () => {
  const { state, client } = fakeAsc({
    versions: [ver("v1", "1.0", "READY_FOR_SALE"), ver("v2", "1.4.1", "WAITING_FOR_REVIEW"), ver("v3", "1.5", "PREPARE_FOR_SUBMISSION")],
  });
  const ids = seedVideos(state, (e) => (e.locale === "en-US" ? "APPROVED" : "PREPARE_FOR_SUBMISSION"));
  const { lines, log } = logger();
  const { ok } = await placePreviews(client, APP, entries, { live: true, log });
  assert.equal(ok, false);
  assert.equal(state.createdPlacements.length, 2);
  for (const p of state.createdPlacements) assert.ok(p.locId.startsWith("loc-v1-en-US"));
  for (const e of entries.filter((x) => x.locale === "en-US")) {
    assert.ok(state.createdPlacements.some((p) => p.videoId === ids.get(e.referenceName) && p.group === e.group));
  }
  assert.ok(lines.some((l) => l.startsWith("id ") && l.includes("is PREPARE_FOR_SUBMISSION, needs APPROVED")));
  assert.ok(lines.includes('1.4.1 is WAITING_FOR_REVIEW. When it goes live, run "place --live" again.'));
});

test("place leaves a matching group", async () => {
  const { state, client } = fakeAsc({ versions: [ver("v2", "1.1", "PREPARE_FOR_SUBMISSION")] });
  const ids = seedVideos(state);
  for (const e of entries) {
    state.placements.push({ id: `pl-${e.locale}-${e.folder}`, locId: locId("v2", e.locale), type: "APP_PREVIEW", group: e.group, videoId: ids.get(e.referenceName) });
  }
  const { lines, log } = logger();
  const { ok } = await placePreviews(client, APP, entries, { log });
  assert.equal(ok, true);
  assert.deepEqual(wrote(state), []);
  assert.equal(lines.filter((l) => l.endsWith(": already placed")).length, 4);
});

test("place keeps other placements without --replace", async () => {
  const { state, client } = fakeAsc({ versions: [ver("v2", "1.1", "PREPARE_FOR_SUBMISSION")] });
  const ids = seedVideos(state);
  const seedOther = () => {
    state.placements = entries.map((e) => ({ id: `old-${e.locale}-${e.folder}`, locId: locId("v2", e.locale), type: "APP_PREVIEW", group: e.group, videoId: "other" }));
  };
  seedOther();
  const { lines, log } = logger();
  const keep = await placePreviews(client, APP, entries, { log });
  assert.equal(keep.ok, true);
  assert.deepEqual(wrote(state), []);
  assert.equal(lines.filter((l) => l.includes("has 1 placement(s), use --replace")).length, 4);

  await placePreviews(client, APP, entries, { replace: true, log });
  const writes = wrote(state);
  assert.equal(writes.filter((c) => c.startsWith("DELETE /v1/appAssetLibraryPlacements/old-")).length, 4);
  assert.equal(writes.filter((c) => c === "POST /v1/appAssetLibraryPlacements").length, 4);
  assert.ok(writes[0].startsWith("DELETE"));
  assert.deepEqual(
    state.placements.map((p) => p.videoId).sort(),
    entries.map((e) => ids.get(e.referenceName)).sort(),
  );
});

test("submit sends the videos alone", async () => {
  const { state, client } = fakeAsc();
  const ids = seedVideos(state);
  const { lines, log } = logger();
  const res = await submitPreviews(client, APP, entries, { log });
  assert.equal(res.status, "submitted");
  assert.equal(res.count, 4);
  assert.equal(state.createdSubmissions.length, 1);
  const sub = state.createdSubmissions[0].data;
  assert.equal(sub.attributes.platform, "IOS");
  assert.deepEqual(sub.relationships.app.data, { type: "apps", id: APP });
  assert.equal(state.createdItems.length, 4);
  for (const item of state.createdItems) {
    assert.deepEqual(Object.keys(item.data.relationships).sort(), ["appAssetLibraryVideo", "reviewSubmission"]);
    assert.ok([...ids.values()].includes(item.data.relationships.appAssetLibraryVideo.data.id));
  }
  assert.deepEqual(state.sent, [{ id: res.submissionId, body: { data: { type: "reviewSubmissions", id: res.submissionId, attributes: { submitted: true } } } }]);
  assert.ok(lines.includes(`submission ${res.submissionId} sent to App Review with 4 video(s)`));
});

test("submit waits for the open library submission", async () => {
  const { state, client } = fakeAsc({
    submissions: [{ id: "rs-open", attributes: { platform: "IOS", state: "WAITING_FOR_REVIEW" } }],
    items: { "rs-open": [{ appAssetLibraryImage: { data: { id: "img1" } }, appStoreVersion: { data: null } }] },
  });
  seedVideos(state);
  await assert.rejects(
    () => submitPreviews(client, APP, entries, { log: () => {} }),
    (e) => e instanceof Error && e.message.includes("rs-open") && e.message.includes("WAITING_FOR_REVIEW"),
  );
  assert.deepEqual(wrote(state), []);
});

test("submit never adds videos to another draft", async () => {
  const { state, client } = fakeAsc({
    submissions: [{ id: "rs-draft", attributes: { platform: "IOS", state: "READY_FOR_REVIEW" } }],
    items: { "rs-draft": [{ appStoreVersion: { data: { id: "v9" } } }] },
  });
  seedVideos(state);
  await assert.rejects(
    () => submitPreviews(client, APP, entries, { log: () => {} }),
    /Draft submission rs-draft holds/,
  );
  assert.deepEqual(wrote(state), []);

  const other = fakeAsc({
    submissions: [{ id: "rs-img", attributes: { platform: "IOS", state: "READY_FOR_REVIEW" } }],
    items: { "rs-img": [{ appAssetLibraryImage: { data: { id: "img1" } } }] },
  });
  seedVideos(other.state);
  await assert.rejects(() => submitPreviews(other.client, APP, entries, { log: () => {} }), /Draft submission rs-img holds/);
  assert.deepEqual(wrote(other.state), []);

  const hidden = fakeAsc({
    submissions: [{ id: "rs-hidden", attributes: { platform: "IOS", state: "READY_FOR_REVIEW" } }],
    items: { "rs-hidden": [{ appStoreVersion: { data: null }, appAssetLibraryVideo: { data: null } }] },
  });
  seedVideos(hidden.state);
  await assert.rejects(() => submitPreviews(hidden.client, APP, entries, { log: () => {} }), /Draft submission rs-hidden holds/);
  assert.deepEqual(wrote(hidden.state), []);
});

test("submit reuses a draft that holds only repo videos", async () => {
  const { state, client } = fakeAsc({ submissions: [{ id: "rs-mine", attributes: { platform: "IOS", state: "READY_FOR_REVIEW" } }] });
  const ids = seedVideos(state);
  state.items["rs-mine"] = [{ appAssetLibraryVideo: { data: { id: ids.get(entries[0].referenceName) } } }];
  const res = await submitPreviews(client, APP, entries, { log: () => {} });
  assert.deepEqual(res, { status: "submitted", submissionId: "rs-mine", count: 4 });
  assert.equal(state.createdSubmissions.length, 0);
  assert.equal(state.createdItems.length, 3);
});

test("submit sends nothing when every video is already in review", async () => {
  const { state, client } = fakeAsc();
  seedVideos(state, () => "APPROVED");
  const res = await submitPreviews(client, APP, entries, { log: () => {} });
  assert.deepEqual(res, { status: "none" });
  assert.deepEqual(wrote(state), []);
});

test("submit asks for upload when a video is missing", async () => {
  const { state, client } = fakeAsc();
  await assert.rejects(() => submitPreviews(client, APP, entries, { log: () => {} }), (e) => e.message.includes(labelOf(entries[0])) && e.message.includes('run "upload" first (missing)'));
  assert.deepEqual(wrote(state), []);
});

test("status only reads", async () => {
  const { state, client } = fakeAsc({
    versions: [ver("v1", "1.0", "READY_FOR_SALE"), ver("v2", "1.1", "PREPARE_FOR_SUBMISSION")],
    submissions: [{ id: "rs1", attributes: { platform: "IOS", state: "WAITING_FOR_REVIEW" } }],
    items: { rs1: [{ appAssetLibraryImage: { data: { id: "img1" } } }] },
  });
  const ids = seedVideos(state);
  state.placements.push({ id: "p1", locId: locId("v1", "en-US"), type: "APP_PREVIEW", group: "IPAD_13_PROFILE", videoId: [...ids.values()][0] });
  const { lines, log } = logger();
  await previewStatus(client, APP, entries, { log });
  assert.ok(state.calls.length > 0);
  assert.ok(state.calls.every((c) => c.startsWith("GET ")), state.calls.join("\n"));
  const text = lines.join("\n");
  assert.match(text, /1\.0 is READY_FOR_SALE/);
  assert.match(text, /submission rs1: WAITING_FOR_REVIEW, without app version/);
  assert.match(text, /live 1\.0 en-US: 1 preview placement/);
  assert.match(text, /editable 1\.1 id: 0 preview placement/);
});

test("status names a video that is not uploaded", async () => {
  const { client } = fakeAsc({ versions: [ver("v1", "1.0", "READY_FOR_SALE")] });
  const { lines, log } = logger();
  await previewStatus(client, APP, entries, { log });
  assert.equal(lines.filter((l) => l.endsWith(": not uploaded")).length, 4);
});
