// Store image rules from Apple "App Store asset best practices" and the creative asset
// specifications (read 2026-11-30): caption text rules and the art safe area check.
import { readFileSync } from "node:fs";
import { inflateSync } from "node:zlib";

const L = "\\p{L}\\p{N}";
const word = (alt) => new RegExp(`(?<![${L}])(?:${alt})(?![${L}])`, "iu");
const CUR = "[$€£¥₹]";
const CODE = "usd|eur|idr|gbp|jpy|aud|sgd";

const RULES = [
  ["price", [
    new RegExp(`${CUR}\\s?\\d|\\d\\s?${CUR}`, "u"),
    new RegExp(`(?<![${L}])(?:${CODE})\\s?\\d|\\d\\s?(?:${CODE})(?![${L}])`, "iu"),
    /(?<![\p{L}\p{N}])rp\.?\s?\d/iu,
    word("free|gratis"),
  ]],
  ["discount", [/\d\s?%/, word("discounts?|diskon|sale|promo")]],
  ["url", [
    /https?:\/\//i,
    /(?<![\p{L}\p{N}])www\./iu,
    /(?<![\p{L}\p{N}-])[\p{L}\p{N}-]+\.(?:com|id|io|app|net|org)(?![\p{L}\p{N}])/iu,
  ]],
  ["copyright", [/[©®™]/, /\(c\)/i, word("copyright")]],
  ["apple-award", [
    /editor(?:s['’]|['’]s|s)?\s+choice/i,
    word("app\\s+of\\s+the\\s+day|game\\s+of\\s+the\\s+day|apple\\s+design\\s+awards?"),
  ]],
  ["unverified-claim", [
    /#\s?1(?!\d)/,
    word("no\\.?\\s?1|number\\s+one|nomor\\s+(?:satu|1)"),
    word("best|awards?|award-winning|terbaik|penghargaan"),
  ]],
  ["other-platform", [
    word("android|google\\s+play|play\\s+store|windows|huawei|samsung|microsoft|amazon\\s+appstore|app\\s?gallery"),
  ]],
];

export function textProblems(text) {
  return RULES.filter(([, patterns]) => patterns.some((p) => p.test(text))).map(([name]) => name);
}

function walk(value, path, out) {
  if (typeof value === "string") out.push({ path, text: value });
  else if (value && typeof value === "object") for (const [k, v] of Object.entries(value)) walk(v, [...path, k], out);
}

export function captionTexts(shots, creatives) {
  const out = [];
  const add = (id, field, value) => {
    const found = [];
    walk(value, [], found);
    for (const { path, text } of found) {
      out.push({ where: [id, field, ...path].join(" "), text: text.replace(/[{}]/g, "") });
    }
  };
  for (const shot of shots?.shots ?? []) {
    add(shot.id, "title", shot.title);
    add(shot.id, "sub", shot.sub);
  }
  for (const asset of creatives?.assets ?? []) {
    if (asset.title) add(asset.id, "title", asset.title.text);
  }
  return out;
}

function decodePng(file) {
  const b = readFileSync(file);
  if (b.readUInt32BE(0) !== 0x89504e47) throw new Error(`${file} is not a PNG file`);
  const width = b.readUInt32BE(16);
  const height = b.readUInt32BE(20);
  const depth = b[24];
  const colorType = b[25];
  const interlace = b[28];
  if (depth !== 8 || interlace !== 0 || (colorType !== 6 && colorType !== 4)) {
    throw new Error(`${file}: need 8-bit RGBA or gray+alpha without interlace, got depth ${depth}, color type ${colorType}, interlace ${interlace}`);
  }
  const bpp = colorType === 6 ? 4 : 2;
  const chunks = [];
  for (let p = 8; p < b.length; ) {
    const len = b.readUInt32BE(p);
    if (b.toString("latin1", p + 4, p + 8) === "IDAT") chunks.push(b.subarray(p + 8, p + 8 + len));
    p += 12 + len;
  }
  const raw = inflateSync(Buffer.concat(chunks));
  const stride = width * bpp;
  const px = Buffer.alloc(stride * height);
  for (let y = 0; y < height; y++) {
    const filter = raw[y * (stride + 1)];
    const src = y * (stride + 1) + 1;
    const row = y * stride;
    for (let i = 0; i < stride; i++) {
      const a = i >= bpp ? px[row + i - bpp] : 0;
      const up = y > 0 ? px[row - stride + i] : 0;
      const c = i >= bpp && y > 0 ? px[row - stride + i - bpp] : 0;
      let v = raw[src + i];
      if (filter === 1) v += a;
      else if (filter === 2) v += up;
      else if (filter === 3) v += (a + up) >> 1;
      else if (filter === 4) {
        const pa = Math.abs(up - c);
        const pb = Math.abs(a - c);
        const pc = Math.abs(a + up - 2 * c);
        v += pa <= pb && pa <= pc ? a : pb <= pc ? up : c;
      } else if (filter !== 0) throw new Error(`${file}: bad row filter ${filter}`);
      px[row + i] = v & 255;
    }
  }
  return { width, height, bpp, px };
}

// Box of the pixels with alpha above 16, in source pixels: [x, y, w, h]. null box when none.
export function opaqueBox(pngPath) {
  const { width, height, bpp, px } = decodePng(pngPath);
  let x0 = width, y0 = height, x1 = -1, y1 = -1;
  for (let y = 0; y < height; y++) {
    for (let x = 0; x < width; x++) {
      if (px[(y * width + x) * bpp + bpp - 1] > 16) {
        if (x < x0) x0 = x;
        if (x > x1) x1 = x;
        if (y < y0) y0 = y;
        if (y > y1) y1 = y;
      }
    }
  }
  return { box: x1 < 0 ? null : [x0, y0, x1 - x0 + 1, y1 - y0 + 1], width, height };
}

export function safeAreaProblems(asset, crops, headPath) {
  const [W] = asset.size;
  const [sx, sy, sw, sh] = asset.safe;
  const boxes = [];
  asset.layers.forEach((layer, i) => {
    if (layer.dim) return;
    if (layer.crop) {
      const box = crops[layer.crop].box;
      for (const [, , bw, bh] of Array.isArray(box) ? [box] : Object.values(box)) {
        boxes.push([`layer ${i + 1} (crop ${layer.crop})`, layer.x, layer.y, layer.width, bh * (layer.width / bw)]);
      }
    } else if (layer.head) {
      const { box, width } = opaqueBox(headPath(layer.head));
      const k = layer.size / width;
      if (box) boxes.push([`layer ${i + 1} (head ${layer.head})`, layer.x + box[0] * k, layer.y + box[1] * k, box[2] * k, box[3] * k]);
    }
  });
  if (asset.title) {
    const t = asset.title;
    const lines = Math.max(...Object.values(t.text).map((s) => s.split("\n").length));
    boxes.push(["title", (W - t.width) / 2, t.top, t.width, lines * t.size * 1.04]);
  }
  const problems = [];
  for (const [name, x, y, w, h] of boxes) {
    const sides = [
      ["left", sx - x],
      ["right", x + w - (sx + sw)],
      ["top", sy - y],
      ["bottom", y + h - (sy + sh)],
    ].filter(([, d]) => d > 0.5);
    if (sides.length) problems.push(`${name} is outside the safe area: ${sides.map(([s, d]) => `${Math.round(d)} px past ${s}`).join(", ")}`);
  }
  return problems;
}
