// Drives the web app in a real browser against tools/webui_dev.py and checks every screen.
// Needs Python 3 and Playwright (npm i -g playwright && npx playwright install chromium).
//     node tools/test_webui.js
const { chromium } = require("playwright");
const { spawn } = require("child_process");
const fs = require("fs");
const os = require("os");
const path = require("path");

const root = path.join(__dirname, "..");
let failed = 0;
function check(ok, what) { console.log((ok ? "PASS " : "FAIL ") + what); if (!ok) failed++; }

function serve(dir, port) {
  const p = spawn("python3", [path.join(__dirname, "webui_dev.py"), dir, String(port)], { stdio: "ignore" });
  return new Promise((res) => setTimeout(() => res(p), 800));
}

(async () => {
  const photos = fs.mkdtempSync(path.join(os.tmpdir(), "mr-photos-"));
  const empty = fs.mkdtempSync(path.join(os.tmpdir(), "mr-empty-"));
  for (const f of fs.readdirSync(path.join(root, "docs/img"))) fs.copyFileSync(path.join(root, "docs/img", f), path.join(photos, f));
  fs.writeFileSync(path.join(photos, "notes.txt"), "not a photo");
  const servers = [await serve(photos, 8765), await serve(empty, 8766)];
  const base = "http://127.0.0.1:8765/";
  const browser = await chromium.launch();

  try {
    // Routes, the same rules as WebServer.java
    const get = async (u) => { const r = await fetch(base + u); const body = Buffer.from(await r.arrayBuffer()); return { status: r.status, type: r.headers.get("content-type"), body }; };
    check(JSON.parse((await get("api/frame")).body).photos.length === 4, "api lists only the 4 photos");
    check((await get("thumbs/board-overview.jpg")).type.startsWith("image/"), "thumbnail served");
    check((await get("photos/..%2FLICENSE.jpg")).status === 404, "photo route cannot leave the folder");
    check((await get("assets/fonts/manrope.woff2")).status === 200, "fonts served");
    check((await get("assets/icon-180.png")).status === 200, "touch icon served");

    // Desktop
    const page = await browser.newPage({ viewport: { width: 1440, height: 900 } });
    const errors = [];
    page.on("console", (m) => m.type() === "error" && errors.push(m.text()));
    page.on("pageerror", (e) => errors.push(e.message));
    await page.goto(base);
    await page.waitForSelector(".tile img.in");
    check((await page.locator(".tile").count()) === 4, "grid shows 4 photos");
    check(!/Starting/.test(await page.textContent("#now-h")), "hero shows the photo on the frame");
    check((await page.locator(".tile .badge").count()) === 1, "one tile marked 'On frame'");
    check((await page.textContent("#conn")).includes("online"), "status pill says online");

    await page.selectOption("#sort", "name");
    check((await page.getAttribute('.tile[data-i="0"]', "aria-label")).startsWith("board-debug-area.jpg"), "sort by name");

    await page.click('.tile[data-i="1"]');
    check(await page.isVisible("#viewer[open]"), "viewer opens");
    check((await page.textContent("#v-pos")) === "2 of 4", "viewer position");
    await page.keyboard.press("ArrowRight");
    check((await page.textContent("#v-pos")) === "3 of 4", "arrow key goes to next photo");
    await page.waitForFunction(() => !document.getElementById("v-img").classList.contains("loading"));
    check(/\d+ × \d+/.test(await page.textContent("#v-meta")), "original loads with its size");
    await page.keyboard.press("Escape");
    check(!(await page.isVisible("#viewer[open]")), "Escape closes the viewer");
    check(await page.evaluate(() => document.activeElement.dataset.i === "1"), "focus returns to the tile");

    await page.click('[data-route="frame"]');
    await page.waitForSelector("#view-frame:not([hidden])");
    check(await page.evaluate(() => document.activeElement.id === "frame-h"), "Frame view focuses its heading");
    check((await page.textContent("#frame-body")).includes("15 seconds"), "slideshow timing shown");
    await page.click("[data-copy]");
    check(await page.waitForFunction(() => document.getElementById("toasts").textContent.includes("Address copied"), null, { timeout: 3000 }).then(() => true, () => false), "copy address shows a toast");
    check(errors.length === 0, "no console errors" + (errors.length ? ": " + errors.join(" | ") : ""));

    // Frame offline after loading, then back
    await page.route("**/api/frame", (r) => r.abort());
    await page.evaluate(() => poll());
    await page.waitForFunction(() => document.getElementById("conn").textContent.includes("offline"));
    check(true, "status pill turns offline when the frame stops answering");
    await page.unroute("**/api/frame");
    await page.close();

    // Mobile: no sideways scrolling, bottom tab bar
    for (const hash of ["", "#frame"]) {
      const m = await browser.newPage({ viewport: { width: 360, height: 740 } });
      await m.goto(base + hash);
      await m.waitForSelector(hash ? ".frame-layout" : ".tile");
      check(await m.evaluate(() => document.documentElement.scrollWidth <= innerWidth), "mobile " + (hash || "#photos") + " has no horizontal overflow");
      check(await m.evaluate(() => getComputedStyle(document.querySelector(".nav")).position === "fixed"), "mobile " + (hash || "#photos") + " uses the bottom tab bar");
      await m.close();
    }

    // Empty folder
    const e = await browser.newPage();
    await e.goto("http://127.0.0.1:8766/");
    await e.waitForSelector(".state");
    check((await e.textContent(".state")).includes("No photos yet"), "empty state");
    await e.close();

    // Frame unreachable on first load, then retry
    const u = await browser.newPage();
    await u.route("**/api/frame", (r) => r.abort());
    await u.goto(base);
    await u.waitForSelector("[data-retry]");
    check((await u.textContent("#photos-body")).includes("reach your frame"), "unreachable state");
    await u.unroute("**/api/frame");
    await u.click("#photos-body [data-retry]");
    await u.waitForSelector(".tile");
    check(true, "Try again recovers");
    await u.close();

    // Reduced motion and dark mode render without errors
    const d = await browser.newPage({ colorScheme: "dark", reducedMotion: "reduce" });
    await d.goto(base);
    await d.waitForSelector(".tile");
    check(await d.evaluate(() => getComputedStyle(document.body).backgroundColor === "rgb(12, 14, 17)"), "dark mode palette");
    await d.close();
  } finally {
    await browser.close();
    servers.forEach((s) => s.kill());
  }
  console.log(failed ? failed + " failed" : "all passed");
  process.exit(failed ? 1 : 0);
})();
