// Drives the frame's web pages in a real browser against tools/webui_dev.py and checks every page
// and action. Needs Python 3 and Playwright (npm i -g playwright && npx playwright install chromium).
//     node tools/test_webui.js
const { chromium } = require("playwright");
const { spawn } = require("child_process");
const fs = require("fs");
const os = require("os");
const path = require("path");

const root = path.join(__dirname, "..");
let failed = 0;
function check(ok, what) { console.log((ok ? "PASS " : "FAIL ") + what); if (!ok) failed++; }
const until = (p, fn, arg) => p.waitForFunction(fn, arg, { timeout: 5000 }).then(() => true, () => false);

function serve(dir, port) {
  const p = spawn("python3", [path.join(__dirname, "webui_dev.py"), dir, String(port)], { stdio: "ignore" });
  return new Promise((res) => setTimeout(() => res(p), 900));
}

(async () => {
  // Test photos: copies of the guide's images, never real photos.
  const photos = fs.mkdtempSync(path.join(os.tmpdir(), "mr-photos-"));
  const empty = fs.mkdtempSync(path.join(os.tmpdir(), "mr-empty-"));
  const imgs = fs.readdirSync(path.join(root, "docs/img")).filter((f) => f.endsWith(".jpg"));
  for (const f of imgs) fs.copyFileSync(path.join(root, "docs/img", f), path.join(photos, f));
  fs.writeFileSync(path.join(photos, "notes.txt"), "not a photo");
  const n = imgs.length;
  const servers = [await serve(photos, 8765), await serve(empty, 8766)];
  const base = "http://127.0.0.1:8765/";
  const api = async (u, body) => {
    const r = await fetch(base + u, body ? { method: "POST", body: new URLSearchParams(body) } : {});
    const text = await r.text();
    return { status: r.status, type: r.headers.get("content-type"), text, json: () => JSON.parse(text) };
  };
  const browser = await chromium.launch();

  try {
    check((await api("api/state")).json().photos.length === n, "api lists only the " + n + " photos");
    check((await api("ui/manrope.woff2")).status === 200 && (await api("ui/icon.svg")).status === 200 && (await api("logo.png")).status === 200, "font, icon and logo served");
    check((await api("photo/..%2FLICENSE.jpg")).status === 404, "photo route cannot leave the folder");

    // Photos page
    const page = await browser.newPage({ viewport: { width: 1440, height: 900 } });
    const errors = [];
    page.on("console", (m) => m.type() === "error" && errors.push(m.text()));
    page.on("pageerror", (e) => errors.push(e.message));
    await page.goto(base);
    await page.waitForSelector(".tile img.in");
    check((await page.locator(".tile").count()) === n, "grid shows " + n + " photos");
    check(await page.isVisible("#nowImg"), "hero shows the photo on the frame");
    check((await page.locator(".tile.cur").count()) === 1, "one tile marked 'On frame'");
    check((await page.textContent("#conn")).includes("online"), "status pill says online");

    // Viewer: open, keys, skip, show on frame, focus back
    await page.locator(".tile").nth(1).click();
    check(await page.isVisible("#viewer.open"), "viewer opens");
    const first = await page.textContent("#bigName");
    await page.keyboard.press("ArrowRight");
    check((await page.textContent("#bigName")) !== first, "arrow key goes to the next photo");
    const name = await page.textContent("#bigName");
    await page.click("#hideBtn");
    check(await until(page, () => document.getElementById("toast").textContent.includes("Skipped")), "skip shows a toast");
    check((await api("api/state")).json().photos.find((p) => p.n === name).hidden, "skip reaches the frame");
    await page.click("text=Show on frame");
    check(await until(page, (nm) => document.getElementById("nowName").textContent === nm, name), "show on frame updates the hero");
    check((await api("api/state")).json().current === name, "show on frame reaches the frame");
    await page.keyboard.press("Escape");
    check(!(await page.isVisible("#viewer.open")), "Escape closes the viewer");
    check(await until(page, () => document.activeElement.classList.contains("tile")), "focus returns to a photo");

    // Filters
    await page.click('.tabs [data-f="hidden"]');
    check((await page.locator(".tile").count()) === 1, "Skipped filter shows the skipped photo");
    await page.click('.tabs [data-f="all"]');

    // Delete through the dialog (cancel first, then confirm)
    await page.locator(".tile").first().click();
    const victim = await page.textContent("#bigName");
    await page.click("#delBtn");
    check(await page.isVisible("#confirm.open"), "delete asks first");
    await page.keyboard.press("Escape");
    check(!(await page.isVisible("#confirm.open")) && fs.existsSync(path.join(photos, victim)), "cancel keeps the photo");
    await page.click("#delBtn");
    await page.click("#confirmYes");
    check(await until(page, () => document.getElementById("toast").textContent.includes("Deleted")), "delete confirmed");
    check(!fs.existsSync(path.join(photos, victim)), "photo removed on the frame");
    await page.keyboard.press("Escape");

    // Add: upload through the file input
    await page.click('nav [data-page="add"]');
    check(await page.isVisible("#drop"), "Add page opens from the menu");
    await page.setInputFiles("#files", path.join(root, "docs/img", imgs[0]));
    check(await until(page, () => /added/.test(document.getElementById("uploadNote").textContent)), "upload finishes");
    const own = (await api("api/state")).json().photos.filter((p) => p.own);
    check(own.length === 1, "uploaded photo marked as added here");
    await page.setInputFiles("#files", path.join(root, "docs/img", own[0].n));
    let owned = 0;
    for (let i = 0; i < 25 && owned < 2; i++) { await page.waitForTimeout(200); owned = (await api("api/state")).json().photos.filter((p) => p.own).length; }
    check(owned === 2, "the same photo again is kept as a second copy, never over the first");

    // Save
    await page.goto(base + "#save");
    check(await page.isVisible('a[href="/photos.zip"]'), "Save page links the ZIP");
    check((await api("photos.zip")).type === "application/zip", "ZIP download works");

    // Settings: a select, a switch, the language, Wi-Fi, delete all (cancelled)
    await page.goto(base + "#settings");
    await page.selectOption("#slide", "30");
    check(await until(page, () => document.getElementById("toast").textContent === "Saved"), "setting saved with a toast");
    check((await api("api/state")).json().settings.slide === 30, "slide time reaches the frame");
    await page.click("#sleepOn");
    check(await page.isVisible("#sleepHours"), "sleep hours appear with Sleep at night");
    await page.selectOption("#lang", "fr");
    check(await until(page, () => document.querySelector('nav [data-page="settings"]').textContent.includes("Réglages")), "French applies to the page");
    await page.selectOption("#lang", "en");
    check(await until(page, () => document.querySelector('nav [data-page="settings"]').textContent.includes("Settings")), "back to English");
    check((await page.locator("#wifiList .net").count()) === 3, "Wi-Fi networks listed");
    await page.locator("#wifiList .net button").first().click();
    check(await page.isVisible('#wifiList input[type="password"]'), "choosing a network asks for its password");
    await page.click('button:has-text("Delete all")');
    check(await page.isDisabled("#confirmYes"), "Delete all needs the word typed first");
    await page.fill("#confirmWord", "DELETE");
    check(!(await page.isDisabled("#confirmYes")), "typing DELETE enables it");
    await page.click("#confirmNo");
    check((await api("api/state")).json().photos.length === n + 1, "cancelled: nothing deleted");
    check(errors.length === 0, "no console errors" + (errors.length ? ": " + errors.join(" | ") : ""));

    // Frame stops answering, then comes back
    await page.route("**/api/state", (r) => r.abort());
    await page.evaluate(() => load().catch(() => {}));
    check(await until(page, () => document.getElementById("conn").textContent.includes("offline")), "pill turns offline");
    await page.unroute("**/api/state");
    await page.evaluate(() => load());
    check(await until(page, () => document.getElementById("conn").textContent.includes("online")), "pill back online");
    await page.close();

    // Phones: every page fits, bottom menu
    for (const hash of ["#photos", "#add", "#save", "#settings"]) {
      const m = await browser.newPage({ viewport: { width: 360, height: 740 } });
      await m.goto(base + hash);
      await m.waitForTimeout(500);
      check(await m.evaluate(() => document.documentElement.scrollWidth <= innerWidth), "phone " + hash + " has no sideways scrolling");
      check(await m.evaluate(() => getComputedStyle(document.querySelector("nav")).position === "fixed"), "phone " + hash + " uses the bottom menu");
      await m.close();
    }

    // Empty frame
    const e = await browser.newPage();
    await e.goto("http://127.0.0.1:8766/");
    check(await until(e, () => document.querySelector("#grid .empty")), "empty library explains how to add photos");
    await e.close();

    // Access code: sign-in page, then in
    await api("api/settings", { requireCode: 1 });
    const l = await browser.newPage();
    await l.goto(base);
    check(await l.isVisible("#k"), "sign-in page when a code is required");
    await l.fill("#k", "1234");
    await l.click("button");
    check(await until(l, () => document.querySelector(".tile")), "the right code opens the page");
    await l.close();
    const c = await browser.newContext();
    await (await c.newPage()).goto(base);
    check((await api("api/state")).status === 401, "API refused without the code");
    await c.close();
    const cc = await browser.newContext();
    const p2 = await cc.newPage();
    await p2.goto(base + "?k=1234");
    await p2.evaluate(() => fetch("/api/settings", { method: "POST", body: new URLSearchParams({ requireCode: 0 }) }));
    await cc.close();

    // Hotspot setup page
    const s = await browser.newPage({ viewport: { width: 390, height: 844 } });
    await s.goto(base + "__setup");
    await s.waitForSelector("#list .net");
    check((await s.locator("#list .net").count()) === 3, "setup page lists networks");
    await s.locator("#list .net").first().click();
    check(await s.isVisible('input[name="password"]'), "setup asks for the password");
    await s.close();

    // Dark mode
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
