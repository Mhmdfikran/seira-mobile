// App preview rules from Apple "App preview specifications" (read 2026-11-30):
// H.264, up to 30 fps, 15 to 30 seconds, stereo AAC audio, up to 500 MB, up to 3 previews per set.
import { spawnSync } from "node:child_process";
import { existsSync, mkdirSync, readdirSync, readFileSync, statSync } from "node:fs";
import { dirname, join, relative, resolve } from "node:path";
import { fileURLToPath } from "node:url";

export const DEVICES = {
  iphone: { folder: "iphone-6.9", size: [886, 1920] },
  ipad: { folder: "ipad-13", size: [1200, 1600] },
  mac: { folder: "mac", size: [1920, 1080] },
};
export const LOCALES = { en: "en-US", id: "id" };
export const REQUIRED_LOCALES = ["en-US", "id"];
export const REQUIRED_FOLDERS = ["iphone-6.9", "ipad-13"];
export const MIN_SECONDS = 15;
export const MAX_SECONDS = 30;
export const MAX_PER_SET = 3;
export const MAX_BYTES = 500 * 1024 * 1024;

const here = dirname(fileURLToPath(import.meta.url));
const DEFAULT_DIR = resolve(here, "../previews");
const ms = (n) => Math.round(n * 1000) / 1000;

export function planClips(meta) {
  const marks = meta?.marks ?? [];
  if (marks.length === 0) throw new Error("no marks: the recording has no clip");
  if (marks.length % 2 !== 0) throw new Error("marks do not alternate in/out: the last mark has no pair");
  const clips = [];
  for (let i = 0; i < marks.length; i += 2) {
    const a = marks[i];
    const b = marks[i + 1];
    if (a.name !== "in" || b.name !== "out") {
      throw new Error(`marks do not alternate in/out at mark ${i + 1}: got "${a.name}" then "${b.name}"`);
    }
    if (!(b.at > a.at)) throw new Error(`clip ${clips.length + 1}: out is not after in`);
    const start = ms(a.at - meta.recordingStart);
    if (start < 0) throw new Error(`clip ${clips.length + 1}: starts before the recording`);
    const clip = { start, end: ms(b.at - meta.recordingStart) };
    if (b.hold !== undefined) {
      if (!(Number.isFinite(b.hold) && b.hold > 0 && b.hold <= 3)) {
        throw new Error(`clip ${clips.length + 1}: hold must be more than 0 and at most 3 seconds`);
      }
      clip.hold = ms(b.hold);
    }
    clips.push(clip);
  }
  return clips;
}

export const clipLength = (c) => ms(c.end - c.start + (c.hold ?? 0));
export const clipTotal = (clips) => ms(clips.reduce((sum, c) => sum + clipLength(c), 0));

export function buildEncodeArgs({ input, output, clips, width, height, bitrate }) {
  const n = clips.length;
  const labels = clips.map((_, k) => `[s${k}]`).join("");
  const base = "[0:v]tpad=stop_mode=clone:stop_duration=10,fps=30";
  const head = n === 1 ? `${base}[s0]` : `${base},split=${n}${labels}`;
  const trims = clips.map(
    (c, k) =>
      `[s${k}]trim=start=${c.start}:end=${c.end},setpts=PTS-STARTPTS` +
      (c.hold ? `,tpad=stop_mode=clone:stop_duration=${c.hold}` : "") +
      `[c${k}]`,
  );
  const joined = clips.map((_, k) => `[c${k}]`).join("");
  const tail =
    `${joined}concat=n=${n}:v=1:a=0,` +
    `scale=${width}:${height}:force_original_aspect_ratio=increase:flags=lanczos,` +
    `crop=${width}:${height},setsar=1,format=yuv420p[v]`;
  const filter = [head, ...trims, tail].join(";");
  const rate = bitrate
    ? ["-b:v", bitrate, "-maxrate", "12M", "-bufsize", "24M"]
    : ["-crf", "16", "-maxrate", "12M", "-bufsize", "24M"];
  return [
    "-hide_banner", "-loglevel", "error", "-y",
    "-i", input,
    "-f", "lavfi", "-i", "anullsrc=channel_layout=stereo:sample_rate=48000",
    "-filter_complex", filter,
    "-map", "[v]", "-map", "1:a",
    "-c:v", "libx264", "-profile:v", "high", "-level:v", "4.0", "-pix_fmt", "yuv420p", "-r", "30", "-preset", "slow",
    ...rate,
    "-c:a", "aac", "-b:a", "256k", "-ar", "48000", "-ac", "2",
    "-t", String(clipTotal(clips)),
    "-movflags", "+faststart",
    output,
  ];
}

const fraction = (text) => {
  const [a, b] = String(text).split("/").map(Number);
  if (!b) return null;
  return a / b;
};

export function checkProbe(probe, { file, size }) {
  const problems = [];
  const streams = probe?.streams ?? [];
  const videos = streams.filter((s) => s.codec_type === "video");
  const audios = streams.filter((s) => s.codec_type === "audio");
  if (videos.length !== 1) problems.push(`need exactly 1 video stream, found ${videos.length}`);
  else {
    const v = videos[0];
    if (v.codec_name !== "h264") problems.push(`video codec is ${v.codec_name}, need h264`);
    if (!["High", "Main", "Constrained Baseline", "Baseline"].includes(v.profile)) {
      problems.push(`video profile is ${v.profile}, need High, Main or Baseline`);
    }
    if (!(v.level <= 40)) problems.push(`video level is ${v.level}, need 40 or lower`);
    if (v.width !== size[0] || v.height !== size[1]) {
      problems.push(`size is ${v.width}x${v.height}, need ${size[0]}x${size[1]}`);
    }
    if (v.pix_fmt !== "yuv420p") problems.push(`pixel format is ${v.pix_fmt}, need yuv420p`);
    for (const key of ["r_frame_rate", "avg_frame_rate"]) {
      const fps = fraction(v[key]);
      if (fps !== null && fps > 30) problems.push(`${key} is ${ms(fps)}, need 30 or lower`);
    }
  }
  const duration = Number(probe?.format?.duration);
  if (!(duration >= MIN_SECONDS && duration <= MAX_SECONDS)) {
    problems.push(`duration is ${duration}s, need ${MIN_SECONDS} to ${MAX_SECONDS}s`);
  }
  if (audios.length !== 1) problems.push(`need exactly 1 audio stream, found ${audios.length}`);
  else {
    const a = audios[0];
    if (a.codec_name !== "aac") problems.push(`audio codec is ${a.codec_name}, need aac`);
    if (a.channels !== 2) problems.push(`audio has ${a.channels} channels, need 2`);
    if (![44100, 48000].includes(Number(a.sample_rate))) {
      problems.push(`audio sample rate is ${a.sample_rate}, need 44100 or 48000`);
    }
  }
  const bytes = Number(probe?.format?.size);
  if (bytes > MAX_BYTES) problems.push(`file is ${Math.round(bytes / 1048576)} MB, need 500 MB or less`);
  return problems;
}

const isVideo = (name) => /\.(mp4|mov)$/i.test(name);
const dirs = (p) => readdirSync(p, { withFileTypes: true }).filter((e) => e.isDirectory()).map((e) => e.name).sort();

export function checkTree(dir, required = { locales: REQUIRED_LOCALES, folders: REQUIRED_FOLDERS }) {
  const known = new Set(Object.values(DEVICES).map((d) => d.folder));
  const files = [];
  const problems = [];
  const found = new Set();
  if (existsSync(dir)) {
    for (const locale of dirs(dir)) {
      for (const folder of dirs(join(dir, locale))) {
        const where = `${locale}/${folder}`;
        if (!known.has(folder)) {
          problems.push(`${where}: unknown folder`);
          continue;
        }
        const names = readdirSync(join(dir, locale, folder)).filter(isVideo).sort();
        for (const name of names) files.push({ locale, folder, rel: `${where}/${name}`, abs: join(dir, locale, folder, name) });
        if (names.length > 0) found.add(where);
        if (names.length > MAX_PER_SET) problems.push(`${where}: ${names.length} previews, Apple allows ${MAX_PER_SET}`);
      }
    }
  }
  for (const locale of required.locales) {
    for (const folder of required.folders) {
      if (!found.has(`${locale}/${folder}`)) problems.push(`missing set ${locale}/${folder}`);
    }
  }
  return { files, problems };
}

const sizeForFolder = (folder) => Object.values(DEVICES).find((d) => d.folder === folder).size;

function probeFile(file) {
  const r = spawnSync(
    process.env.FFPROBE || "ffprobe",
    ["-v", "error", "-print_format", "json", "-show_format", "-show_streams", file],
    { encoding: "utf8", maxBuffer: 16 * 1024 * 1024 },
  );
  if (r.status !== 0) throw new Error(`ffprobe failed: ${(r.stderr || r.error?.message || "").trim()}`);
  return JSON.parse(r.stdout);
}

function checkFiles(dir, files) {
  let failed = false;
  for (const f of files) {
    let probe;
    try {
      probe = probeFile(f.abs);
    } catch (e) {
      console.log(`FAIL ${f.rel}: ${e.message}`);
      failed = true;
      continue;
    }
    const problems = checkProbe(probe, { file: f.rel, size: sizeForFolder(f.folder) });
    if (problems.length > 0) {
      console.log(`FAIL ${f.rel}: ${problems.join("; ")}`);
      failed = true;
      continue;
    }
    const v = probe.streams.find((s) => s.codec_type === "video");
    console.log(`ok ${f.rel} ${v.width}x${v.height} ${Number(probe.format.duration).toFixed(1)}s ${ms(fraction(v.avg_frame_rate))}fps`);
  }
  return !failed;
}

function check(dir) {
  const { files, problems } = checkTree(dir);
  const okFiles = checkFiles(dir, files);
  for (const p of problems) console.log(`FAIL ${p}`);
  return okFiles && problems.length === 0;
}

function option(flags, name) {
  const i = flags.indexOf(name);
  return i === -1 ? undefined : flags[i + 1];
}

function encode(rawDir, flags) {
  const out = resolve(option(flags, "--out") ?? DEFAULT_DIR);
  const only = option(flags, "--only");
  const bitrate = option(flags, "--bitrate");
  const names = readdirSync(rawDir)
    .filter((n) => /^(iphone|ipad)-(en|id)\.json$/.test(n))
    .map((n) => n.replace(/\.json$/, ""))
    .filter((n) => !only || n === only)
    .sort();
  if (names.length === 0) {
    console.log(`no recordings found in ${rawDir}`);
    return false;
  }
  let failed = false;
  const written = [];
  for (const name of names) {
    const [device, lang] = name.split("-");
    const json = join(rawDir, `${name}.json`);
    try {
      const meta = JSON.parse(readFileSync(json, "utf8"));
      const mov = join(rawDir, meta.video ?? `${name}.mov`);
      if (!existsSync(mov)) throw new Error(`missing ${relative(rawDir, mov)}`);
      const clips = planClips(meta);
      clips.forEach((c, k) => console.log(`${name} clip ${k + 1}: ${clipLength(c)}s${c.hold ? ` (hold ${c.hold}s)` : ""}`));
      const total = clipTotal(clips);
      console.log(`${name} total: ${total}s`);
      if (total < MIN_SECONDS || total > MAX_SECONDS) {
        throw new Error(`total ${total}s is outside ${MIN_SECONDS} to ${MAX_SECONDS}s`);
      }
      const { folder, size } = DEVICES[device];
      const dir = join(out, LOCALES[lang], folder);
      mkdirSync(dir, { recursive: true });
      const output = join(dir, "01-approval.mp4");
      const args = buildEncodeArgs({ input: mov, output, clips, width: size[0], height: size[1], bitrate });
      const r = spawnSync(process.env.FFMPEG || "ffmpeg", args, { stdio: ["ignore", "inherit", "inherit"] });
      if (r.status !== 0) throw new Error(`ffmpeg failed with status ${r.status ?? r.error?.message}`);
      written.push({ locale: LOCALES[lang], folder, rel: relative(out, output), abs: output });
    } catch (e) {
      console.log(`FAIL ${json}: ${e.message}`);
      failed = true;
    }
  }
  return checkFiles(out, written) && !failed;
}

if (import.meta.url === `file://${process.argv[1]}`) {
  const [cmd, ...rest] = process.argv.slice(2);
  const positional = rest.filter((a, i) => !a.startsWith("--") && !(i > 0 && rest[i - 1].startsWith("--")));
  if (cmd === "encode" && positional[0]) {
    process.exit(encode(positional[0], rest) ? 0 : 1);
  } else if (cmd === "check") {
    process.exit(check(resolve(positional[0] ?? DEFAULT_DIR)) ? 0 : 1);
  } else {
    console.log("usage: previews.mjs encode <rawDir> [--out <dir>] [--only <device-lang>] [--bitrate <rate>] | check [dir]");
    process.exit(2);
  }
}
