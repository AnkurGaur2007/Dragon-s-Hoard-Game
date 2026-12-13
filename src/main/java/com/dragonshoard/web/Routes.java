package com.dragonshoard.web;

import com.dragonshoard.model.Placement;
import com.dragonshoard.model.ValidationResult;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.javalin.http.Context;
import io.javalin.http.Handler;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** The single route table: registration and the documentation sync check both read it. */
public final class Routes {
    public static final int MAX_PLACEMENTS = 20;

    public record Route(String method, String path, Handler handler) {
        public String label() {
            return method + " " + path;
        }
    }

    private interface Body {
        Object run(Context ctx) throws Exception;
    }

    private Routes() {
    }

    public static List<Route> build(LevelService service) {
        List<Route> routes = new ArrayList<>();
        routes.add(new Route("GET", "/api/meta", wrap(ctx -> Payloads.meta(service.campaignEntries()))));
        routes.add(new Route("GET", "/api/catalog", wrap(ctx -> Payloads.catalog())));
        routes.add(new Route("GET", "/api/levels", wrap(ctx -> Payloads.campaignList(service.campaignEntries()))));
        routes.add(new Route("GET", "/api/levels/{id}", wrap(ctx -> {
            LevelIds.Ref ref = LevelIds.parse(ctx.pathParam("id"));
            return Payloads.play(service.resolve(ref));
        })));
        routes.add(new Route("GET", "/api/levels/{id}/explain", wrap(ctx -> {
            LevelIds.Ref ref = LevelIds.parse(ctx.pathParam("id"));
            return Payloads.explain(service.resolve(ref).level());
        })));
        routes.add(new Route("GET", "/api/levels/{id}/solution", wrap(ctx -> {
            LevelIds.Ref ref = LevelIds.parse(ctx.pathParam("id"));
            return Payloads.solution(service.resolve(ref));
        })));
        routes.add(new Route("POST", "/api/levels/{id}/submit", wrap(ctx -> submit(ctx, service))));
        routes.add(new Route("GET", "/api/random", wrap(ctx -> {
            int tier = tierParam(ctx);
            Long requested = seedParam(ctx);
            long seed = requested == null ? randomSeed() : requested;
            LevelData data = service.resolve(new LevelIds.Random(tier, seed));
            ObjectNode out = Json.MAPPER.createObjectNode();
            out.put("id", LevelIds.randomId(tier, seed));
            out.set("level", Payloads.play(data));
            return out;
        })));
        routes.add(new Route("GET", "/api/daily", wrap(ctx -> {
            String text = ctx.queryParam("date");
            LocalDate date = text == null ? LevelIds.today() : LevelIds.parseDate(text);
            LevelData data = service.daily(date);
            ObjectNode out = Json.MAPPER.createObjectNode();
            out.put("id", LevelIds.dailyId(date));
            out.set("level", Payloads.play(data));
            return out;
        })));
        routes.add(new Route("GET", "/api/demo", wrap(ctx -> {
            LevelData data = service.demo();
            ObjectNode out = Json.MAPPER.createObjectNode();
            out.set("level", Payloads.play(data));
            out.set("explain", Payloads.explain(data.level()));
            out.set("optimum", Payloads.optimum(data));
            out.set("greedy", Payloads.greedy(data.level()));
            out.put("ceiling", data.ceiling());
            return out;
        })));
        return List.copyOf(routes);
    }

    private static Handler wrap(Body body) {
        return ctx -> {
            try {
                Json.send(ctx, 200, Json.ok(body.run(ctx)));
            } catch (ApiException e) {
                Json.sendError(ctx, e);
            }
        };
    }

    private static Object submit(Context ctx, LevelService service) {
        if (ctx.contentLength() > Json.MAX_BODY_BYTES) {
            throw new ApiException(413, "PAYLOAD_TOO_LARGE", "request body must be at most 8 KiB");
        }
        JsonNode body = Json.parse(ctx.bodyAsBytes());
        if (!body.isObject()) {
            throw new ApiException(400, "MALFORMED_JSON", "request body must be a JSON object");
        }
        JsonNode list = body.get("placements");
        if (list == null || !list.isArray()) {
            throw new ApiException(400, "MALFORMED_JSON", "placements must be an array");
        }
        if (list.size() > MAX_PLACEMENTS) {
            ArrayNode details = Json.MAPPER.createArrayNode();
            ObjectNode d = details.addObject();
            d.put("index", MAX_PLACEMENTS);
            d.put("code", "TOO_MANY_PLACEMENTS");
            d.put("message", "at most " + MAX_PLACEMENTS + " placements are allowed");
            throw new ApiException(400, "MALFORMED_JSON",
                    "placements must hold at most " + MAX_PLACEMENTS + " entries", details);
        }

        List<Placement> placements = new ArrayList<>(list.size());
        for (int i = 0; i < list.size(); i++) {
            JsonNode node = list.get(i);
            if (!node.isObject()) {
                throw fieldError(i, "placement must be an object");
            }
            int itemId = intField(node, "itemId", i);
            int turns = intField(node, "turns", i);
            int x = intField(node, "x", i);
            int y = intField(node, "y", i);
            placements.add(new Placement(itemId, turns, x, y));
        }

        LevelIds.Ref ref = LevelIds.parse(ctx.pathParam("id"));
        LevelData data = service.resolve(ref);
        ValidationResult validation = com.dragonshoard.model.PlacementValidator.validate(data.level(), placements);
        if (!validation.valid()) {
            ArrayNode details = Json.MAPPER.createArrayNode();
            for (ValidationResult.Error e : validation.errors()) {
                ObjectNode d = details.addObject();
                d.put("index", e.index());
                d.put("code", e.code());
                d.put("message", e.message());
            }
            throw new ApiException(422, "INVALID_PLACEMENT", "placements are not valid", details);
        }
        return Payloads.submit(data, validation, placements);
    }

    private static int intField(JsonNode node, String field, int index) {
        JsonNode value = node.get(field);
        if (value == null || !value.isIntegralNumber() || !value.canConvertToInt()) {
            throw fieldError(index, field + " must be an integer");
        }
        return value.intValue();
    }

    private static ApiException fieldError(int index, String message) {
        ArrayNode details = Json.MAPPER.createArrayNode();
        ObjectNode d = details.addObject();
        d.put("index", index);
        d.put("code", "INVALID_FIELD");
        d.put("message", message);
        return new ApiException(422, "INVALID_PLACEMENT", message, details);
    }

    private static final java.security.SecureRandom RANDOM = new java.security.SecureRandom();

    /** Uniform in 0..MAX_SEED (both inclusive). */
    private static long randomSeed() {
        return RANDOM.nextLong() & LevelIds.MAX_SEED;
    }

    private static int tierParam(Context ctx) {
        String text = ctx.queryParam("tier");
        if (text == null || text.isEmpty()) {
            return 1;
        }
        int tier;
        try {
            tier = Integer.parseInt(text);
        } catch (NumberFormatException e) {
            throw new ApiException(400, "BAD_REQUEST", "tier must be 1..4");
        }
        if (tier < 1 || tier > 4) {
            throw new ApiException(400, "BAD_REQUEST", "tier must be 1..4");
        }
        return tier;
    }

    private static Long seedParam(Context ctx) {
        String text = ctx.queryParam("seed");
        if (text == null || text.isEmpty()) {
            return null;
        }
        long seed;
        try {
            seed = Long.parseLong(text);
        } catch (NumberFormatException e) {
            throw new ApiException(400, "BAD_REQUEST", "seed must be 0..2147483647");
        }
        if (seed < 0 || seed > LevelIds.MAX_SEED) {
            throw new ApiException(400, "BAD_REQUEST", "seed must be 0..2147483647");
        }
        return seed;
    }
}
