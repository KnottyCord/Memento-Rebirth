# 9. Brand and web app

The page the frame serves on `http://<frame-ip>:8080`. It replaces the plain list of file names
from version 1 with a real app: the photo on the frame right now, a photo library with a
full-screen viewer, and a page about the frame itself. Like version 1 it only reads: it never
changes or deletes a photo.

![Photos page](img/web-photos.jpg)

![Frame page](img/web-frame.jpg)

## Brand

**The mark: photo-album corners holding a sunrise.** Four corner mounts, the little paper
triangles that held prints in family albums, frame a sun on the water. The corners stand for
keeping memories safe; the sun half above the horizon, with its reflection, is the rebirth.
The corners are landscape, like the frame. The diamond of empty space between them keeps
the mark recognizable from a 180 px app icon down to a 16 px browser tab.

| Asset | Where |
|---|---|
| Mark (inline, follows the text color, ember sun) | `<symbol id="mark">` in `index.html` |
| App icon, dark tile | `app/src/main/assets/web/icon.svg`, `icon-180.png` (touch icon) |
| Wordmark | "Memento *Rebirth*": Newsreader, roman plus ember italic |

**Color.** Warm paper, charcoal ink and one accent, ember, taken from the sun. Photos carry
the color; the interface stays neutral around them. Every text color passes WCAG AA (4.5:1)
in light and dark mode.

| Token | Light | Dark | Use |
|---|---|---|---|
| `--bg` | `#F5F2EC` | `#121110` | page (paper) |
| `--surface` | `#FFFFFF` | `#1A1917` | cards |
| `--surface-2` | `#EDE8E0` | `#23211E` | wells, skeletons, the wall behind the frame |
| `--ink` / `-2` / `-3` | `#1D1B18` `#5B544B` `#736B60` | `#F3EFE9` `#B5ADA2` `#958D82` | text, secondary, metadata |
| `--accent` | `#B04E27` | `#E5784A` | ember: brand, active tab, focus ring |
| `--ok` / `--err` | `#24693F` / `#B3261E` | `#5BBF87` / `#F2847B` | online, offline |

**Type.** Newsreader (serif) for page titles and photo names, Inter for everything else. Both
are bundled in the APK (`assets/web/fonts`, SIL Open Font License), so the page looks the same
with no internet access and sends nothing to font servers.

**Shape and motion.** 4 px spacing grid; radii 6 (controls), 10 and 16 (cards), pills for
buttons and status. Shadows only where something floats (the frame, toasts). Motion is short
and eases out; `prefers-reduced-motion` turns it off.

All tokens live at the top of the `<style>` block in `index.html`; components only use tokens.

## The pages

| Page | What it shows |
|---|---|
| **Photos** | The photo on the frame now, drawn inside a frame on a wall and updated live (every 10 s). Below it the library: square thumbnails, sort by newest, oldest or name, the photo on screen marked "On frame". Click a photo for the viewer: arrows, keyboard (left, right, Esc) and swipe, download the original. |
| **Frame** | Online status and the page address with a copy button, slideshow timing and order, storage used and free, the photo folder, software version. |

Also handled: a loading skeleton, an empty library, a frame that does not answer (with Try
again), losing and regaining the connection (status pill plus a toast). On phones the tabs move
to a bottom bar. Light and dark follow the device setting.

## What the frame serves (`WebServer.java`)

| Route | Answer |
|---|---|
| `/` | `assets/web/index.html` |
| `/assets/...` | fonts and icons from `assets/web/` |
| `/api/frame` | JSON: `version`, `ip`, `port`, `folder`, `showing` (name on screen), `slideSeconds`, `fadeSeconds`, `storage {free, total, photos}`, `photos [{name, size, modified}]` |
| `/photos/NAME` | the original file |
| `/thumbs/NAME` | a JPEG at most 640 px, made once (one at a time, so it never competes with the slideshow for memory) and kept in the app's cache |

`NAME` goes through `Photos.find`, so nothing outside `/sdcard/Photos` can be read.

## Work on the page without the frame

`tools/webui_dev.py` serves the same routes from a folder on your PC (Python 3; Pillow makes
real thumbnails if installed, otherwise it sends the originals):

```
python3 tools/webui_dev.py C:\path\to\some\photos
```

Open `http://localhost:8080`, edit `app/src/main/assets/web/index.html`, reload.

`tools/test_webui.js` drives the page in Chromium against that server and checks every
screen: grid, sorting, viewer and keyboard, focus, Frame page, copy, offline, empty, retry,
mobile layout without sideways scrolling, dark mode.

```
node tools/test_webui.js        # needs Playwright: npm i -g playwright && npx playwright install chromium
```

## On the frame

| Check | How |
|---|---|
| Page loads, fonts and icon show | open `http://<frame-ip>:8080` on a phone and a PC |
| "On your frame now" matches the screen | compare; it updates within 10 s of each change |
| Thumbnails | first visit is slower (each one is made once), later visits are instant |
| Memory while browsing | `adb shell dumpsys meminfo org.mementorebirth.frame` while scrolling the library |

## Next

Uploading and deleting photos and changing the slideshow from this page (roadmap, doc 6).
They write to the frame, so they come with a password; the page has none while it only reads.
