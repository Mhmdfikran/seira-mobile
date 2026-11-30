import assert from "node:assert/strict";
import { test } from "node:test";
import { captionTexts, safeAreaProblems, textProblems } from "./asset-rules.mjs";

const hit = (text, rule) => assert.ok(textProblems(text).includes(rule), `${text} should break ${rule}`);
const clean = (text) => assert.deepEqual(textProblems(text), [], text);

test("price", () => {
  hit("Only $4.99 a month", "price");
  hit("Hanya Rp 15.000", "price");
  hit("Pay 5 USD", "price");
  hit("Free to try", "price");
  hit("Gratis selamanya", "price");
  clean("Answer your bots");
  clean("Freedom to reply");
  clean("Rpm 3 dial");
});

test("discount", () => {
  hit("Save 50% today", "discount");
  hit("Diskon besar", "discount");
  hit("Big sale", "discount");
  hit("Promo akhir tahun", "discount");
  clean("Fifty percent of your day");
  clean("Salesforce, no, it is a name");
});

test("url", () => {
  hit("Visit https://seira.example", "url");
  hit("See www.seira.dev", "url");
  hit("seira.app is live", "url");
  hit("Kunjungi seira.id", "url");
  clean("Version 1.4 is here.");
  clean("Open the .app bundle");
});

test("copyright", () => {
  hit("Seira ©", "copyright");
  hit("Seira™", "copyright");
  hit("(c) Seira", "copyright");
  hit("All copyright kept", "copyright");
  clean("A copy of your reply");
});

test("apple-award", () => {
  hit("Editors' Choice", "apple-award");
  hit("Editor's Choice", "apple-award");
  hit("Editors Choice", "apple-award");
  hit("App of the Day", "apple-award");
  hit("Game of the Day", "apple-award");
  hit("Apple Design Award", "apple-award");
  clean("Choice of the editor view");
  clean("An app for your day");
});

test("unverified-claim", () => {
  hit("The #1 bot app", "unverified-claim");
  hit("No. 1 choice", "unverified-claim");
  hit("Number one", "unverified-claim");
  hit("The best way", "unverified-claim");
  hit("Award winning", "unverified-claim");
  hit("Aplikasi terbaik", "unverified-claim");
  hit("Nomor satu", "unverified-claim");
  hit("Penghargaan", "unverified-claim");
  clean("Bestow a name");
  clean("Works offline");
  clean("Open the office door");
  clean("Item #12 of the list");
});

test("other-platform", () => {
  hit("Also on Android", "other-platform");
  hit("Get it on Google Play", "other-platform");
  hit("For Windows", "other-platform");
  hit("Huawei AppGallery", "other-platform");
  hit("Samsung phones", "other-platform");
  clean("Your Mac and your iPhone");
  clean("Windowsill plants");
});

test("captionTexts reads all three caption shapes", () => {
  const shots = {
    shots: [
      { id: "a", title: { "en-US": "One\n{two}", id: "Satu" }, sub: { "en-US": "Sub", id: "Sub id" } },
      { id: "b", title: { iphone: { "en-US": "T1" }, ipad: { id: "T2" } }, sub: {} },
      { id: "c", title: { "en-US": "T" }, sub: { "en-US": "S", mac: { "en-US": "S mac", id: "S mac id" } } },
    ],
  };
  const creatives = { assets: [{ id: "h", title: { text: { "en-US": "Head" } } }, { id: "x" }] };
  const got = captionTexts(shots, creatives);
  const find = (where) => got.find((g) => g.where === where)?.text;
  assert.equal(find("a title en-US"), "One\ntwo");
  assert.equal(find("a sub id"), "Sub id");
  assert.equal(find("b title iphone en-US"), "T1");
  assert.equal(find("b title ipad id"), "T2");
  assert.equal(find("c sub mac id"), "S mac id");
  assert.equal(find("c sub en-US"), "S");
  assert.equal(find("h title en-US"), "Head");
  assert.equal(got.length, 11);
});

const crops = { c: { box: [0, 0, 100, 50] } };
const base = { size: [1000, 1000], safe: [200, 200, 600, 400] };
const noHead = () => {
  throw new Error("no head expected");
};

test("safeAreaProblems", () => {
  const inside = { ...base, layers: [{ crop: "c", x: 250, y: 250, width: 300 }] };
  assert.deepEqual(safeAreaProblems(inside, crops, noHead), []);

  const outside = { ...base, layers: [{ crop: "c", x: 150, y: 250, width: 700 }] };
  const p = safeAreaProblems(outside, crops, noHead);
  assert.equal(p.length, 1);
  assert.match(p[0], /layer 1 \(crop c\)/);
  assert.match(p[0], /50 px past left/);
  assert.match(p[0], /50 px past right/);
  assert.doesNotMatch(p[0], /top|bottom/);

  const perLocale = { c: { box: { "en-US": [0, 0, 100, 50], id: [0, 0, 100, 130] } } };
  const tall = { ...base, layers: [{ crop: "c", x: 250, y: 250, width: 300 }] };
  const q = safeAreaProblems(tall, perLocale, noHead);
  assert.equal(q.length, 1);
  assert.match(q[0], /40 px past bottom/);

  const dim = { ...base, layers: [{ crop: "c", x: 0, y: 0, width: 900, dim: true }] };
  assert.deepEqual(safeAreaProblems(dim, crops, noHead), []);

  const title = { ...base, layers: [], title: { top: 150, width: 800, size: 100, text: { "en-US": "A\nB" } } };
  const t = safeAreaProblems(title, crops, noHead);
  assert.equal(t.length, 1);
  assert.match(t[0], /^title/);
  assert.match(t[0], /100 px past left/);
  assert.match(t[0], /50 px past top/);
});
