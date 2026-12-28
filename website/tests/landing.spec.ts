import { test, expect, type Page } from "@playwright/test";
import AxeBuilder from "@axe-core/playwright";

const errors = new WeakMap<Page, string[]>();

test.beforeEach(async ({ page }) => {
  const failures: string[] = [];
  errors.set(page, failures);
  page.on("pageerror", error => failures.push(error.message));
  page.on("response", response => {
    if (response.status() >= 400) failures.push(response.status() + " " + response.url());
  });
});

test.afterEach(async ({ page }) => {
  expect(errors.get(page)).toEqual([]);
});

async function center(page: Page, selector: string) {
  await page.locator(selector).evaluate(el => el.scrollIntoView({ block: "center", behavior: "instant" }));
}

async function openAnimatedHome(page: Page) {
  await page.goto("./");
  // The motion module loads independently of the document, even on a cold visit.
  await expect(page.locator("html")).toHaveClass(/kinetic/);
  await page.evaluate(() => document.fonts.ready);
}

async function waitForEntrance(page: Page) {
  await page.locator(".flight").evaluate(el => Promise.all(el.getAnimations().map(animation => animation.finished)));
}

async function scrollToTour(page: Page) {
  // The gallery is sticky. Its parent is the stable destination of #features.
  await page.locator("#features").evaluate(el => el.scrollIntoView({ block: "start", behavior: "instant" }));
}

// macOS WebKit uses Option+Tab for full keyboard navigation, including links.
function tabKey(browserName: string) {
  return browserName === "webkit" && process.platform === "darwin" ? "Alt+Tab" : "Tab";
}

test("the tour reuses the selected responsive image and exposes only the active screen", async ({ page, browserName }) => {
  await page.setViewportSize({ width: 979, height: 850 });
  const screenshots: string[] = [];
  page.on("request", request => {
    if (request.url().includes("/landing/chat-moon")) screenshots.push(request.url());
  });
  await openAnimatedHome(page);
  await waitForEntrance(page);
  await page.getByRole("link", { name: "Explore features" }).press("Enter");
  await expect(page).toHaveURL(/#features$/);
  // Verify the actual resting position, including adjustments on the next paint.
  await expect.poll(() => page.locator("#features").evaluate(async tour => {
    await new Promise<void>(resolve => requestAnimationFrame(() => requestAnimationFrame(() => resolve())));
    return Math.abs(tour.getBoundingClientRect().top - document.querySelector(".masthead")!.getBoundingClientRect().bottom);
  })).toBeLessThanOrEqual(2);
  await expect(page.locator(".tour")).toHaveClass(/landed/);
  await expect(page.locator(".dock")).toHaveCSS("opacity", "1");
  const gallery = page.getByRole("region", { name: "Sample app screens" });
  await expect(gallery.getByRole("link")).toHaveCount(1);
  await expect(gallery.getByRole("img")).toHaveAccessibleName(/Pixel 9 chat/);
  expect(screenshots).toHaveLength(1);
  expect(screenshots[0]).toMatch(/chat-moon-272\.webp$/);
  await gallery.focus();
  await page.keyboard.press(tabKey(browserName));
  await expect(gallery.getByRole("link")).toBeFocused();
  await page.keyboard.press(tabKey(browserName));
  await expect(page.getByRole("button", { name: "Ask a question" })).toBeFocused();
  const images = page.getByRole("button", { name: "Create an image" });
  await images.press("Space");
  await expect(images).toBeFocused();
  await expect(images).toHaveAttribute("aria-current", "true");
  await expect(gallery.getByRole("link")).toHaveCount(1);
  await expect(gallery.getByRole("img")).toHaveAccessibleName(/Images workspace/);
  await expect.poll(() => page.locator(".arrival").evaluate((el: HTMLImageElement) => el.currentSrc))
    .toMatch(/chat-image-result-272\.webp$/);
  await expect(page.locator("#screen-chat a")).toHaveAttribute("tabindex", "-1");
});

test("the desktop hero uses a responsive screenshot without fetching the original", async ({ page }) => {
  await page.setViewportSize({ width: 1350, height: 940 });
  const requests: string[] = [];
  page.on("request", request => {
    if (request.url().includes("pixel-welcome")) requests.push(request.url());
  });
  await page.goto("./");
  const hero = page.locator(".flight img").first();
  await hero.evaluate((image: HTMLImageElement) => image.decode());
  expect(requests).toHaveLength(1);
  expect(requests[0]).toMatch(/pixel-welcome-(304|320)\.webp$/);
});

test("skip link, navigation and collapsed menu keep a logical focus order", async ({ page, browserName }) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await page.goto("./");
  await expect(page.getByRole("banner")).toHaveCount(1);
  await expect(page.getByRole("contentinfo")).toHaveCount(1);
  await expect(page.getByRole("form", { name: "Mobile model download" })).toBeVisible();
  await page.getByRole("link", { name: "Skip to content" }).press("Enter");
  await expect(page.getByRole("main")).toBeFocused();
  const menu = page.getByRole("button", { name: /menu/i });
  const nav = page.getByRole("navigation", { name: "Main" });
  await expect(nav).toHaveCount(0);
  await menu.press("Enter");
  await expect(nav.getByRole("link").first()).toBeFocused();
  await page.keyboard.press("Shift+" + tabKey(browserName));
  await expect(menu).toBeFocused();
  await page.keyboard.press(tabKey(browserName));
  await expect(nav.getByRole("link").first()).toBeFocused();
  await page.keyboard.press("Escape");
  await expect(menu).toBeFocused();
  await expect(menu).toHaveAttribute("aria-expanded", "false");
  await expect(page.locator("#navigation")).toHaveJSProperty("inert", true);
  await expect(nav).toHaveCount(0);
  await menu.press("Space");
  await nav.getByRole("link").last().press(tabKey(browserName));
  await expect(page.locator(".pitch .primary")).toBeFocused();
  await expect(menu).toHaveAttribute("aria-expanded", "false");
});

test("the phone arrives, accepts keyboard input and returns on reverse scroll", async ({ page }) => {
  const requests: string[] = [];
  page.on("request", request => requests.push(request.url()));
  await openAnimatedHome(page);
  await expect(page.locator(".dock")).toHaveCSS("opacity", "0");
  // Let WebKit finish its initial navigation and the phone's CSS entrance
  // before measuring the two frames. Their positions depend on the viewport.
  const flight = page.locator(".flight");
  await waitForEntrance(page);
  expect(requests.filter(url => url.endsWith(".mp4") || url.endsWith(".gif"))).toEqual([]);
  const halfway = await page.locator("#features").evaluate(el =>
    (el.getBoundingClientRect().top + scrollY - document.querySelector(".masthead")!.clientHeight) / 2
  );
  await page.evaluate(top => scrollTo({ top, behavior: "instant" }), halfway);
  await expect.poll(() => page.evaluate(() => Math.round(scrollY))).toBeCloseTo(halfway, -1);
  await expect.poll(() => flight.evaluate(el => {
    function centerX(node: Element) {
      const rect = node.getBoundingClientRect();
      return rect.left + rect.width / 2;
    }
    const start = centerX(document.querySelector(".showcase")!);
    const end = centerX(document.querySelector(".dock")!);
    const progress = (centerX(el) - start) / (end - start);
    return Math.abs(progress - 0.5);
  }), { message: "The phone should be between its two frames at mid-scroll" }).toBeLessThan(0.25);
  await expect(flight).toBeInViewport();
  await scrollToTour(page);
  await expect(page.locator(".tour")).toHaveClass(/landed/);
  await expect(flight).toBeHidden();
  await page.setViewportSize({ width: 390, height: 844 });
  await scrollToTour(page);
  await expect(page.locator(".dock")).toHaveCSS("opacity", "1");
  await page.locator(".slides").focus();
  await page.keyboard.press("ArrowRight");
  await expect(page.locator("[data-preview=images]")).toHaveAttribute("aria-current", "true");
  await page.evaluate(() => scrollTo({ top: 0, behavior: "instant" }));
  await expect(flight).toBeVisible();
  await expect(flight).toBeInViewport();
  await page.getByRole("button", { name: "Pause animations" }).click();
  await expect(page.locator("html")).not.toHaveClass(/kinetic/);
  await expect(page.locator(".dock")).toHaveCSS("opacity", "1");
  expect(requests.some(url => url.includes("motion-"))).toBeTruthy();
  expect(requests.filter(url => url.includes("_next/") || url.endsWith("caraml-tour.mp4"))).toEqual([]);
});

test("the Pixel recording seeks with scroll and can be replayed in the gallery", async ({ page }) => {
  await openAnimatedHome(page);
  const travel = (fraction: number) => page.evaluate(fraction => {
    const top = document.querySelector("#features")!.getBoundingClientRect().top + scrollY;
    scrollTo({ top: fraction * (top - document.querySelector(".masthead")!.clientHeight), behavior: "instant" });
  }, fraction);
  const video = page.locator(".flight video");
  await expect(video).toHaveCount(0);
  const supported = await page.evaluate(() => !!document.createElement("video").canPlayType('video/mp4; codecs="avc1.42E01E"'));
  await travel(.68);
  if (supported) {
    await expect(video).toHaveCSS("opacity", "1");
    await expect.poll(() => video.evaluate((v: HTMLVideoElement) => v.seeking ? 0 : v.currentTime)).toBeGreaterThan(2.7);
    await travel(.32);
    await expect.poll(() => video.evaluate((v: HTMLVideoElement) => v.seeking ? 5 : v.currentTime)).toBeLessThan(2);
    await expect(video).toHaveJSProperty("paused", true);
  }
  await scrollToTour(page);
  await expect(page.locator(".tour")).toHaveClass(/landed/);
  await page.locator("[data-preview=chat]").press("Space");
  if (supported) await expect(page.locator("#screen-chat video")).toHaveCSS("opacity", "1");
  await page.locator("[data-preview=images]").press("Enter");
  await expect(page.locator("#screen-chat video")).toHaveCount(0);
  if (supported) await expect(page.locator("#screen-images video")).toHaveCSS("opacity", "1");
  await page.locator("[data-preview=library]").press("Enter");
  await expect(page.locator(".slides video")).toHaveCount(0);
});

test("one phone follows Downloads, full image creation, graph and Incognito in both directions", async ({ page }) => {
  const clips: string[] = [];
  page.on("request", request => {
    if (request.url().endsWith(".mp4")) clips.push(request.url().split("/").at(-1)!);
  });
  await page.setViewportSize({ width: 390, height: 844 });
  await openAnimatedHome(page);
  const phone = page.locator(".dock");
  const visit = async (selector: string, panel: string) => {
    await page.locator(selector).evaluate(el => el.scrollIntoView({ block: "start", behavior: "instant" }));
    await expect(phone.locator(".panel.active")).toHaveClass(new RegExp(panel));
    await expect(phone.locator(".slides")).toHaveJSProperty("inert", true);
    await expect(phone).toBeInViewport({ ratio: 1 });
  };
  await visit(".catalog", "pocket");
  const supported = await page.locator(".play-downloads").isVisible();
  const downloads = phone.locator(".pocket");
  if (supported) {
    await expect(downloads.locator("video")).toHaveCSS("opacity", "1");
    expect(clips).toEqual(["downloads.mp4"]);
    await page.locator(".play-downloads").press("Space");
    await expect(downloads.locator("video")).toHaveCount(0);
    await page.locator(".play-downloads").press("Enter");
    await expect(downloads.locator("video")).toHaveCSS("opacity", "1");
    expect(clips).toEqual(["downloads.mp4"]);
  }
  const position = (await phone.boundingBox())!;
  await visit(".compare", "creation-screen");
  await expect(downloads.locator("video")).toHaveCount(0);
  if (supported) await expect(phone.locator(".creation-screen video")).toHaveCSS("opacity", "1");
  await expect(page.getByRole("slider")).toHaveValue("0");
  await visit(".connected", "graph-screen");
  await expect(phone.locator(".graph-screen img")).toHaveAttribute("src", /overview\.webp$/);
  await expect(page.locator(".topic[aria-pressed=true]")).toHaveCount(0);
  if (supported) {
    await expect(phone.locator(".graph-screen video")).toHaveCSS("opacity", "1");
    expect(clips.at(-1)).toBe("botany.mp4");
    await expect.poll(() => phone.locator(".tap").evaluate(el => el.getAnimations().length)).toBe(1);
  }
  await visit(".privacy", "private-screen");
  if (supported) await expect(phone.locator(".private-screen video")).toHaveCSS("opacity", "1");
  await page.getByRole("switch").press("Space");
  await expect(phone.locator(".private-screen img")).toHaveAttribute("src", /incognito\.webp$/);
  await expect(phone.locator(".private-screen video")).toHaveCount(0);
  await center(page, ".topics");
  await expect(phone.locator(".graph-screen")).toHaveClass(/active/);
  const topics = (await page.locator(".topics").boundingBox())!;
  const gallery = (await page.locator(".gallery").boundingBox())!;
  expect(topics.y).toBeGreaterThanOrEqual(gallery.y + gallery.height);
  await page.locator("[aria-controls=chats-ocean]").click();
  await expect(page.locator("#chats-ocean")).toBeVisible();
  expect((await phone.boundingBox())!.y).toBeCloseTo(position.y, 0);
  await visit(".privacy", "private-screen");
  await expect(page.getByRole("switch")).not.toBeChecked();
  await expect(phone.locator(".private-screen img")).toHaveAttribute("src", /incognito\.webp$/);
  await page.setViewportSize({ width: 940, height: 450 });
  await center(page, ".catalog-stage");
  await expect(phone.locator(".handset")).toBeInViewport({ ratio: 1 });
});

test("image playback yields to the slider and each topic selects its own recording", async ({ page }) => {
  await openAnimatedHome(page);
  await center(page, ".comparison");
  await expect(page.locator(".screen img:not([width][height])")).toHaveCount(0);
  await expect(page.locator(".creation-screen > img")).toHaveCSS("object-fit", "cover");
  const replay = page.locator(".play-creation");
  const supported = await replay.isVisible();
  if (supported) {
    await expect(page.locator(".creation-screen video")).toHaveCSS("opacity", "1");
    await replay.press("Space");
    await expect(replay).toHaveText("Play image creation");
    await replay.press("Enter");
    await expect(replay).toHaveText("Stop image preview");
  }
  await page.getByRole("slider").press("End");
  await expect(page.locator(".creation-screen video")).toHaveCount(0);
  const preview = await page.locator(".creation-screen .before").boundingBox();
  expect(preview!.width).toBeCloseTo(preview!.height, 0);
  await page.getByRole("slider").press("Home");
  await center(page, ".topics");
  for (const topic of ["botany", "cinema", "space", "ocean"]) {
    const button = page.locator('[aria-controls="chats-' + topic + '"]');
    await button.press("Space");
    await expect(button).toHaveAttribute("aria-pressed", "true");
    await expect(page.locator(".graph-screen img")).toHaveAttribute("src", "assets/previews/" + topic + ".webp");
    await expect(page.locator(".notes > :not([hidden])")).toHaveAttribute("id", "chats-" + topic);
    if (supported) await expect(page.locator(".graph-screen video")).toHaveCSS("opacity", "1");
  }
  await page.emulateMedia({ reducedMotion: "reduce" });
  await expect(page.locator(".graph-screen video")).toHaveCount(0);
  await expect(page.getByRole("slider")).toHaveValue("0");
});

test("the interactive examples preserve input and report exact sizes", async ({ page }) => {
  await page.goto("./#features");
  await expect(page.locator(".tour")).toHaveClass(/landed/);
  await page.locator("[data-preview=library]").click();
  await expect(page.locator("#screen-library")).toHaveAttribute("aria-hidden", "false");
  const range = page.getByRole("slider");
  await center(page, ".comparison");
  await range.press("End");
  await expect(range).toHaveValue("100");
  await center(page, ".topics");
  const ocean = page.getByRole("button", { name: "Ocean", exact: true });
  await ocean.click();
  await expect(ocean).toHaveAttribute("aria-pressed", "true");
  await expect(ocean).toHaveCSS("text-decoration-line", "underline");
  await expect(page.locator(".notes")).toContainText("Sea glass");
  await expect(page.locator("#chats-botany")).toBeHidden();
  const toggle = page.getByRole("switch");
  await toggle.press("Space");
  await expect(toggle).toHaveAttribute("aria-checked", "false");
  await expect(page.locator("#history-state")).toHaveText("Saved locally");
  await expect(range).toHaveValue("100");
  for (const [id, transfer, disk] of [
    ["dictation", "308.0", "308.0"], ["speech", "343.8", "376.1"],
    ["dictation", "244.9", "277.3"], ["speech", "209.2", "209.2"],
  ]) {
    await page.locator("#" + id).click();
    await expect(page.locator("output")).toHaveText(transfer + " MiB");
    await expect(page.locator(".disk")).toHaveText(disk + " MiB on disk.");
  }
});

test("reduced motion skips GSAP, and the page reflows without horizontal scroll", async ({ page }) => {
  const requests: string[] = [];
  page.on("request", request => requests.push(request.url()));
  await page.emulateMedia({ reducedMotion: "reduce" });
  await page.goto("./");
  await expect(page.locator(".planner")).toBeVisible();
  for (const width of [1440, 1024, 768, 390, 320]) {
    await page.setViewportSize({ width, height: 844 });
    await page.evaluate(() => document.fonts.ready);
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(width);
  }
  expect(requests.some(url => url.includes("motion-"))).toBeFalsy();
  expect(await page.evaluate(() => document.getAnimations().length)).toBe(0);
  await page.getByRole("button", { name: "Menu" }).click();
  await page.locator('#navigation a[href="#models"]').click();
  await expect(page.locator(".menu")).toHaveAttribute("aria-expanded", "false");
  await expect(page.locator(".catalog")).toBeInViewport();
  await page.locator("[data-preview=images]").press("Space");
  await center(page, ".comparison");
  await center(page, ".topics");
  await page.locator('[aria-controls="chats-space"]').press("Space");
  await expect(page.locator(".graph-screen img")).toHaveAttribute("src", "assets/previews/space.webp");
  expect(requests.filter(url => url.endsWith(".mp4") || url.endsWith(".gif"))).toEqual([]);
  await page.emulateMedia({ reducedMotion: "no-preference" });
  await expect(page.locator("html")).toHaveClass(/kinetic/);
});

test("the video returns focus and the searchable guides return home", async ({ page }) => {
  await page.goto("./");
  const player = page.locator("dialog video");
  await expect(player).not.toHaveAttribute("src");
  await page.locator("#watch").press("Enter");
  await expect(page.getByRole("dialog", { name: "Inside CaraML" })).toBeVisible();
  await expect(page.getByRole("button", { name: "Close demo" })).toBeFocused();
  await expect(player).toHaveJSProperty("controls", true);
  await expect(player).toHaveAttribute("src", "assets/caraml-tour.mp4");
  await expect(page.locator("video track")).toHaveAttribute("kind", "captions");
  await page.keyboard.press("Escape");
  await expect(page.locator("#watch")).toBeFocused();
  await page.locator("#watch").click();
  await page.getByRole("button", { name: "Close demo" }).click();
  await expect(page.locator("#watch")).toBeFocused();
  await page.locator('#navigation a[href="docs/"]').click();
  await expect(page).toHaveURL(/\/CaraML\/docs\/$/);
  await page.locator('[data-md-component="search-query"]').fill("Incognito");
  await expect(page.locator(".md-search-result__link").first()).toBeVisible();
  await page.keyboard.press("Escape");
  await page.locator(".md-header .md-logo").click();
  await expect(page.getByRole("heading", { level: 1 })).toContainText("AI that runs");
  await page.locator(".pitch .primary").click();
  await expect(page).toHaveURL(/\/CaraML\/getting-started\/$/);
});

test("landing content and links work without scripts", async ({ browser, baseURL }) => {
  const page = await browser.newPage({ javaScriptEnabled: false, baseURL });
  await page.goto("./");
  await expect(page.getByRole("heading", { level: 1 })).toBeVisible();
  await expect(page.locator(".connected picture img")).toBeVisible();
  await page.locator("#watch").click();
  await expect(page).toHaveURL(/\/CaraML\/demo\/#video-walkthrough$/);
  await page.close();
});

test("landing and narrow menu have no automated WCAG A or AA violations", async ({ page }) => {
  await page.emulateMedia({ reducedMotion: "reduce" });
  await page.goto("./");
  for (const width of [1366, 390]) {
    await page.setViewportSize({ width, height: 844 });
    if (width === 390) await page.locator(".menu").click();
    const report = await new AxeBuilder({ page })
      .withTags(["wcag2a", "wcag2aa", "wcag21a", "wcag21aa", "wcag22aa"]).analyze();
    expect(report.violations.map(v => ({ id: v.id, nodes: v.nodes.map(n => n.target) }))).toEqual([]);
  }
});
