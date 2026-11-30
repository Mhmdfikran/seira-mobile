import assert from "node:assert/strict";
import { test } from "node:test";
import { buildEncodeArgs, checkProbe, planClips } from "./previews.mjs";

const meta = (marks, recordingStart = 1000) => ({ recordingStart, marks });
const m = (name, at) => ({ name, at });

test("planClips pairs marks into clips", () => {
  const clips = planClips(meta([m("in", 1005.5), m("out", 1014), m("in", 1020.1234), m("out", 1030)]));
  assert.deepEqual(clips, [
    { start: 5.5, end: 14 },
    { start: 20.123, end: 30 },
  ]);
});

test("planClips rejects marks that do not alternate", () => {
  assert.throws(() => planClips(meta([m("in", 1001), m("in", 1002), m("out", 1003), m("out", 1004)])), /alternate/);
  assert.throws(() => planClips(meta([m("in", 1001)])), /alternate/);
});

test("planClips rejects out before in and a start before the recording", () => {
  assert.throws(() => planClips(meta([m("in", 1010), m("out", 1005)])), /not after/);
  assert.throws(() => planClips(meta([m("in", 999), m("out", 1005)])), /before the recording/);
});

test("planClips keeps a hold on the out mark", () => {
  const clips = planClips(meta([m("in", 1001), { name: "out", at: 1005, hold: 1.5 }, m("in", 1005), m("out", 1009)]));
  assert.deepEqual(clips, [
    { start: 1, end: 5, hold: 1.5 },
    { start: 5, end: 9 },
  ]);
  assert.throws(() => planClips(meta([m("in", 1001), { name: "out", at: 1005, hold: 0 }])), /hold/);
  assert.throws(() => planClips(meta([m("in", 1001), { name: "out", at: 1005, hold: 4 }])), /hold/);
});

test("planClips rejects an empty list", () => {
  assert.throws(() => planClips(meta([])), /no clip/);
});

const args = (extra = {}) =>
  buildEncodeArgs({
    input: "in.mov",
    output: "out.mp4",
    clips: [{ start: 5.5, end: 14 }, { start: 20, end: 30 }],
    width: 886,
    height: 1920,
    ...extra,
  });
const at = (list, flag) => list[list.indexOf(flag) + 1];

test("buildEncodeArgs builds the filter graph", () => {
  const filter = at(args(), "-filter_complex");
  assert.ok(filter.indexOf("fps=30") < filter.indexOf("trim="));
  assert.ok(filter.startsWith("[0:v]tpad=stop_mode=clone:stop_duration=10,fps=30,split=2[s0][s1]"));
  assert.equal(filter.match(/trim=/g).length, 2);
  assert.ok(filter.includes("[s0]trim=start=5.5:end=14,setpts=PTS-STARTPTS[c0]"));
  assert.ok(filter.includes("concat=n=2:v=1:a=0"));
  assert.ok(filter.includes("scale=886:1920:force_original_aspect_ratio=increase:flags=lanczos,crop=886:1920,setsar=1,format=yuv420p"));
});

test("buildEncodeArgs uses no split for one clip", () => {
  const filter = at(args({ clips: [{ start: 1, end: 20 }] }), "-filter_complex");
  assert.ok(!filter.includes("split"));
  assert.ok(filter.includes("[s0]trim=start=1:end=20"));
});

test("buildEncodeArgs adds silent audio and the codec options", () => {
  const list = args();
  assert.ok(list.some((a) => a.startsWith("anullsrc=")));
  assert.equal(at(list, "-level:v"), "4.0");
  assert.equal(at(list, "-c:a"), "aac");
  assert.equal(at(list, "-b:a"), "256k");
  assert.equal(at(list, "-r"), "30");
});

test("buildEncodeArgs picks the rate control", () => {
  assert.equal(at(args(), "-crf"), "16");
  assert.ok(!args().includes("-b:v"));
  const list = args({ bitrate: "10M" });
  assert.equal(at(list, "-b:v"), "10M");
  assert.ok(!list.includes("-crf"));
});

test("buildEncodeArgs limits the output to the clip total", () => {
  assert.equal(at(args(), "-t"), "18.5");
});

test("buildEncodeArgs holds the last frame of a clip", () => {
  const list = args({ clips: [{ start: 5.5, end: 14, hold: 1.5 }, { start: 14, end: 20 }] });
  const filter = at(list, "-filter_complex");
  assert.ok(filter.includes("[s0]trim=start=5.5:end=14,setpts=PTS-STARTPTS,tpad=stop_mode=clone:stop_duration=1.5[c0]"));
  assert.ok(filter.includes("[s1]trim=start=14:end=20,setpts=PTS-STARTPTS[c1]"));
  assert.equal(at(list, "-t"), "16");
});

const good = () => ({
  streams: [
    { codec_type: "video", codec_name: "h264", profile: "High", level: 40, width: 886, height: 1920, pix_fmt: "yuv420p", r_frame_rate: "30/1", avg_frame_rate: "30/1" },
    { codec_type: "audio", codec_name: "aac", channels: 2, sample_rate: "48000" },
  ],
  format: { duration: "20.0", size: "5000000" },
});
const run = (change) => {
  const probe = good();
  change?.(probe);
  return checkProbe(probe, { file: "x.mp4", size: [886, 1920] });
};

test("checkProbe passes a good file", () => {
  assert.deepEqual(run(), []);
  assert.deepEqual(run((p) => { p.streams[0].r_frame_rate = "30000/1001"; p.streams[0].avg_frame_rate = "0/0"; }), []);
});

test("checkProbe rejects video problems", () => {
  assert.equal(run((p) => { p.streams[0].r_frame_rate = "60/1"; }).length, 1);
  assert.equal(run((p) => { p.streams[0].avg_frame_rate = "60/1"; }).length, 1);
  assert.equal(run((p) => { p.streams[0].height = 1918; }).length, 1);
  assert.equal(run((p) => { p.streams[0].level = 41; }).length, 1);
  assert.equal(run((p) => { p.streams[0].profile = "High 10"; }).length, 1);
});

test("checkProbe rejects a wrong duration", () => {
  assert.equal(run((p) => { p.format.duration = "14"; }).length, 1);
  assert.equal(run((p) => { p.format.duration = "31"; }).length, 1);
  assert.deepEqual(run((p) => { p.format.duration = "15"; }), []);
  assert.deepEqual(run((p) => { p.format.duration = "30"; }), []);
});

test("checkProbe rejects missing or wrong audio", () => {
  assert.equal(run((p) => { p.streams.pop(); }).length, 1);
  assert.equal(run((p) => { p.streams[1].channels = 1; }).length, 1);
  assert.equal(run((p) => { p.streams[1].sample_rate = "22050"; }).length, 1);
});

test("checkProbe rejects a file over 500 MB", () => {
  assert.equal(run((p) => { p.format.size = String(501 * 1024 * 1024); }).length, 1);
});
