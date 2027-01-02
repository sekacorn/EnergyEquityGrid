// Run against loopback with synthetic data. Never record field values or credentials.
const { chromium } = require("playwright-core");
const assert = require("node:assert/strict");
const spacing = `* { line-height: 1.5 !important; letter-spacing: .12em !important; word-spacing: .16em !important; }
p { margin-block-end: 2em !important; }`;

async function audit(page, state) {
  if (!(await page.evaluate(() => !!window.axe))) {
    await page.addScriptTag({ path: require.resolve("axe-core/axe.min.js") });
  }
  const failures = await page.evaluate(async () => {
    await document.fonts.ready;
    await new Promise(resolve => requestAnimationFrame(() => requestAnimationFrame(resolve)));
    const result = await window.axe.run(document, {
      runOnly: { type: "tag", values: ["wcag2a", "wcag2aa", "wcag21a", "wcag21aa"] }
    });
    return result.violations.map(v => [v.id, v.nodes.slice(0, 4).map(n => n.target)]);
  });
  if (failures.length) {
    console.error(state, JSON.stringify(failures));
    process.exitCode = 1;
  } else console.log(state, "axe passed");
}

async function reflow(page, state) {
  const original = page.viewportSize();
  await page.setViewportSize({ width: 320, height: 640 });
  const style = await page.addStyleTag({ content: spacing });
  try {
    await page.evaluate(() => document.fonts.ready);
    await page.evaluate(() => new Promise(resolve => requestAnimationFrame(() => requestAnimationFrame(resolve))));
    const problems = await page.evaluate(() => {
      const issues = [];
      const root = document.documentElement;
      if (root.scrollWidth > innerWidth + 1) {
        issues.push("document width " + root.scrollWidth);
        for (const el of document.querySelectorAll("body *")) {
          if (el.getBoundingClientRect().right > innerWidth + 1 && issues.length < 5)
            issues.push(el.tagName + "#" + el.id + "." + el.classList[0]);
        }
      }
      for (const el of document.querySelectorAll("h1,h2,button,label,a[href],[role=button]")) {
        if (el.offsetWidth < 2 || !el.innerText?.trim()) continue;
        const css = getComputedStyle(el);
        if (css.display === "inline" || css.visibility === "hidden") continue;
        if ((el.scrollWidth > el.clientWidth + 2 && css.overflowX === "hidden") ||
            (el.scrollHeight > el.clientHeight + 2 && css.overflowY === "hidden")) {
          issues.push("clipped " + el.tagName + "#" + el.id + "." + el.classList[0]);
        }
      }
      return issues;
    });
    if (problems.length) {
      console.error(state, problems);
      process.exitCode = 1;
    } else console.log(state, "320px and text spacing passed");
  } finally {
    await style.evaluate(el => el.remove());
    await page.setViewportSize(original);
  }
}

async function check(page, state) {
  await audit(page, state);
  await reflow(page, state);
}

async function run(url, exercise) {
  const origin = new URL(url);
  assert.equal(origin.hostname, "127.0.0.1");
  const browser = await chromium.launch({ channel: "chrome", headless: true });
  try {
    const page = await browser.newPage({ reducedMotion: "reduce", viewport: {width: 1280, height: 800} });
    page.setDefaultTimeout(10000);
    await page.route("**/*", route => {
      const target = new URL(route.request().url());
      return target.origin === origin.origin ? route.continue() : route.abort();
    });
    await exercise(page, url);
  } finally {
    await browser.close();
  }
}

// Serve the built files without any API proxies.
async function preview(exercise) {
  const { preview } = await import("vite");
  const server = await preview({
    root: require("node:path").resolve(__dirname, ".."),
    configFile: false, build: { outDir: "dist" }, preview: {host: "127.0.0.1", port: 0}
  });
  try {
    await run("http://127.0.0.1:" + server.httpServer.address().port, exercise);
  } finally {
    await server.close();
  }
}

preview(async (page, url) => {
  const button = name => page.getByRole("button", { name });
  const focused = async locator => assert.ok(await locator.evaluate(el => el === document.activeElement));
  await page.goto(url);
  await button("Essential Only").waitFor();
  await page.keyboard.press("Tab");
  await focused(page.getByText("Skip to main content"));
  await page.keyboard.press("Enter");
  await focused(page.getByRole("main"));
  await check(page, "landing and cookie choices");
  await button("Essential Only").press("Enter");
  await page.setViewportSize({width: 320, height: 640});
  const menu = button("Open navigation menu");
  await menu.press("Enter");
  await page.locator("#mobile-navigation a").first().press("Escape");
  await focused(menu);
  await page.goto(url + "/login");
  await check(page, "login");
  const username = page.getByLabel("Username", {exact: true});
  const password = page.getByLabel("Password", {exact: true});
  for (const field of [username, password]) {
    assert.equal(await field.evaluate(el => el.required), true);
    await button("Sign In").press("Enter");
    await focused(field);
    assert.equal(await field.getAttribute("aria-invalid"), "true");
    await page.getByRole("alert").filter({hasText: /Enter your/}).waitFor();
    await field.fill("fixture");
    assert.equal(await field.getAttribute("aria-describedby"), null);
  }
  await page.evaluate(() => {
    localStorage.setItem("user", JSON.stringify({ id: 7, username: "Test" }));
    localStorage.setItem("token", "synthetic");
  });
  await page.route("**/api/auth/gdpr/**", route => {
    const path = new URL(route.request().url()).pathname;
    if (path.endsWith("/delete/7")) return route.fulfill({ status: 403, json: {success: false} });
    return route.fulfill({ json: {success: true, data: {id: 7, username: "Test", consentAnalytics: false}} });
  });
  await page.goto(url + "/privacy");
  const remove = button("Delete My Data");
  await remove.press("Enter");
  await focused(button("Cancel"));
  await check(page, "deletion review");
  await page.keyboard.press("Escape");
  await focused(remove);
  await remove.press("Enter");
  await button("Confirm deletion request").press("Enter");
  await page.getByText(/Could not confirm/).waitFor();
  await check(page, "denied request");
  await button("Cancel").press("Enter");
  await button("View My Data").press("Enter");
  const prefs = button(/Usage analytics/);
  await prefs.waitFor();
  await check(page, "account and preferences");
  await prefs.press("Space");
  await page.getByText(/Preference saved/).waitFor();
  assert.equal(await prefs.getAttribute("aria-pressed"), "true");
  const download = page.waitForEvent("download");
  await button("Export My Data").press("Enter");
  const account = await download;
  assert.equal(account.suggestedFilename(), "energyequitygrid-account.json");
  assert.deepEqual(JSON.parse(require("node:fs").readFileSync(await account.path(), "utf8")),
    { id: 7, username: "Test", consentAnalytics: false });
  await page.getByRole("status").filter({hasText: /Store the file privately/}).waitFor();
  await page.goto(url + "/explore");
  await page.getByRole("heading").first().waitFor();
  const region = page.getByRole("region", {name: "Energy locations"});
  await region.waitFor();
  assert.equal(await region.locator("tbody tr").count(), 5);
  await region.press("ArrowRight");
  await page.waitForFunction(() => document.querySelector('[aria-label="Energy locations"]').scrollLeft > 0);
  await page.locator('button:enabled').filter({hasText: 'Rotate left'}).or(page.getByText(/3D view unavailable/)).waitFor();
  if (await button("Rotate left").isVisible()) {
    const status = page.getByText(/^Distance /);
    let prior = "";
    for (const action of ["Rotate left", "Tilt up", "Pan right", "Zoom in", "Reset view"]) {
      await button(action).press("Enter");
      await status.waitFor();
      const value = await status.innerText();
      assert.notEqual(value, prior, action);
      if (action === "Zoom in") assert.ok(Number.parseFloat(value.split(" ")[1]) < Number.parseFloat(prior.split(" ")[1]));
      prior = value;
    }
    console.log("Camera keyboard checks passed");
  } else console.log("WebGL unavailable, verified table alternative");
  await check(page, "energy locations");
  await page.addInitScript(() => {
    const original = HTMLCanvasElement.prototype.getContext;
    HTMLCanvasElement.prototype.getContext = function (type, ...args) {
      return type.includes("webgl") ? null : original.call(this, type, ...args);
    };
  });
  await page.reload();
  await page.getByText(/3D view unavailable/).waitFor();
  assert.equal(await region.locator("tbody tr").count(), 5);
  await check(page, "without WebGL");
  const pending = page.waitForEvent("download");
  await page.getByRole("button", { name: "Download site table (HTML)", exact: true }).press("Enter");
  const saved = await pending;
  assert.match(saved.suggestedFilename(), /\.html$/);
  const report = await page.context().browser().newPage();
  await report.route("**/*", route => route.abort());
  try {
    const html = require("node:fs").readFileSync(await saved.path(), "utf8");
    await report.setContent(html);
    await report.getByRole("table", {name: "Sample renewable energy locations"}).waitFor();
    assert.equal(await report.locator("th[scope=row]").count(), 5);
    await report.getByRole("row", {name: /Site 1 NREL solar 40.7128 -74.006 850/}).first().waitFor();
    await report.keyboard.press("Tab");
    await report.locator('[role=region]:focus').waitFor();
    await check(report, "Downloaded HTML table");
  } finally {
    await report.close();
  }
  if (process.env.SYNTHETIC_HTML_SAMPLE) await saved.saveAs(process.env.SYNTHETIC_HTML_SAMPLE);
}).catch(error => { console.error(error); process.exitCode = 1; });
