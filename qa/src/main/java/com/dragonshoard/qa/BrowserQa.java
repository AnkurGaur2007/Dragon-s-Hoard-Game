package com.dragonshoard.qa;

import com.dragonshoard.level.Campaign;
import com.dragonshoard.model.Cell;
import com.dragonshoard.model.Item;
import com.dragonshoard.model.Level;
import com.dragonshoard.model.PieceCatalog;
import com.dragonshoard.model.Placement;
import com.dragonshoard.model.Shape;
import com.dragonshoard.web.HoardServer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.ConsoleMessage;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Mouse;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.PlaywrightException;
import com.microsoft.playwright.options.ReducedMotion;
import com.microsoft.playwright.options.ScreenshotType;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Optional browser QA: perfect play, bad play, keyboard play and a reload check in Chromium. */
public final class BrowserQa {
    private static final ObjectMapper MAPPER = new ObjectMapper();
    // Generated output lives under target/, so the source tree holds code only.
    private static final Path SCREENS = Path.of("target", "qa", "screens");
    private static final Path REPORT = Path.of("target", "qa", "report.json");

    private static int passed;
    private static int failed;
    private static final List<String> failures = new ArrayList<>();
    private static final ArrayNode results = MAPPER.createArrayNode();

    private BrowserQa() {
    }

    public static void main(String[] args) {
        int code;
        try {
            code = run();
        } catch (Throwable t) {
            System.out.println("BROWSER QA NOT EXECUTED: " + t.getClass().getSimpleName() + ": " + t.getMessage());
            code = 1;
        }
        System.exit(code);
    }

    private static int run() throws IOException {
        Files.createDirectories(SCREENS);
        staticRules();
        sizeReport();
        HoardServer.Handle server = HoardServer.start(0, "127.0.0.1");
        String url = "http://127.0.0.1:" + server.port();
        boolean executed = false;
        try (Playwright playwright = Playwright.create()) {
            Browser browser;
            try {
                browser = launch(playwright, null);
            } catch (PlaywrightException first) {
                System.out.println("Chromium is not installed; trying the Microsoft Edge channel.");
                try {
                    browser = launch(playwright, "msedge");
                } catch (PlaywrightException second) {
                    System.out.println("BROWSER QA NOT EXECUTED: no Chromium or Edge browser available. "
                            + "Install one with: java -cp <qa classpath> com.microsoft.playwright.CLI install chromium");
                    writeReport(false);
                    return 1;
                }
            }
            executed = true;
            try {
                String only = System.getProperty("qa.viewport", "");
                if (only.isEmpty() || only.equals("desktop")) {
                    runViewport(browser, url, "desktop-1440", 1440, 900, false);
                }
                if (only.isEmpty() || only.equals("mobile")) {
                    runViewport(browser, url, "mobile-390", 390, 844, true);
                }
                if (only.isEmpty() || only.equals("tablet")) {
                    overflowRun(browser, url, "tablet-768", 768, 1024);
                }
            } finally {
                browser.close();
            }
        } finally {
            server.stop();
        }
        writeReport(executed);
        System.out.println("browser qa: " + passed + " passed, " + failed + " failed");
        return failed == 0 ? 0 : 1;
    }

    private static Browser launch(Playwright playwright, String channel) {
        BrowserType.LaunchOptions options = new BrowserType.LaunchOptions().setHeadless(true);
        if (channel != null) {
            options.setChannel(channel);
        }
        return playwright.chromium().launch(options);
    }

    private static void runViewport(Browser browser, String url, String name, int width, int height, boolean mobile) {
        Browser.NewContextOptions contextOptions = new Browser.NewContextOptions()
                .setViewportSize(width, height)
                .setHasTouch(mobile)
                .setIsMobile(mobile)
                .setDeviceScaleFactor(1);
        List<String> consoleErrors = new ArrayList<>();
        List<String> pageErrors = new ArrayList<>();
        List<String> failedRequests = new ArrayList<>();
        List<String> cspViolations = new ArrayList<>();
        ObjectNode viewportResult = results.addObject();
        viewportResult.put("viewport", name);
        viewportResult.put("width", width);
        viewportResult.put("height", height);

        try (BrowserContext context = browser.newContext(contextOptions)) {
            Page page = context.newPage();
            page.addInitScript("window.__cspViolations = [];"
                    + "document.addEventListener('securitypolicyviolation', function (event) {"
                    + "window.__cspViolations.push(event.violatedDirective + ' ' + event.blockedURI);});");
            page.onConsoleMessage((ConsoleMessage message) -> {
                if ("error".equals(message.type())) {
                    consoleErrors.add(message.text());
                }
            });
            page.onPageError(error -> pageErrors.add(error));
            page.onRequestFailed(request -> {
                String requestUrl = request.url();
                if (requestUrl.startsWith(url)) {
                    failedRequests.add(requestUrl + " " + request.failure());
                }
            });

            long loadStart = System.currentTimeMillis();
            page.navigate(url + "/");
            try {
                page.waitForSelector("[data-level-id]", new Page.WaitForSelectorOptions().setTimeout(15000));
                System.out.println("first load to interactive (" + name + "): "
                        + (System.currentTimeMillis() - loadStart) + " ms");
            } catch (PlaywrightException error) {
                System.out.println("page did not reach the vault. console: " + consoleErrors);
                System.out.println("page errors: " + pageErrors);
                System.out.println("preloader: " + page.locator("[data-preload-error]").innerText());
                System.out.println("status: " + page.locator("[data-testid='list-status']").innerText());
                throw error;
            }
            if (page.locator("#help-dialog[open]").count() > 0) {
                page.keyboard().press("Escape");
            }
            check(name + " no horizontal overflow at load", noOverflow(page), null);
            heroCheck(page, name);
            sceneTour(page, name);

            Campaign.Entry c01 = campaign("c01");
            Campaign.Entry c05 = campaign("c05");

            shot(page, name + "-01-select");
            playPerfect(page, name, "c01", c01, mobile);
            hudChecks(page, name, c01);
            shot(page, name + "-02-c01-before");
            // the before shot is taken after play for the result panel below; keep both moments
            submitAndAssert(page, name, "c01", c01);
            shot(page, name + "-03-c01-result");
            check(name + " no horizontal overflow after result", noOverflow(page), null);

            badPlay(page, name, c01);
            shot(page, name + "-04-bad-reveal");

            keyboardPlay(page, name, c01);
            shot(page, name + "-05-keyboard");
            reopen(page, name);
            shot(page, name + "-06-reopen");

            playPerfect(page, name, "c05", c05, mobile);
            submitAndAssert(page, name, "c05", c05);
            shot(page, name + "-07-c05-result");

            Object csp = page.evaluate("() => window.__cspViolations");
            if (csp instanceof List<?> list) {
                for (Object entry : list) {
                    cspViolations.add(String.valueOf(entry));
                }
            }

            check(name + " no console errors", consoleErrors.isEmpty(), consoleErrors.toString());
            check(name + " no page errors", pageErrors.isEmpty(), pageErrors.toString());
            check(name + " no failed requests", failedRequests.isEmpty(), failedRequests.toString());
            check(name + " no CSP violations", cspViolations.isEmpty(), cspViolations.toString());

            viewportResult.set("consoleErrors", MAPPER.valueToTree(consoleErrors));
            viewportResult.set("pageErrors", MAPPER.valueToTree(pageErrors));
            viewportResult.set("failedRequests", MAPPER.valueToTree(failedRequests));
            viewportResult.set("cspViolations", MAPPER.valueToTree(cspViolations));
            viewportResult.put("fps", fps(page));
        }
        modeRun(browser, url, name + " reduced motion", false);
        modeRun(browser, url, name + " calm mode", true);
    }

    // ---------------------------------------------------------------- scenes

    private static void heroCheck(Page page, String name) {
        page.evaluate("() => window.scrollTo(0, 0)");
        page.waitForTimeout(400);
        Object value = page.evaluate("() => { const title = document.querySelector('#hero-title');"
                + " if (!title) { return -1; } return title.getBoundingClientRect().width / window.innerWidth; }");
        double ratio = value instanceof Number number ? number.doubleValue() : -1;
        check(name + " hero logotype spans 94%-100% of the viewport", ratio >= 0.94 && ratio <= 1.001,
                String.format(Locale.ROOT, "ratio %.3f", ratio));
    }

    private static void sceneTour(Page page, String name) {
        String[] ids = {"hero", "premise", "gallery", "oracle", "vault", "stage", "fin"};
        for (String id : ids) {
            page.evaluate("(id) => { const node = document.getElementById(id);"
                    + " if (node) { node.scrollIntoView({behavior: 'instant', block: 'start'}); } }", id);
            // The hero boot reveal runs for about 1.7 s; shoot it at rest.
            page.waitForTimeout("hero".equals(id) ? 2200 : 900);
            if ("oracle".equals(id)) {
                page.evaluate("() => window.scrollBy(0, window.innerHeight * 1.5)");
                page.waitForTimeout(1200);
            }
            check(name + " scene " + id + " no horizontal overflow", noOverflow(page), null);
            sceneShot(page, name + "-scene-" + id);
        }
    }

    private static void sceneShot(Page page, String fileName) {
        Path file = SCREENS.resolve(fileName + ".png");
        page.screenshot(new Page.ScreenshotOptions().setPath(file).setType(ScreenshotType.PNG));
        double variance = luminanceVariance(file);
        ObjectNode shot = results.addObject();
        shot.put("screenshot", file.toString());
        shot.put("variance", variance);
        check(fileName + " is not blank", variance > 4, "variance " + variance);
    }

    private static void hudChecks(Page page, String name, Campaign.Entry entry) {
        for (String hook : List.of("timecode", "scene", "frame", "level", "ceiling", "subject")) {
            Locator node = page.locator("[data-hud='" + hook + "']");
            String text = node.count() == 0 ? "" : node.innerText().trim();
            check(name + " HUD " + hook + " is not empty", !text.isEmpty(), "empty or missing");
        }
        String level = page.locator("[data-hud='level']").innerText().trim();
        check(name + " HUD level matches the loaded level",
                level.toLowerCase(Locale.ROOT).contains(entry.level().id()), level);
        String ceiling = page.locator("[data-hud='ceiling']").innerText().trim();
        check(name + " HUD ceiling matches the API", ceiling.contains(String.valueOf(entry.areaBound())), ceiling);
        String subject = page.locator("[data-hud='subject']").innerText().trim();
        check(name + " HUD subject shows gold and used cells",
                subject.contains("GOLD") && subject.contains("USED"), subject);
        String barLabel = page.locator("[data-value-bar]").getAttribute("aria-label");
        check(name + " value bar tracks gold against the ceiling",
                barLabel != null && barLabel.contains("ceiling") && !barLabel.contains("0 percent"),
                String.valueOf(barLabel));
    }

    /** Third width for G7: no horizontal overflow at any scene. */
    private static void overflowRun(Browser browser, String url, String name, int width, int height) {
        try (BrowserContext context = browser.newContext(
                new Browser.NewContextOptions().setViewportSize(width, height))) {
            Page page = context.newPage();
            List<String> consoleErrors = new ArrayList<>();
            List<String> pageErrors = new ArrayList<>();
            page.onPageError(pageErrors::add);
            page.onConsoleMessage(message -> {
                if ("error".equals(message.type())) {
                    consoleErrors.add(message.text());
                }
            });
            page.navigate(url + "/");
            try {
                page.waitForSelector("[data-level-id]", new Page.WaitForSelectorOptions().setTimeout(15000));
            } catch (PlaywrightException error) {
                check(name + " page loads", false, error.getMessage());
                return;
            }
            check(name + " page loads", true, null);
            check(name + " no horizontal overflow at load", noOverflow(page), null);
            for (String id : List.of("premise", "gallery", "oracle", "vault", "stage", "fin")) {
                page.evaluate("(id) => { const node = document.getElementById(id);"
                        + " if (node) { node.scrollIntoView({behavior: 'instant', block: 'start'}); } }", id);
                page.waitForTimeout(500);
                check(name + " scene " + id + " no horizontal overflow", noOverflow(page), null);
            }
            check(name + " no page errors", pageErrors.isEmpty(), pageErrors.toString());
            check(name + " no console errors", consoleErrors.isEmpty(), consoleErrors.toString());
        }
    }

    private static void modeRun(Browser browser, String url, String label, boolean calm) {
        Browser.NewContextOptions options = new Browser.NewContextOptions().setViewportSize(1440, 900);
        if (!calm) {
            options.setReducedMotion(ReducedMotion.REDUCE);
        }
        try (BrowserContext context = browser.newContext(options)) {
            Page page = context.newPage();
            List<String> pageErrors = new ArrayList<>();
            List<String> consoleErrors = new ArrayList<>();
            page.onPageError(pageErrors::add);
            page.onConsoleMessage(message -> {
                if ("error".equals(message.type())) {
                    consoleErrors.add(message.text());
                }
            });
            page.navigate(url + "/" + (calm ? "?calm=1" : ""));
            try {
                page.waitForSelector("[data-level-id]", new Page.WaitForSelectorOptions().setTimeout(15000));
            } catch (PlaywrightException error) {
                check(label + " page loads", false, error.getMessage());
                return;
            }
            check(label + " page loads", true, null);
            check(label + " gallery shows all 14 treasures",
                    page.locator(".treasure-card").count() == 14, "cards " + page.locator(".treasure-card").count());
            check(label + " vault shows 12 doors",
                    page.locator("[data-level-id]").count() == 12, "doors " + page.locator("[data-level-id]").count());

            page.evaluate("() => document.getElementById('premise').scrollIntoView({behavior: 'instant'})");
            page.waitForTimeout(400);
            int treasures = readInt(page, "[data-stat='treasures']");
            int cells = readInt(page, "[data-stat='cells']");
            int ceiling = readInt(page, "[data-stat='ceiling']");
            check(label + " premise numbers are visible", treasures > 0 && cells > 0 && ceiling > 0,
                    treasures + "/" + cells + "/" + ceiling);

            page.evaluate("() => document.getElementById('oracle').scrollIntoView({behavior: 'instant'})");
            page.waitForTimeout(400);
            int shown = page.locator(".dp-table td.is-shown").count();
            check(label + " oracle table is readable", shown > 50, "cells " + shown);

            if (calm) {
                String pressed = page.locator("[data-action='calm']").getAttribute("aria-pressed");
                check(label + " toggle reports calm on", "true".equals(pressed), pressed);
            }
            check(label + " no page errors", pageErrors.isEmpty(), pageErrors.toString());
            check(label + " no console errors", consoleErrors.isEmpty(), consoleErrors.toString());
        }
    }

    // ---------------------------------------------------------------- play

    private static void playPerfect(Page page, String name, String levelId, Campaign.Entry entry, boolean mobile) {
        page.locator("[data-level-id='" + levelId + "']").click();
        page.waitForSelector("[data-testid=board]");
        page.waitForTimeout(120);

        page.locator("[data-action=reveal]").click();
        page.waitForTimeout(250);
        int ghosts = page.locator("[data-ghost]").count();
        check(name + " " + levelId + " reveal before submit shows the optimum",
                ghosts == entry.optimumPlacements().size(),
                "ghosts " + ghosts + " of " + entry.optimumPlacements().size());
        page.locator("[data-action=reveal]").click();
        page.waitForTimeout(80);

        page.keyboard().press("h");
        page.waitForTimeout(250);
        int keyGhosts = page.locator("[data-ghost]").count();
        int ghostList = page.locator("[data-ghost-list] li").count();
        check(name + " " + levelId + " H key reveals the optimum",
                keyGhosts == entry.optimumPlacements().size() && ghostList == keyGhosts,
                "ghosts " + keyGhosts + " list " + ghostList);
        page.keyboard().press("h");
        page.waitForTimeout(80);
        check(name + " " + levelId + " H key hides the optimum again",
                page.locator("[data-ghost]").count() == 0,
                "ghosts " + page.locator("[data-ghost]").count());

        for (Placement placement : entry.optimumPlacements()) {
            Item item = entry.level().item(placement.itemId());
            int[] handle = rotatedCells(item, placement.turns()).get(0);
            int targetX = placement.x() + handle[0];
            int targetY = placement.y() + handle[1];
            Locator target = page.locator("[data-cell][data-x='" + targetX + "'][data-y='" + targetY + "']");
            if (mobile) {
                page.locator("[data-testid=tray] [data-piece][data-item-id='" + placement.itemId() + "']").tap();
                for (int turn = 0; turn < placement.turns(); turn++) {
                    page.locator("[data-action=rotate]").tap();
                }
                // A placed piece can cover the target cell; force still taps the cell point,
                // and the game places on any board tap while a piece is selected.
                target.tap(new Locator.TapOptions().setForce(true));
            } else {
                Locator source = page.locator(
                        "[data-testid=tray] [data-piece][data-item-id='" + placement.itemId() + "'] [data-cell-index='0']");
                var from = source.boundingBox();
                var to = target.boundingBox();
                if (from == null || to == null) {
                    check(name + " " + levelId + " drag source visible", false, "missing box");
                    return;
                }
                page.mouse().move(from.x + from.width / 2, from.y + from.height / 2);
                page.mouse().down();
                page.mouse().move(to.x + to.width / 2, to.y + to.height / 2, new Mouse.MoveOptions().setSteps(12));
                for (int turn = 0; turn < placement.turns(); turn++) {
                    page.keyboard().press("r");
                }
                page.mouse().up();
            }
            page.waitForTimeout(40);
        }
        int placed = page.locator("[data-placed]").count();
        check(name + " " + levelId + " all optimum pieces placed",
                placed == entry.optimumPlacements().size(), "placed " + placed);

    }

    private static void submitAndAssert(Page page, String name, String levelId, Campaign.Entry entry) {
        page.locator("[data-action=submit]").click();
        page.waitForSelector("[data-testid=result]", new Page.WaitForSelectorOptions().setTimeout(20000));
        String ratio = page.locator("[data-result='ratio']").innerText().trim();
        String title = page.locator("[data-result='title']").innerText().trim();
        String score = page.locator("[data-result='score']").innerText().trim();
        check(name + " " + levelId + " perfect ratio", "100%".equals(ratio), "ratio " + ratio);
        check(name + " " + levelId + " title Dragon's Heir", "Dragon's Heir".equalsIgnoreCase(title), "title " + title);
        check(name + " " + levelId + " score equals optimum",
                score.replace(",", "").equals(String.valueOf(entry.optimumValue())), "score " + score);
        check(name + " " + levelId + " board is locked after submit",
                page.locator("[data-action=undo]").isDisabled()
                        && page.locator("[data-action=rotate]").isDisabled(), null);
        check(name + " " + levelId + " reveal still works after submit",
                page.locator("[data-action=reveal]").isEnabled(), null);
    }

    private static void badPlay(Page page, String name, Campaign.Entry entry) {
        page.locator("[data-action=retry]").click();
        page.waitForTimeout(80);
        Placement first = entry.optimumPlacements().get(0);
        Item item = entry.level().item(first.itemId());
        int[] handle = rotatedCells(item, first.turns()).get(0);
        Locator target = page.locator("[data-cell][data-x='" + (first.x() + handle[0])
                + "'][data-y='" + (first.y() + handle[1]) + "']");
        page.locator("[data-testid=tray] [data-piece][data-item-id='" + first.itemId() + "']").click();
        for (int turn = 0; turn < first.turns(); turn++) {
            page.locator("[data-action=rotate]").click();
        }
        target.click();
        page.locator("[data-action=submit]").click();
        page.waitForSelector("[data-testid=result]");
        String ratio = page.locator("[data-result='ratio']").innerText().trim();
        check(name + " partial play is below 100%", !"100%".equals(ratio), "ratio " + ratio);
        // The cinematic layer reveals the optimal layout on its own after a submit;
        // the button then hides it. Accept either state, but require the reveal to work.
        int ghosts = page.locator("[data-ghost]").count();
        if (ghosts == 0) {
            page.locator("[data-action=reveal]").click();
            page.waitForTimeout(120);
            ghosts = page.locator("[data-ghost]").count();
        }
        check(name + " reveal shows every optimal piece", ghosts == entry.optimumPlacements().size(),
                "ghosts " + ghosts + " of " + entry.optimumPlacements().size());
    }

    private static void keyboardPlay(Page page, String name, Campaign.Entry entry) {
        page.locator("[data-action=retry]").click();
        page.waitForTimeout(80);
        page.evaluate("() => document.activeElement && document.activeElement.blur()");
        String focused = null;
        for (int i = 0; i < 90; i++) {
            page.keyboard().press("Tab");
            Object value = page.evaluate("() => document.activeElement && document.activeElement.hasAttribute('data-piece')"
                    + " ? document.activeElement.getAttribute('data-item-id') : null");
            if (value != null) {
                focused = String.valueOf(value);
                break;
            }
        }
        check(name + " Tab reaches a tray piece", focused != null, "no data-piece focused");
        if (focused == null) {
            return;
        }
        page.keyboard().press("Enter");
        page.keyboard().press("ArrowRight");
        page.keyboard().press("Enter");
        page.waitForTimeout(120);
        int gold = readInt(page, "[data-readout='gold']");
        check(name + " keyboard placement adds gold", gold > 0, "gold " + gold);
        String live = page.locator("[data-testid='live']").innerText();
        String itemName = entry.level().items().get(0).name();
        check(name + " live region names the piece", live.toLowerCase(Locale.ROOT).contains(itemName.toLowerCase(Locale.ROOT)),
                "live " + live);
        page.keyboard().press("Control+z");
        page.waitForTimeout(120);
        check(name + " Ctrl+Z restores an empty pack", readInt(page, "[data-readout='gold']") == 0,
                "gold " + readInt(page, "[data-readout='gold']"));
        check(name + " keyboard leaves no placed piece", page.locator("[data-placed]").count() == 0, null);
    }

    private static void reopen(Page page, String name) {
        page.reload();
        page.waitForSelector("[data-level-id]");
        page.waitForTimeout(150);
        String best = page.locator("[data-level-id='c01'] [data-best-stars]").innerText().trim();
        check(name + " best stars persist after reload", best.contains("★"), "best '" + best + "'");
    }

    // ---------------------------------------------------------------- checks

    private static boolean noOverflow(Page page) {
        Object value = page.evaluate("() => document.documentElement.scrollWidth <= window.innerWidth + 1");
        return Boolean.TRUE.equals(value);
    }

    private static int fps(Page page) {
        Object value = page.evaluate("async () => {"
                + "const start = performance.now(); let frames = 0;"
                + "await new Promise(resolve => {"
                + "function step(now) { frames++; if (now - start > 800) { resolve(); } else { requestAnimationFrame(step); } }"
                + "requestAnimationFrame(step); });"
                + "return Math.round(frames / ((performance.now() - start) / 1000)); }");
        if (value instanceof Number number) {
            return number.intValue();
        }
        return 0;
    }

    private static int readInt(Page page, String selector) {
        String text = page.locator(selector).innerText().trim().replace(",", "");
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static void check(String label, boolean ok, String detail) {
        if (ok) {
            passed++;
            System.out.println("PASS " + label);
        } else {
            failed++;
            failures.add(label + (detail == null ? "" : ": " + detail));
            System.out.println("FAIL " + label + (detail == null ? "" : ": " + detail));
        }
    }

    private static Campaign.Entry campaign(String id) {
        for (Campaign.Entry entry : Campaign.loadResource()) {
            if (entry.level().id().equals(id)) {
                return entry;
            }
        }
        throw new IllegalStateException("campaign level missing: " + id);
    }

    /** Rotation cells in payload order: index i is the same physical cell for every turn. */
    private static List<int[]> rotatedCells(Item item, int turns) {
        Shape shape = PieceCatalog.byId(item.shapeId());
        List<int[]> cells = new ArrayList<>();
        for (Cell cell : shape.cells()) {
            cells.add(new int[] {cell.x(), cell.y()});
        }
        for (int t = 0; t < turns; t++) {
            int height = 0;
            for (int[] cell : cells) {
                height = Math.max(height, cell[1] + 1);
            }
            List<int[]> turned = new ArrayList<>();
            int minX = Integer.MAX_VALUE;
            int minY = Integer.MAX_VALUE;
            for (int[] cell : cells) {
                int[] next = {height - 1 - cell[1], cell[0]};
                turned.add(next);
                minX = Math.min(minX, next[0]);
                minY = Math.min(minY, next[1]);
            }
            for (int[] cell : turned) {
                cell[0] -= minX;
                cell[1] -= minY;
            }
            cells = turned;
        }
        return cells;
    }

    private static void shot(Page page, String fileName) {
        Path file = SCREENS.resolve(fileName + ".png");
        page.screenshot(new Page.ScreenshotOptions().setPath(file).setType(ScreenshotType.PNG));
        ObjectNode shot = results.addObject();
        shot.put("screenshot", file.toString());
        shot.put("variance", luminanceVariance(file));
    }

    private static double luminanceVariance(Path file) {
        try {
            BufferedImage image = ImageIO.read(file.toFile());
            if (image == null) {
                return 0;
            }
            long sum = 0;
            long sumSquares = 0;
            long count = 0;
            for (int y = 0; y < image.getHeight(); y += 3) {
                for (int x = 0; x < image.getWidth(); x += 3) {
                    int rgb = image.getRGB(x, y);
                    int r = (rgb >> 16) & 0xff;
                    int g = (rgb >> 8) & 0xff;
                    int b = rgb & 0xff;
                    int grey = (r * 299 + g * 587 + b * 114) / 1000;
                    sum += grey;
                    sumSquares += (long) grey * grey;
                    count++;
                }
            }
            if (count == 0) {
                return 0;
            }
            double mean = (double) sum / count;
            double variance = ((double) sumSquares / count) - (mean * mean);
            return Math.round(variance * 10.0) / 10.0;
        } catch (IOException e) {
            return 0;
        }
    }

    // ---------------------------------------------------------------- static gates

    private static void staticRules() throws IOException {
        Path publicDir = Path.of("src", "main", "resources", "public");
        List<String> forbidden = List.of("innerHTML", "outerHTML", "insertAdjacentHTML", "eval(",
                "new Function", "document.write", "console.log", "\"onclick", "\"onload", "\"onerror");
        List<String> hits = new ArrayList<>();
        List<Path> files = new ArrayList<>();
        if (Files.isDirectory(publicDir)) {
            try (var stream = Files.walk(publicDir)) {
                stream.filter(Files::isRegularFile).forEach(files::add);
            }
        }
        for (Path file : files) {
            String name = file.getFileName().toString();
            if (!(name.endsWith(".html") || name.endsWith(".css") || name.endsWith(".js"))) {
                continue;
            }
            String text = Files.readString(file, StandardCharsets.UTF_8);
            for (String needle : forbidden) {
                if (text.contains(needle)) {
                    hits.add(file + " -> " + needle);
                }
            }
            if (name.endsWith(".html") && text.contains("style=")) {
                hits.add(file + " -> inline style attribute");
            }
            if (name.endsWith(".html") && text.contains("http://") || name.endsWith(".html") && text.contains("https://")) {
                hits.add(file + " -> external URL");
            }
        }
        check("G4 static rules (public html/css/js)", hits.isEmpty(), hits.toString());

        List<String> todos = new ArrayList<>();
        try (var stream = Files.walk(Path.of("src", "main", "java"))) {
            for (Path file : stream.filter(Files::isRegularFile).toList()) {
                if (Files.readString(file).contains("TODO") || Files.readString(file).contains("FIXME")) {
                    todos.add(file.toString());
                }
            }
        }
        check("G4 no TODO/FIXME in sources", todos.isEmpty(), todos.toString());
    }

    private static void sizeReport() throws IOException {
        long js = 0;
        long css = 0;
        long total = 0;
        Path publicDir = Path.of("src", "main", "resources", "public");
        if (Files.isDirectory(publicDir)) {
            try (var stream = Files.walk(publicDir)) {
                for (Path file : stream.filter(Files::isRegularFile).toList()) {
                    long size = Files.size(file);
                    total += size;
                    String name = file.getFileName().toString();
                    boolean vendor = file.toString().replace('\\', '/').contains("/vendor/");
                    if (!vendor && name.endsWith(".js")) {
                        js += size;
                    } else if (!vendor && name.endsWith(".css")) {
                        css += size;
                    }
                }
            }
        }
        System.out.printf("size: app js+css %d bytes, public total %d bytes%n", js + css, total);
        check("G6 app js+css under 180 KB", js + css <= 180 * 1024, (js + css) + " bytes");
        check("G6 public under 1.2 MB", total <= 1200 * 1024, total + " bytes");
        ObjectNode sizes = results.addObject();
        sizes.put("jsBytes", js);
        sizes.put("cssBytes", css);
        sizes.put("appBytes", js + css);
        sizes.put("publicBytes", total);
    }

    private static void writeReport(boolean executed) throws IOException {
        ObjectNode report = MAPPER.createObjectNode();
        report.put("executed", executed);
        report.put("passed", passed);
        report.put("failed", failed);
        report.set("checks", results);
        ArrayNode problems = report.putArray("failures");
        for (String failure : failures) {
            problems.add(failure);
        }
        Files.createDirectories(REPORT.getParent());
        Files.writeString(REPORT, MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(report) + "\n",
                StandardCharsets.UTF_8);
    }
}
