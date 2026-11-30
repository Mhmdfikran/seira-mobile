"""Write <device>-<lang>.json for previews.mjs from one recording of StorePreviewVideoUITests.

Usage: collect-preview-marks.py <exported attachments dir> <record log> <device> <video file name> <out dir>

The record log has one line per stderr line of `simctl io recordVideo`, each prefixed with
the Unix time it was read. The recording starts at the line that says "Recording started".
"""

import json
import os
import re
import sys


def recording_start(log_path):
    first = None
    with open(log_path) as log:
        for line in log:
            stamp, _, text = line.partition(" ")
            try:
                at = float(stamp)
            except ValueError:
                continue
            if first is None:
                first = at
            if "recording started" in text.lower():
                return at
    if first is None:
        raise SystemExit(f"{log_path} has no timed line")
    print(f"{log_path} has no 'Recording started' line; the first line is the start", file=sys.stderr)
    return first


def marks(raw, device):
    found = {}
    manifest = json.load(open(os.path.join(raw, "manifest.json")))
    for test in manifest:
        for item in test.get("attachments", []):
            name = os.path.splitext(item["suggestedHumanReadableName"])[0]
            name = re.sub(r"_\d+_[0-9A-Fa-f-]{36}$", "", name)
            match = re.fullmatch(rf"mark-{re.escape(device)}-([a-z]+)-(in|out)", name)
            if not match:
                continue
            with open(os.path.join(raw, item["exportedFileName"])) as value:
                at = float(value.read().strip())
            found.setdefault(match.group(1), []).append({"name": match.group(2), "at": at})
    return found


def main(raw, log_path, device, video, out):
    start = recording_start(log_path)
    by_language = marks(raw, device)
    if not by_language:
        raise SystemExit(f"No mark-{device}-* attachment in {raw}")
    for language, items in sorted(by_language.items()):
        items.sort(key=lambda mark: mark["at"])
        path = os.path.join(out, f"{device}-{language}.json")
        with open(path, "w") as target:
            json.dump({"video": video, "recordingStart": start, "marks": items}, target, indent=2)
            target.write("\n")
        print(path, [round(mark["at"] - start, 2) for mark in items])
    return 0


if __name__ == "__main__":
    sys.exit(main(*sys.argv[1:6]))
