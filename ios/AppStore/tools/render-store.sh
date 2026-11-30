#!/usr/bin/env bash
# Draws the App Store screenshots (frames/shots.json) and creative assets (frames/creatives.json)
# from raw/. Run from the repository root on a build host, inside a memory cap:
#   systemd-run --user --scope -q -p MemoryMax=4G -p MemorySwapMax=0 bash ios/AppStore/tools/render-store.sh [filter]
# A filter draws only the pages whose name holds it, for example "creative" or "iphone-duo".
# SAFE=<dir> draws the creative assets with their art safe area into <dir> instead of frames/.
# Needs node, chromium (or CHROMIUM=<path>), and python3 with Pillow.
# Prints ok or FAIL for each image and exits 1 when one fails.
set -euo pipefail
cd "$(dirname "$0")/.."
CHROMIUM=${CHROMIUM:-chromium}
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

FILTER=${1:-}
SAFE=${SAFE:-}
if [ -n "$SAFE" ]; then
  node tools/compose-creative.mjs "$work/pages" --safe >/dev/null
  echo "[]" > "$work/pages/pages.json"
else
  node tools/compose.mjs "$work/pages" "$FILTER" >/dev/null
  node tools/compose-creative.mjs "$work/pages" "$FILTER" >/dev/null
fi
python3 -I - "$work" "$CHROMIUM" "$FILTER" "$SAFE" <<'PY'
import json, os, subprocess, sys
from PIL import Image, ImageChops, ImageDraw, ImageFilter

work, chromium, only, safe = sys.argv[1:5]
pages = []
for list_name in ("pages.json", "creative-pages.json"):
    pages += json.load(open(os.path.join(work, "pages", list_name)))
pages = [p for p in pages if only in p["name"]]
if safe:
    for p in pages:
        p["target"] = os.path.join(safe, p["name"] + ".png")
if not pages:
    print("FAIL no page matches the filter")
    sys.exit(1)
BACKDROP = (20, 10, 22)
WINDOW = (17, 17, 19)


def exact(im, colour):
    r, g, b = ImageChops.difference(im, Image.new("RGB", im.size, colour)).split()
    return ImageChops.lighter(ImageChops.lighter(r, g), b).point(lambda v: 255 if v == 0 else 0)


def solid(mask):
    # True for a full 16x16 grid block, or for any 15x15 square at any position.
    # BoxBlur(7) averages each 15x15 square, so only a square of pure pixels stays at 255.
    if mask.reduce(16).getextrema()[1] == 255:
        return True
    return mask.filter(ImageFilter.BoxBlur(7)).getextrema()[1] == 255


def holes(im, boxes):
    # Headless Chromium can skip a raster tile and fill it with the background of its layer.
    # The night plate covers the whole page, so a block of pure backdrop is a skipped tile.
    # The .window layer also spans the window shadow. Outside every window and card box,
    # a block of pure window background is a skipped tile of that layer.
    masks = [exact(im, BACKDROP)]
    if boxes is not None:
        window = exact(im, WINDOW)
        draw = ImageDraw.Draw(window)
        for x, y, w, h in boxes:
            draw.rectangle([x, y, x + w - 1, y + h - 1], fill=0)
        masks.append(window)
    return any(solid(m) for m in masks)


failed = False
for p in pages:
    html = os.path.join(work, "pages", p["name"] + ".html")
    shot = os.path.join(work, p["name"] + ".png")
    try:
        for attempt in range(3):
            subprocess.run([
                chromium, "--headless=new", "--no-sandbox", "--disable-gpu", "--hide-scrollbars",
                "--allow-file-access-from-files", "--force-device-scale-factor=1",
                "--run-all-compositor-stages-before-draw",
                "--virtual-time-budget=4000", f"--window-size={p['width']},{p['height']}",
                f"--screenshot={shot}", "file://" + html,
            ], check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=180)
            im = Image.open(shot).convert("RGBA")
            # App Store Connect wants a PNG with no alpha channel.
            flat = Image.new("RGB", im.size, BACKDROP)
            flat.paste(im, mask=im.split()[-1])
            if not holes(flat, p.get("boxes")):
                break
        os.makedirs(os.path.dirname(p["target"]), exist_ok=True)
        flat.save(p["target"], optimize=True)
        size = os.path.getsize(p["target"])
        whole = not holes(flat, p.get("boxes"))
        ok = flat.size == (p["width"], p["height"]) and flat.mode == "RGB" and whole
        detail = f"{flat.size[0]}x{flat.size[1]} {flat.mode} {size // 1024} KB" + ("" if whole else " has unpainted tiles")
    except Exception as e:
        ok, detail = False, f"error: {e}"
    failed |= not ok
    print(f"{'ok  ' if ok else 'FAIL'} {p['target']} {detail}")
sys.exit(1 if failed else 0)
PY
