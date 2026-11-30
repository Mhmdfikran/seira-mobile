# App Store listing images

`ios/AppStore/frames/` is the only source of store images. Every image is RGB with no alpha channel.
Each set exists in two locales (`en-US`, `id`).

| Folder in `frames/<locale>/` | Size | Files | Upload path |
|------------------------------|------|-------|-------------|
| `iphone-6.9/` | 1320x2868 | 5 | `screenshots` |
| `ipad-13/` | 2064x2752 | 5 | `screenshots` |
| `mac/` | 2880x1800 | 4 | `screenshots --platform MAC_OS` |
| `iphone-duo/` | 2007x2853 | 4 | `assets`, then `place` |
| `creative/header.png` | 3840x1646 | 1 | `assets`, then `place` |
| `creative/search-results.png` | 3840x2560 | 1 | `assets`, then `place` |

The header shows at the top of the product page. The search results image replaces the
screenshots in the search results card. Both show on iOS and iPadOS 27 or later.

## 1. Capture the raw screenshots

1. Run the `iOS` workflow (`.github/workflows/ios.yml`) with `workflow_dispatch`.
   Set the input `store_screenshots` to `true`. The input `store_runner` picks the runner label.
   The input `store_devices` picks the simulators: `both` (iPhone and iPad), `iphone`, `ipad`, `duo`, or `all`.
2. When the job "App Store screenshots" ends, download the artifact `store-screenshots`.
3. Copy the PNG files to `ios/AppStore/raw/`. The names are `<device>-<lang>-<shot>.png`:
   - device: `iphone`, `ipad` or `duo`
   - lang: `en` or `id`
   - shot: `01-home`, `02-approval`, `03-glance-island` (iPhone only), `03-glance-lock`,
     `04-live`, `05-look`, `06-pair`

For the Mac set, run the same workflow with `mac_screenshots` set to `true`. The job runs the
Mac Catalyst app with the demo fleet and photographs its window, title bar included. Download
the artifact `mac-store-screenshots` and copy `mac-<lang>-<shot>.png` (shots `01-home`,
`02-approval`, `04-live`, `05-look`) to `ios/AppStore/raw/`. The `debug/` folder holds one
full-screen picture per language, for a check of the display only.

The iPhone Duo simulator photographs the outer display at 1398x2034. The app uses the left
1146 pixels, and the status bar sits in a strip on the right. The Duo layout keeps only the app area.
The Duo lock screen shot shows the home screen, so the Duo set has no glance frame.

`ios/AppStore/raw/` is gitignored. Only `ios/AppStore/frames/` is committed.

## 2. Compose and render

- `frames/shots.json` holds the captions, the layouts and the raw file for each screenshot frame.
  `tools/compose.mjs` writes one HTML page per frame.
- `frames/creatives.json` holds the header and the search results image: crops of the iPhone raw
  screenshots, cast heads, the red thread, and the Apple art safe area. `tools/compose-creative.mjs`
  writes their pages.
- `tools/render-store.sh` draws each page with headless Chromium and flattens it to RGB.

The look comes from the Google Play frames. The scripts read the night plates, the cast heads
and the Geist fonts from `android/PlayStore/`. They do not copy them.

Run this from the repository root on a build host, inside a memory cap:

```bash
systemd-run --user --scope -q -p MemoryMax=4G -p MemorySwapMax=0 bash ios/AppStore/tools/render-store.sh [filter]
```

- A filter draws only the pages whose name holds it, for example `iphone-duo` or `creative`.
- `SAFE=<dir>` draws the header and the search results image with the safe area into `<dir>`.
  Keep the key art and all text inside the dashed box.
- The host needs node, chromium (or `CHROMIUM=<path>`), and python3 with Pillow.
- The script prints `ok` or `FAIL` for each image and exits 1 if one fails.
- Headless Chromium can leave a raster tile unpainted. The script finds a block of 15x15 px or more of the page
  backdrop, or of the window background `#111113` outside every window and card. It draws that page again, up to 3 times.
- If the title of a caption is too wide, the page shrinks the font. Change the words only in the JSON files.

### Apple content rules

These rules come from Apple's
[App Store asset best practices](https://developer.apple.com/app-store/asset-best-practices/), read 2026-11-30.
They apply to every image in `frames/`.

- Show the current app in use. Capture new raw screenshots after a UI change.
- Use a short phrase that adds to the picture. Translate it for each locale.
- Do not show a price, a discount, a URL, a copyright sign, an award, a "#1" or "best" claim,
  an Apple badge, or the name or logo of another platform or store.
- Use demo data with no third-party product names.
- Give the header and the search results image one clear idea. Keep the key art and the text inside the Apple art safe area.
- Say only what the device in the picture can do. The Mac set has no Lock Screen or Dynamic Island frame.

`asc-listing.mjs check` fails on a caption or title that breaks the text rules.
`compose-creative.mjs` fails when a key-art layer or a title leaves the safe area. A layer with `dim` is background and can go outside.

### Mac screenshots

The layout `mac` in `frames/shots.json` places the window of the Mac Catalyst app (`mac-<lang>-<shot>.png`).
The window brings its own title bar, so the page draws none. `radius` clips the desktop at the window corners.
Draw only these frames with `render-store.sh __mac`. That filter needs only the Mac raw files.

## 3. Upload

```bash
export ASC_KEY_ID=... ASC_ISSUER_ID=... ASC_KEY_PATH=/path/to/AuthKey_<id>.p8 ASC_APP_ID=...
node ios/AppStore/tools/asc-listing.mjs check
node ios/AppStore/tools/asc-listing.mjs status
node ios/AppStore/tools/asc-listing.mjs text
node ios/AppStore/tools/asc-listing.mjs screenshots --replace
node ios/AppStore/tools/asc-listing.mjs assets
node ios/AppStore/tools/asc-listing.mjs place --replace
```

- `check` needs no credentials. The other commands call the App Store Connect API.
- `screenshots` uploads the iPhone 6.9" and iPad 13" sets to the editable version.
  With `--platform MAC_OS` it uploads `frames/<locale>/mac/` to the editable macOS version. `text` and `status` take the same option.
- `assets` uploads the Duo screenshots, the header and the search results image to the
  App Asset Library. It reuses an image that has the same content. It changes no version.
- `place` attaches those images to the editable version. It refuses when no version is editable.
- No command submits for review, withdraws, or releases a version.

Apple accepts creative assets for the first version of an app only with that version's submission.
After the first version is live, attach them to the next version, or submit them alone from the
asset library.
