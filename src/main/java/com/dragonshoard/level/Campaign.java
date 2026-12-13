package com.dragonshoard.level;

import com.dragonshoard.model.Item;
import com.dragonshoard.model.Level;
import com.dragonshoard.model.Placement;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** campaign.json reading and writing. */
public final class Campaign {
    public static final String RESOURCE = "/levels/campaign.json";

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private Campaign() {
    }

    public record Entry(Level level, long seed, int optimumValue, List<Placement> optimumPlacements,
                        long statesExplored, long solveMs, int areaBound, int greedyValue) {
        public Entry {
            optimumPlacements = List.copyOf(optimumPlacements);
        }
    }

    public static void write(Path out, List<Entry> entries) throws IOException {
        ObjectNode root = MAPPER.createObjectNode();
        root.put("version", 1);
        ArrayNode levels = root.putArray("levels");
        for (Entry e : entries) {
            ObjectNode lv = levels.addObject();
            lv.put("id", e.level().id());
            lv.put("name", e.level().name());
            lv.put("tier", e.level().tier());
            lv.put("w", e.level().w());
            lv.put("h", e.level().h());
            lv.put("seed", e.seed());
            lv.put("derivedSeed", e.level().seed());
            ArrayNode items = lv.putArray("items");
            for (Item item : e.level().items()) {
                ObjectNode it = items.addObject();
                it.put("id", item.id());
                it.put("treasureId", item.treasureId());
                it.put("shapeId", item.shapeId());
                it.put("name", item.name());
                it.put("value", item.value());
            }
            ObjectNode optimum = lv.putObject("optimum");
            optimum.put("value", e.optimumValue());
            ArrayNode placements = optimum.putArray("placements");
            for (Placement p : e.optimumPlacements()) {
                ObjectNode po = placements.addObject();
                po.put("itemId", p.itemId());
                po.put("turns", p.turns());
                po.put("x", p.x());
                po.put("y", p.y());
            }
            optimum.put("statesExplored", e.statesExplored());
            optimum.put("solveMs", e.solveMs());
            lv.put("areaBound", e.areaBound());
            lv.put("greedyValue", e.greedyValue());
        }
        if (out.getParent() != null) {
            Files.createDirectories(out.getParent());
        }
        Files.writeString(out, MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(root) + "\n",
                StandardCharsets.UTF_8);
    }

    public static List<Entry> loadResource() {
        try (InputStream in = Campaign.class.getResourceAsStream(RESOURCE)) {
            if (in == null) {
                throw new IllegalStateException("campaign.json not found on the classpath; run "
                        + "gen-campaign --out src/main/resources/levels/campaign.json and rebuild");
            }
            return read(in);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static List<Entry> read(Path file) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            return read(in);
        }
    }

    public static List<Entry> read(InputStream in) throws IOException {
        JsonNode root = MAPPER.readTree(in);
        List<Entry> out = new ArrayList<>();
        for (JsonNode lv : root.get("levels")) {
            List<Item> items = new ArrayList<>();
            for (JsonNode it : lv.get("items")) {
                items.add(new Item(it.get("id").asInt(), it.get("treasureId").asText(),
                        it.get("shapeId").asText(), it.get("name").asText(), it.get("value").asInt()));
            }
            Level level = new Level(lv.get("id").asText(), lv.get("name").asText(), lv.get("tier").asInt(),
                    lv.get("w").asInt(), lv.get("h").asInt(), items, lv.get("derivedSeed").asLong());
            List<Placement> placements = new ArrayList<>();
            JsonNode optimum = lv.get("optimum");
            for (JsonNode p : optimum.get("placements")) {
                placements.add(new Placement(p.get("itemId").asInt(), p.get("turns").asInt(),
                        p.get("x").asInt(), p.get("y").asInt()));
            }
            out.add(new Entry(level, lv.get("seed").asLong(), optimum.get("value").asInt(), placements,
                    optimum.get("statesExplored").asLong(), optimum.get("solveMs").asLong(),
                    lv.get("areaBound").asInt(), lv.get("greedyValue").asInt()));
        }
        return List.copyOf(out);
    }
}
