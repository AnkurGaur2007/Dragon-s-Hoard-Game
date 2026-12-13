package com.dragonshoard.web;

import com.dragonshoard.level.Campaign;
import com.dragonshoard.level.LevelGenerator;
import com.dragonshoard.model.Cell;
import com.dragonshoard.model.Item;
import com.dragonshoard.model.Level;
import com.dragonshoard.model.PieceCatalog;
import com.dragonshoard.model.Placement;
import com.dragonshoard.model.Shape;
import com.dragonshoard.model.Treasure;
import com.dragonshoard.model.ValidationResult;
import com.dragonshoard.solver.AreaKnapsack;
import com.dragonshoard.solver.GreedySolver;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** Builds the JSON documents of the public API. Play payloads never carry the optimum. */
public final class Payloads {
    public static final String GAME_NAME = "Dragon's Hoard";
    public static final String VERSION = "1.0.0";

    private Payloads() {
    }

    public static ObjectNode meta(List<Campaign.Entry> campaign) {
        ObjectNode n = Json.MAPPER.createObjectNode();
        n.put("name", GAME_NAME);
        n.put("version", VERSION);
        n.put("campaignCount", campaign.size());
        ArrayNode tiers = n.putArray("tiers");
        for (int tier = 1; tier <= 4; tier++) {
            ObjectNode t = tiers.addObject();
            t.put("tier", tier);
            t.put("name", LevelGenerator.tierName(tier));
            t.put("w", LevelGenerator.boardW(tier));
            t.put("h", LevelGenerator.boardH(tier));
            t.put("itemCount", LevelGenerator.itemCount(tier));
        }
        return n;
    }

    public static ArrayNode catalog() {
        ArrayNode out = Json.MAPPER.createArrayNode();
        for (Treasure treasure : Treasure.all()) {
            ObjectNode n = out.addObject();
            n.put("treasureId", treasure.id());
            n.put("name", treasure.name());
            n.put("glyph", treasure.glyphId());
            n.put("shapeId", treasure.shapeId());
            ArrayNode cells = n.putArray("cells");
            for (Cell c : PieceCatalog.byId(treasure.shapeId()).cells()) {
                ArrayNode p = cells.addArray();
                p.add(c.x());
                p.add(c.y());
            }
            n.put("baseDensity", treasure.baseDensity());
        }
        return out;
    }

    public static ArrayNode campaignList(List<Campaign.Entry> campaign) {
        ArrayNode out = Json.MAPPER.createArrayNode();
        for (Campaign.Entry e : campaign) {
            ObjectNode n = out.addObject();
            n.put("id", e.level().id());
            n.put("name", e.level().name());
            n.put("tier", e.level().tier());
            n.put("w", e.level().w());
            n.put("h", e.level().h());
            n.put("itemCount", e.level().items().size());
            n.put("totalValue", totalValue(e.level()));
            n.put("areaBound", e.areaBound());
        }
        return out;
    }

    public static ObjectNode play(LevelData data) {
        Level level = data.level();
        ObjectNode n = Json.MAPPER.createObjectNode();
        n.put("id", level.id());
        n.put("name", level.name());
        n.put("tier", level.tier());
        n.put("w", level.w());
        n.put("h", level.h());
        n.put("seed", level.seed());
        n.put("totalValue", totalValue(level));
        n.put("areaBound", data.ceiling());
        ArrayNode items = n.putArray("items");
        for (Item item : level.items()) {
            ObjectNode o = items.addObject();
            o.put("id", item.id());
            o.put("treasureId", item.treasureId());
            o.put("shapeId", item.shapeId());
            o.put("name", item.name());
            o.put("glyph", Treasure.byShape(item.shapeId()).glyphId());
            o.put("value", item.value());
            o.put("cellCount", item.cells());
            ArrayNode rotations = o.putArray("rotations");
            for (List<Cell> cells : indexRotations(item.shape())) {
                ArrayNode arr = rotations.addArray();
                for (Cell c : cells) {
                    ArrayNode p = arr.addArray();
                    p.add(c.x());
                    p.add(c.y());
                }
            }
        }
        return n;
    }

    public static ObjectNode explain(Level level) {
        AreaKnapsack.AreaResult result = AreaKnapsack.solve(level);
        ObjectNode n = Json.MAPPER.createObjectNode();
        n.put("capacity", level.boardCells());
        ArrayNode rows = n.putArray("rows");
        for (Item item : level.items()) {
            ObjectNode r = rows.addObject();
            r.put("itemId", item.id());
            r.put("name", item.name());
            r.put("cells", item.cells());
            r.put("value", item.value());
        }
        ArrayNode table = n.putArray("table");
        for (int[] row : result.table()) {
            ArrayNode cells = table.addArray();
            for (int v : row) {
                cells.add(v);
            }
        }
        ArrayNode chosen = n.putArray("chosenItemIds");
        for (int id : result.chosenIds()) {
            chosen.add(id);
        }
        n.put("ceiling", result.bestValue());
        return n;
    }

    public static ObjectNode optimum(LevelData data) {
        ObjectNode n = Json.MAPPER.createObjectNode();
        n.put("value", data.optimumValue());
        n.set("placements", placementList(data.optimumPlacements()));
        n.put("statesExplored", data.statesExplored());
        n.put("solveMs", data.solveMs());
        return n;
    }

    public static ObjectNode solution(LevelData data) {
        ObjectNode n = Json.MAPPER.createObjectNode();
        n.put("value", data.optimumValue());
        n.set("placements", placementList(data.optimumPlacements()));
        return n;
    }

    public static ObjectNode greedy(Level level) {
        GreedySolver.GreedyResult result = GreedySolver.byDensity(level);
        ObjectNode n = Json.MAPPER.createObjectNode();
        n.put("value", result.value());
        n.set("placements", placementList(result.placements()));
        return n;
    }

    public static ObjectNode submit(LevelData data, ValidationResult validation, List<Placement> submitted) {
        Level level = data.level();
        int score = validation.score();
        int optimum = data.optimumValue();
        double ratio = optimum <= 0 ? 0.0 : Math.round(score * 10000.0 / optimum) / 10000.0;
        boolean perfect = optimum > 0 && score == optimum;
        int stars;
        if (perfect || ratio >= 0.90) {
            stars = 3;
        } else if (ratio >= 0.75) {
            stars = 2;
        } else if (ratio >= 0.50) {
            stars = 1;
        } else {
            stars = 0;
        }

        ObjectNode n = Json.MAPPER.createObjectNode();
        n.put("valid", true);
        n.put("score", score);
        n.put("ratio", ratio);
        n.put("stars", stars);
        n.put("perfect", perfect);
        n.put("title", title(perfect, stars));
        n.set("optimum", optimum(data));
        n.set("greedy", greedy(level));
        n.put("ceiling", data.ceiling());
        n.put("emptyCells", level.boardCells() - Long.bitCount(validation.occupiedMask()));

        Set<Integer> placed = submitted.stream().map(Placement::itemId).collect(Collectors.toSet());
        ArrayNode missed = n.putArray("missed");
        for (Placement p : data.optimumPlacements()) {
            if (placed.contains(p.itemId())) {
                continue;
            }
            Item item = level.item(p.itemId());
            if (item == null) {
                continue;
            }
            ObjectNode m = missed.addObject();
            m.put("itemId", item.id());
            m.put("name", item.name());
            m.put("value", item.value());
        }
        return n;
    }

    public static String title(boolean perfect, int stars) {
        if (perfect) {
            return "Dragon's Heir";
        }
        switch (stars) {
            case 3:
                return "Master Thief";
            case 2:
                return "Burglar";
            case 1:
                return "Pickpocket";
            default:
                return "Kobold's Dupe";
        }
    }

    public static ArrayNode placementList(List<Placement> placements) {
        ArrayNode out = Json.MAPPER.createArrayNode();
        for (Placement p : placements) {
            ObjectNode o = out.addObject();
            o.put("itemId", p.itemId());
            o.put("turns", p.turns());
            o.put("x", p.x());
            o.put("y", p.y());
        }
        return out;
    }

    public static int totalValue(Level level) {
        int sum = 0;
        for (Item item : level.items()) {
            sum += item.value();
        }
        return sum;
    }

    /**
     * Four rotations of one shape. Index i is the same physical cell in every rotation, so a client
     * can follow a grabbed cell. Each list is normalized to min x = 0, min y = 0.
     */
    public static List<List<Cell>> indexRotations(Shape shape) {
        List<List<Cell>> out = new ArrayList<>(4);
        List<Cell> current = shape.cells();
        out.add(current);
        for (int t = 1; t < 4; t++) {
            current = rotateClockwise(current);
            out.add(current);
        }
        return out;
    }

    /** One clockwise turn (x,y) -> (H-1-y, x) with H = maxY+1, then translate min x/min y to 0. */
    public static List<Cell> rotateClockwise(List<Cell> cells) {
        int height = 0;
        for (Cell c : cells) {
            height = Math.max(height, c.y() + 1);
        }
        List<Cell> turned = new ArrayList<>(cells.size());
        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        for (Cell c : cells) {
            Cell t = new Cell(height - 1 - c.y(), c.x());
            turned.add(t);
            minX = Math.min(minX, t.x());
            minY = Math.min(minY, t.y());
        }
        List<Cell> out = new ArrayList<>(cells.size());
        for (Cell t : turned) {
            out.add(new Cell(t.x() - minX, t.y() - minY));
        }
        return List.copyOf(out);
    }
}
