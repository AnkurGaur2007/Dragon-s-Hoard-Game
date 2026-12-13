package com.dragonshoard.web;

import com.dragonshoard.level.Campaign;
import com.dragonshoard.level.LevelGenerator;
import com.dragonshoard.model.Cell;
import com.dragonshoard.model.Level;
import com.dragonshoard.model.PieceCatalog;
import com.dragonshoard.model.Placement;
import com.dragonshoard.model.PlacementValidator;
import com.dragonshoard.model.Shape;
import com.dragonshoard.model.ValidationResult;
import com.dragonshoard.solver.ExactSolver;
import com.dragonshoard.solver.SolveResult;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** HTTP self-check: starts the real server on an ephemeral port and asserts the contract. */
public final class HttpSelfCheck {
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();
    private static final List<String> BODIES = new ArrayList<>();

    private static int passed;
    private static int failed;
    private static String base;
    private static String randomPayload;

    private HttpSelfCheck() {
    }

    public static int run() {
        long startNanos = System.nanoTime();
        HoardServer.Handle handle = HoardServer.start(0, "127.0.0.1");
        long startupMs = (System.nanoTime() - startNanos) / 1_000_000L;
        try {
            base = "http://127.0.0.1:" + handle.port();
            System.out.println("  server start: " + startupMs + " ms");
            check("server-started", handle.port() > 0, "port " + handle.port());
            check("server-startup-budget", startupMs < 3000, startupMs + " ms");
            checkMeta();
            checkCatalog();
            checkLevelList();
            checkPlayPayload();
            checkExplain();
            checkSubmit();
            checkValidationErrors();
            checkBadRequests();
            checkBadIds();
            checkRandomAndDaily();
            checkConcurrency();
            checkHeaders();
            checkStatic();
            checkDemo();
            checkTimeoutPath();
            checkRestart();
            checkDocsSync(handle);
            checkNoLeaks();
        } finally {
            handle.stop();
        }
        System.out.println("selfcheck --http: " + passed + " passed, " + failed + " failed");
        return failed;
    }

    // ---------------------------------------------------------------- endpoints

    private static void checkMeta() {
        Response r = get("/api/meta");
        check("meta-200", r.status == 200, r.detail());
        JsonNode data = data(r);
        check("meta-name", "Dragon's Hoard".equals(text(data, "name")), data == null ? null : data.toString());
        check("meta-version", text(data, "version") != null, null);
        check("meta-campaign-count", data != null && data.path("campaignCount").asInt() == 12, null);
        check("meta-tiers", data != null && data.path("tiers").isArray() && data.path("tiers").size() == 4, null);
        JsonNode tier = data == null ? null : data.path("tiers").get(0);
        check("meta-tier-fields", tier != null && tier.has("tier") && tier.has("name")
                && tier.has("w") && tier.has("h") && tier.has("itemCount"), null);
    }

    private static void checkCatalog() {
        Response r = get("/api/catalog");
        check("catalog-200", r.status == 200, r.detail());
        JsonNode data = data(r);
        check("catalog-size", data != null && data.isArray() && data.size() == 14,
                data == null ? null : "size " + data.size());
        JsonNode first = data == null ? null : data.get(0);
        check("catalog-fields", first != null && first.has("treasureId") && first.has("name")
                && first.has("glyph") && first.has("shapeId") && first.has("cells")
                && first.has("baseDensity"), null);
        check("catalog-cells", first != null && first.path("cells").isArray()
                && first.path("cells").size() == 1, null);
    }

    private static void checkLevelList() {
        Response r = get("/api/levels");
        check("levels-200", r.status == 200, r.detail());
        JsonNode data = data(r);
        check("levels-count", data != null && data.isArray() && data.size() == 12, null);
        check("levels-no-optimum", data != null && !data.toString().contains("optimum"), null);
        JsonNode first = data == null ? null : data.get(0);
        check("levels-fields", first != null && first.has("id") && first.has("name") && first.has("tier")
                && first.has("w") && first.has("h") && first.has("itemCount")
                && first.has("totalValue") && first.has("areaBound"), null);
    }

    private static void checkPlayPayload() {
        Response r = get("/api/levels/c01");
        check("level-200", r.status == 200, r.detail());
        JsonNode data = data(r);
        check("level-fields", data != null && data.has("id") && data.has("name") && data.has("tier")
                && data.has("w") && data.has("h") && data.has("seed") && data.has("totalValue")
                && data.has("areaBound") && data.has("items"), null);
        check("level-no-optimum", data != null && !data.toString().contains("optimum"), null);
        check("level-id", data != null && "c01".equals(text(data, "id")), null);
        JsonNode item = data == null ? null : data.path("items").get(0);
        check("level-item-fields", item != null && item.has("id") && item.has("treasureId")
                && item.has("shapeId") && item.has("name") && item.has("glyph") && item.has("value")
                && item.has("cellCount") && item.has("rotations"), null);
        boolean four = true;
        boolean counts = true;
        boolean indexConsistent = true;
        boolean shapeMatch = true;
        if (data != null) {
            for (JsonNode it : data.path("items")) {
                JsonNode rotations = it.path("rotations");
                four &= rotations.isArray() && rotations.size() == 4;
                if (!rotations.isArray() || rotations.size() != 4) {
                    continue;
                }
                int cells = rotations.get(0).size();
                for (JsonNode rot : rotations) {
                    counts &= rot.size() == cells;
                }
                counts &= cells == it.path("cellCount").asInt();
                indexConsistent &= indexConsistent(rotations);
                shapeMatch &= shapeMatch(text(it, "shapeId"), rotations);
            }
        }
        check("level-rotations-four", four, null);
        check("level-rotations-counts", counts, null);
        check("level-rotations-index-order", indexConsistent, null);
        check("level-rotations-match-shape", shapeMatch, null);
        if (data == null) {
            return;
        }
        int sum = 0;
        for (JsonNode it : data.path("items")) {
            sum += it.path("value").asInt();
        }
        check("level-total-value", data.path("totalValue").asInt() == sum, data.path("totalValue").asInt()
                + " vs " + sum);
        check("level-area-bound", data.path("areaBound").asInt() > 0, null);
        JsonNode listed = null;
        for (JsonNode entry : data(get("/api/levels"))) {
            if ("c01".equals(text(entry, "id"))) {
                listed = entry;
            }
        }
        check("level-total-value-matches-list", listed != null
                && listed.path("totalValue").asInt() == data.path("totalValue").asInt(), null);
        check("level-areabound-matches-list", listed != null
                && listed.path("areaBound").asInt() == data.path("areaBound").asInt(), null);
    }

    private static boolean indexConsistent(JsonNode rotations) {
        List<Cell> first = cells(rotations.get(0));
        int height = 0;
        for (Cell c : first) {
            height = Math.max(height, c.y() + 1);
        }
        List<Cell> turned = new ArrayList<>();
        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        for (Cell c : first) {
            Cell t = new Cell(height - 1 - c.y(), c.x());
            turned.add(t);
            minX = Math.min(minX, t.x());
            minY = Math.min(minY, t.y());
        }
        List<Cell> expected = new ArrayList<>();
        for (Cell t : turned) {
            expected.add(new Cell(t.x() - minX, t.y() - minY));
        }
        return expected.equals(cells(rotations.get(1)));
    }

    private static boolean shapeMatch(String shapeId, JsonNode rotations) {
        try {
            Shape shape = PieceCatalog.byId(shapeId);
            for (int t = 0; t < 4; t++) {
                Set<String> actual = new HashSet<>();
                for (Cell c : cells(rotations.get(t))) {
                    actual.add(c.x() + "," + c.y());
                }
                Set<String> expected = new HashSet<>();
                for (Cell c : shape.rotation(t).cells()) {
                    expected.add(c.x() + "," + c.y());
                }
                if (!actual.equals(expected)) {
                    return false;
                }
            }
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static void checkExplain() {
        Response r = get("/api/levels/c01/explain");
        check("explain-200", r.status == 200, r.detail());
        JsonNode data = data(r);
        check("explain-fields", data != null && data.has("capacity") && data.has("rows")
                && data.has("table") && data.has("chosenItemIds") && data.has("ceiling"), null);
        check("explain-no-optimum", data != null && !data.toString().contains("optimum"), null);
        if (data == null) {
            return;
        }
        int capacity = data.path("capacity").asInt();
        int rows = data.path("rows").size();
        check("explain-table-rows", data.path("table").size() == rows + 1, null);
        check("explain-table-cols", data.path("table").get(0).size() == capacity + 1, null);
        check("explain-ceiling-matches-table",
                data.path("table").get(0).get(capacity).asInt() == data.path("ceiling").asInt(), null);
        check("explain-chosen", data.path("chosenItemIds").size() > 0, null);
        JsonNode play = data(get("/api/levels/c01"));
        check("explain-ceiling-matches-play", play != null
                && play.path("areaBound").asInt() == data.path("ceiling").asInt(), null);
        check("explain-rows-in-id-order", explainRowsOrdered(data.path("rows")), null);
    }

    private static boolean explainRowsOrdered(JsonNode rows) {
        int previous = -1;
        for (JsonNode row : rows) {
            int id = row.path("itemId").asInt();
            if (id <= previous) {
                return false;
            }
            previous = id;
        }
        return rows.size() > 0;
    }

    private static void checkSubmit() {
        Campaign.Entry c01 = campaign("c01");
        JsonNode optimal = MAPPER.valueToTree(c01.optimumPlacements().stream()
                .map(p -> java.util.Map.of("itemId", p.itemId(), "turns", p.turns(),
                        "x", p.x(), "y", p.y()))
                .toList());
        Response r = post("/api/levels/c01/submit", "{\"placements\":" + optimal + "}");
        check("submit-optimal-200", r.status == 200, r.detail());
        JsonNode data = data(r);
        check("submit-optimal-valid", data != null && data.path("valid").asBoolean(), null);
        check("submit-optimal-perfect", data != null && data.path("perfect").asBoolean(), null);
        check("submit-optimal-ratio", data != null && data.path("ratio").asDouble() == 1.0, null);
        check("submit-optimal-stars", data != null && data.path("stars").asInt() == 3, null);
        check("submit-optimal-title", data != null && "Dragon's Heir".equals(text(data, "title")), null);
        check("submit-optimal-score", data != null && data.path("score").asInt() == c01.optimumValue(), null);
        check("submit-optimal-missed-empty", data != null && data.path("missed").size() == 0, null);
        check("submit-result-blocks", data != null && data.has("optimum") && data.has("greedy")
                && data.has("ceiling") && data.has("emptyCells"), null);
        check("submit-optimum-block", data != null && data.path("optimum").path("value").asInt()
                == c01.optimumValue(), null);

        Response empty = post("/api/levels/c01/submit", "{\"placements\":[]}");
        JsonNode e = data(empty);
        check("submit-empty-200", empty.status == 200, empty.detail());
        check("submit-empty-score", e != null && e.path("score").asInt() == 0, null);
        check("submit-empty-stars", e != null && e.path("stars").asInt() == 0, null);
        check("submit-empty-title", e != null && "Kobold's Dupe".equals(text(e, "title")), null);
        check("submit-empty-ratio", e != null && e.path("ratio").asDouble() == 0.0, null);
        JsonNode c01play = data(get("/api/levels/c01"));
        int boardCells = c01play == null ? 0 : c01play.path("w").asInt() * c01play.path("h").asInt();
        check("submit-empty-cells", e != null && e.path("emptyCells").asInt() == boardCells, null);

        Placement first = c01.optimumPlacements().get(0);
        String partial = "{\"placements\":[{\"itemId\":" + first.itemId() + ",\"turns\":" + first.turns()
                + ",\"x\":" + first.x() + ",\"y\":" + first.y() + "}]}";
        Response p = post("/api/levels/c01/submit", partial);
        JsonNode pd = data(p);
        int score = 0;
        int cellsUsed = 0;
        for (JsonNode item : c01play.path("items")) {
            if (item.path("id").asInt() == first.itemId()) {
                score = item.path("value").asInt();
                cellsUsed = item.path("cellCount").asInt();
            }
        }
        check("submit-partial-empty-cells", pd != null
                && pd.path("emptyCells").asInt() == boardCells - cellsUsed, null);
        double ratio = Math.round(score * 10000.0 / c01.optimumValue()) / 10000.0;
        int stars = ratio >= 0.90 ? 3 : ratio >= 0.75 ? 2 : ratio >= 0.50 ? 1 : 0;
        check("submit-partial-score", pd != null && pd.path("score").asInt() == score, null);
        check("submit-partial-ratio", pd != null && pd.path("ratio").asDouble() == ratio, null);
        check("submit-partial-stars", pd != null && pd.path("stars").asInt() == stars, null);
        check("submit-partial-missed", pd != null && pd.path("missed").size() > 0, null);
    }

    private static void checkValidationErrors() {
        check("invalid-unknown-item", invalid("{\"placements\":[{\"itemId\":999,\"turns\":0,\"x\":0,\"y\":0}]}",
                "UNKNOWN_ITEM") == null, null);
        check("invalid-duplicate", invalid("{\"placements\":[{\"itemId\":0,\"turns\":0,\"x\":0,\"y\":0},"
                + "{\"itemId\":0,\"turns\":0,\"x\":1,\"y\":0}]}", "DUPLICATE_ITEM") == null, null);
        check("invalid-rotation", invalid("{\"placements\":[{\"itemId\":0,\"turns\":4,\"x\":0,\"y\":0}]}",
                "BAD_ROTATION") == null, null);
        check("invalid-out-of-bounds", invalid("{\"placements\":[{\"itemId\":0,\"turns\":0,\"x\":99,\"y\":99}]}",
                "OUT_OF_BOUNDS") == null, null);

        Campaign.Entry c01 = campaign("c01");
        Placement a = c01.optimumPlacements().get(0);
        String overlap = "{\"placements\":[{\"itemId\":" + a.itemId() + ",\"turns\":" + a.turns()
                + ",\"x\":" + a.x() + ",\"y\":" + a.y() + "},"
                + "{\"itemId\":" + c01.optimumPlacements().get(1).itemId() + ",\"turns\":" + a.turns()
                + ",\"x\":" + a.x() + ",\"y\":" + a.y() + "}]}";
        MapCode overlapCode = invalidCode(overlap);
        check("invalid-overlap", "OVERLAP".equals(overlapCode.code), overlapCode.detail);

        StringBuilder many = new StringBuilder("{\"placements\":[");
        for (int i = 0; i < 21; i++) {
            if (i > 0) {
                many.append(',');
            }
            many.append("{\"itemId\":0,\"turns\":0,\"x\":0,\"y\":0}");
        }
        many.append("]}");
        Response over = post("/api/levels/c01/submit", many.toString());
        check("invalid-too-many", over.status == 422 || over.status == 400, over.detail());

        Response nonInt = post("/api/levels/c01/submit",
                "{\"placements\":[{\"itemId\":\"0\",\"turns\":0,\"x\":0,\"y\":0}]}");
        check("invalid-non-integer", nonInt.status == 422, nonInt.detail());
    }

    private static void checkBadRequests() {
        Response malformed = post("/api/levels/c01/submit", "{not json");
        check("malformed-json-400", malformed.status == 400, malformed.detail());
        check("malformed-json-code", "MALFORMED_JSON".equals(errorCode(malformed)), null);

        Response big = post("/api/levels/c01/submit", "{\"placements\":[],\"pad\":\"" + "x".repeat(9000) + "\"}");
        check("oversized-413", big.status == 413, big.detail());
        check("oversized-code", "PAYLOAD_TOO_LARGE".equals(errorCode(big)), null);

        Response unknown = get("/api/nope");
        check("unknown-route-404", unknown.status == 404, unknown.detail());
        check("unknown-route-code", "NOT_FOUND".equals(errorCode(unknown)), null);

        Response wrongMethod = post("/api/meta", "{}");
        check("wrong-method-405", wrongMethod.status == 405, wrongMethod.detail());
        check("wrong-method-code", "METHOD_NOT_ALLOWED".equals(errorCode(wrongMethod)), null);

        Response badTier = get("/api/random?tier=9");
        check("random-bad-tier-400", badTier.status == 400, badTier.detail());
        Response badSeed = get("/api/random?seed=99999999999");
        check("random-bad-seed-400", badSeed.status == 400, badSeed.detail());
    }

    private static void checkBadIds() {
        check("id-r-tier-9", badId("r:9:1"), null);
        check("id-r-negative-seed", badId("r:1:-1"), null);
        check("id-r-trailing", badId("r:1:1x"), null);
        check("id-r-seed-too-big", badId("r:1:2147483648"), null);
        check("id-daily-old", badId("d:2020-01-01"), null);
        check("id-daily-invalid", badId("d:2026-13-01"), null);
        check("id-campaign-99", badId("c99"), null);
        check("id-campaign-format", badId("c1"), null);
        check("id-traversal", badId("..%2F..%2Fetc%2Fpasswd"), null);
        check("id-encoded-slash", badId("..%252F..%252Fetc"), null);
    }

    private static boolean badId(String id) {
        Response r = get("/api/levels/" + id);
        return r.status == 404 && !r.body.contains("Exception") && !r.body.contains("at com.");
    }

    private static void checkRandomAndDaily() {
        Response a = get("/api/random?tier=2&seed=12345");
        Response b = get("/api/random?tier=2&seed=12345");
        check("random-200", a.status == 200, a.detail());
        JsonNode ad = data(a);
        check("random-id-echo", ad != null && "r:2:12345".equals(text(ad, "id")), null);
        check("random-level-inline", ad != null && ad.path("level").has("items"), null);
        check("random-no-optimum", ad != null && !ad.path("level").toString().contains("optimum"), null);
        check("random-deterministic", ad != null && b.json != null
                && ad.toString().equals(data(b).toString()), null);
        randomPayload = ad == null ? null : ad.toString();

        String today = LevelIds.today().toString();
        Response d1 = get("/api/daily?date=" + today);
        Response d2 = get("/api/daily?date=" + today);
        check("daily-200", d1.status == 200, d1.detail());
        JsonNode dd = data(d1);
        check("daily-id", dd != null && ("d:" + today).equals(text(dd, "id")), null);
        check("daily-deterministic", dd != null && d2.json != null
                && dd.toString().equals(data(d2).toString()), null);
        String other = LevelIds.today().minusDays(1).toString();
        Response d3 = get("/api/daily?date=" + other);
        check("daily-different-dates", dd != null && d3.json != null
                && !dd.toString().equals(data(d3).toString()), null);
        check("daily-default-today", get("/api/daily").status == 200, null);
        Response out = get("/api/daily?date=2020-01-01");
        check("daily-out-of-window-404", out.status == 404 && "LEVEL_NOT_FOUND".equals(errorCode(out)), null);
    }

    private static void checkConcurrency() {
        Campaign.Entry c01 = campaign("c01");
        JsonNode optimal = MAPPER.valueToTree(c01.optimumPlacements().stream()
                .map(p -> java.util.Map.of("itemId", p.itemId(), "turns", p.turns(),
                        "x", p.x(), "y", p.y()))
                .toList());
        String body = "{\"placements\":" + optimal + "}";
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Callable<Response>> submits = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                submits.add(() -> post("/api/levels/c01/submit", body));
            }
            List<Future<Response>> results = pool.invokeAll(submits);
            int ok = 0;
            int bad = 0;
            for (Future<Response> f : results) {
                int status = f.get().status;
                if (status == 200) {
                    ok++;
                } else if (status != 429) {
                    bad++;
                }
            }
            check("concurrent-submits", ok == 8 && bad == 0, "ok " + ok + " other " + bad);

            List<Callable<Response>> randoms = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                int seed = 700 + i;
                randoms.add(() -> get("/api/random?tier=2&seed=" + seed));
            }
            List<Future<Response>> rresults = pool.invokeAll(randoms);
            int success = 0;
            int busy = 0;
            int error = 0;
            for (Future<Response> f : rresults) {
                int status = f.get().status;
                if (status == 200) {
                    success++;
                } else if (status == 429) {
                    busy++;
                } else {
                    error++;
                }
            }
            check("concurrent-random", success > 0 && error == 0,
                    "ok " + success + " busy " + busy + " error " + error);
        } catch (Exception e) {
            check("concurrent-submits", false, e.getClass().getSimpleName());
        } finally {
            pool.shutdownNow();
        }
    }

    private static void checkHeaders() {
        Response r = get("/api/meta");
        check("header-csp", r.headers.firstValue("content-security-policy")
                .orElse("").contains("default-src 'self'"), null);
        check("header-csp-no-unsafe-inline", !r.headers.firstValue("content-security-policy")
                .orElse("").contains("unsafe-inline"), null);
        check("header-nosniff", "nosniff".equals(r.headers.firstValue("x-content-type-options").orElse("")), null);
        check("header-referrer", "no-referrer".equals(r.headers.firstValue("referrer-policy").orElse("")), null);
        check("header-no-store", "no-store".equals(r.headers.firstValue("cache-control").orElse("")), null);
        Response err = get("/api/nope");
        check("header-error-route", err.headers.firstValue("content-security-policy").isPresent(), null);
        check("header-error-no-store", "no-store".equals(err.headers.firstValue("cache-control").orElse("")), null);
        Response big = post("/api/levels/c01/submit", "{\"placements\":[],\"pad\":\"" + "x".repeat(9000) + "\"}");
        check("header-413-csp", big.headers.firstValue("content-security-policy").isPresent(), null);
        check("header-413-nosniff", "nosniff".equals(big.headers.firstValue("x-content-type-options")
                .orElse("")), null);
        Response wrongMethod = get("/api/levels/c01/submit");
        check("header-405-get-submit", wrongMethod.status == 405, wrongMethod.detail());
    }

    private static void checkStatic() {
        Response r = get("/");
        check("static-index-200", r.status == 200, r.detail());
        check("static-index-html", r.headers.firstValue("content-type").orElse("").contains("text/html"), null);
        check("static-index-no-cache",
                "no-cache".equals(r.headers.firstValue("cache-control").orElse("")), null);
        check("static-nosniff", "nosniff".equals(r.headers.firstValue("x-content-type-options").orElse("")), null);
        Response traversal = get("/..%2f..%2fetc%2fpasswd");
        check("static-traversal-rejected", traversal.status == 404 || traversal.status == 400,
                traversal.detail());
        check("static-missing-404", get("/nope.html").status == 404, null);
    }

    private static void checkDemo() {
        Response r = get("/api/demo");
        check("demo-200", r.status == 200, r.detail());
        JsonNode data = data(r);
        check("demo-fields", data != null && data.has("level") && data.has("explain")
                && data.has("optimum") && data.has("greedy") && data.has("ceiling"), null);
        if (data == null) {
            return;
        }
        check("demo-level-id", "x1".equals(text(data.path("level"), "id")), null);
        check("demo-level-no-optimum", !data.path("level").toString().contains("optimum"), null);
        Level level = LevelGenerator.generateAccepted(1, 7).level().withId("x1");
        List<Placement> placements = new ArrayList<>();
        for (JsonNode p : data.path("optimum").path("placements")) {
            placements.add(new Placement(p.path("itemId").asInt(), p.path("turns").asInt(),
                    p.path("x").asInt(), p.path("y").asInt()));
        }
        ValidationResult v = PlacementValidator.validate(level, placements);
        check("demo-optimum-validates", v.valid(), v.errors().toString());
        SolveResult fresh = ExactSolver.solve(level, 1500, 20_000_000L);
        check("demo-optimum-exact", data.path("optimum").path("value").asInt() == fresh.value(),
                data.path("optimum").path("value").asInt() + " vs " + fresh.value());
        check("demo-ceiling", data.path("ceiling").asInt() == fresh.areaBound(), null);
        check("demo-greedy-not-better", data.path("greedy").path("value").asInt() <= fresh.value(), null);
    }

    private static void checkTimeoutPath() {
        String original = base;
        HoardServer.Handle slow = HoardServer.start(0, "127.0.0.1", 0L);
        try {
            base = "http://127.0.0.1:" + slow.port();
            Response r = get("/api/random?tier=1&seed=424242");
            check("timeout-503", r.status == 503, r.detail());
            check("timeout-code", "LEVEL_UNAVAILABLE".equals(errorCode(r)), null);
            check("timeout-campaign-still-served", get("/api/levels/c01").status == 200, null);
        } finally {
            slow.stop();
            base = original;
        }
        Response retry = get("/api/random?tier=1&seed=424242");
        check("timeout-retry-works", retry.status == 200, retry.detail());
    }

    private static void checkRestart() {
        String original = base;
        long startNanos = System.nanoTime();
        HoardServer.Handle second = HoardServer.start(0, "127.0.0.1");
        long ms = (System.nanoTime() - startNanos) / 1_000_000L;
        try {
            check("restart-start", ms < 3000, ms + " ms");
            base = "http://127.0.0.1:" + second.port();
            Response r = get("/api/random?tier=2&seed=12345");
            check("restart-same-level", randomPayload != null && data(r) != null
                    && randomPayload.equals(data(r).toString()), null);
            check("restart-cache-empty", second.service().cacheSize() <= 1,
                    "cache " + second.service().cacheSize());
            check("restart-meta-ok", get("/api/meta").status == 200, null);
        } finally {
            second.stop();
            base = original;
        }
    }

    private static void checkDocsSync(HoardServer.Handle handle) {
        List<String> documented = new ArrayList<>();
        try {
            List<String> lines = Files.readAllLines(Path.of("docs/PROJECT_CONTRACT.md"));
            boolean inside = false;
            for (String raw : lines) {
                String line = raw.trim();
                if (line.startsWith("<!-- routes:start")) {
                    inside = true;
                    continue;
                }
                if (line.startsWith("<!-- routes:end")) {
                    inside = false;
                    continue;
                }
                if (inside && !line.isEmpty()) {
                    documented.add(line);
                }
            }
        } catch (Exception e) {
            check("docs-sync", false, "docs/PROJECT_CONTRACT.md not readable: " + e.getMessage());
            return;
        }
        Set<String> registered = new HashSet<>();
        for (Routes.Route r : handle.routes()) {
            registered.add(r.label());
        }
        Set<String> docs = new HashSet<>(documented);
        boolean same = registered.equals(docs);
        String missing = registered.stream().filter(r -> !docs.contains(r)).toList().toString();
        String extra = docs.stream().filter(d -> !registered.contains(d)).toList().toString();
        check("docs-sync", same && !documented.isEmpty(),
                "missing in docs " + missing + " extra in docs " + extra);
    }

    private static void checkNoLeaks() {
        boolean leak = false;
        String sample = "";
        for (String body : BODIES) {
            if (body.contains("Exception") || body.contains("at com.") || body.contains("C:\\")
                    || body.contains("/home/") || body.contains("java.lang.")) {
                leak = true;
                sample = body.length() > 120 ? body.substring(0, 120) : body;
                break;
            }
        }
        check("no-stack-traces", !leak, sample);
    }

    // ---------------------------------------------------------------- helpers

    private static Campaign.Entry campaign(String id) {
        for (Campaign.Entry e : Campaign.loadResource()) {
            if (e.level().id().equals(id)) {
                return e;
            }
        }
        throw new IllegalStateException("campaign level missing: " + id);
    }

    private static String invalid(String body, String code) {
        MapCode result = invalidCode(body);
        return code.equals(result.code) ? null : result.detail;
    }

    private record MapCode(String code, String detail) {
    }

    private static MapCode invalidCode(String body) {
        Response r = post("/api/levels/c01/submit", body);
        String code = errorCode(r);
        String placementCode = null;
        boolean details = false;
        if (r.json != null) {
            JsonNode error = r.json.path("error");
            details = error.path("details").isArray() && error.path("details").size() > 0
                    && error.path("details").get(0).has("index");
            if (details) {
                placementCode = text(error.path("details").get(0), "code");
            }
        }
        String detail = "status " + r.status + " code " + code + " placement " + placementCode
                + " details " + details;
        if (r.status != 422 || !"INVALID_PLACEMENT".equals(code) || !details) {
            return new MapCode("BAD", detail);
        }
        return new MapCode(placementCode, detail);
    }

    private static Response get(String path) {
        return send("GET", path, null);
    }

    private static Response post(String path, String body) {
        return send("POST", path, body);
    }

    private static Response send(String method, String path, String body) {
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(base + path))
                    .timeout(Duration.ofSeconds(20));
            if ("POST".equals(method)) {
                builder.header("Content-Type", "application/json");
                builder.POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
            } else {
                builder.GET();
            }
            HttpResponse<String> response = CLIENT.send(builder.build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            JsonNode json = null;
            try {
                json = MAPPER.readTree(response.body());
            } catch (Exception ignored) {
                // non-JSON bodies are fine for the static checks
            }
            BODIES.add(response.body());
            return new Response(response.statusCode(), response.headers(), response.body(), json);
        } catch (Exception e) {
            return new Response(-1, null, e.getClass().getSimpleName(), null);
        }
    }

    private static JsonNode data(Response response) {
        return response.json == null ? null : response.json.path("data");
    }

    private static String text(JsonNode node, String field) {
        if (node == null) {
            return null;
        }
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }

    private static String errorCode(Response response) {
        if (response.json == null) {
            return null;
        }
        JsonNode code = response.json.path("error").get("code");
        return code == null ? null : code.asText();
    }

    private static List<Cell> cells(JsonNode array) {
        List<Cell> out = new ArrayList<>();
        for (JsonNode pair : array) {
            out.add(new Cell(pair.get(0).asInt(), pair.get(1).asInt()));
        }
        return out;
    }

    private static void check(String name, boolean ok, String detail) {
        if (ok) {
            passed++;
            System.out.println("PASS " + name);
        } else {
            failed++;
            System.out.println("FAIL " + name + (detail == null || detail.isEmpty() ? "" : ": " + detail));
        }
    }

    private record Response(int status, java.net.http.HttpHeaders headers, String body, JsonNode json) {
        String detail() {
            String text = body == null ? "" : body;
            if (text.length() > 140) {
                text = text.substring(0, 140);
            }
            return "status " + status + " body " + text;
        }
    }
}
