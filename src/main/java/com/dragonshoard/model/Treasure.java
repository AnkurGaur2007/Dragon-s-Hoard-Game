package com.dragonshoard.model;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Treasure definition: one treasure per shape. baseDensity is gold per cell. */
public record Treasure(String id, String name, String glyphId, String shapeId, int baseDensity) {
    private static final List<Treasure> ALL = List.of(
            new Treasure("coin", "Gold Coin", "coin", "MONO", 14),
            new Treasure("ruby", "Dragon Ruby", "ruby", "DOMINO", 20),
            new Treasure("ingot", "Silver Ingot", "ingot", "TRI_I", 16),
            new Treasure("dagger", "Jeweled Dagger", "dagger", "TRI_L", 22),
            new Treasure("sword", "Elven Sword", "sword", "TET_I", 19),
            new Treasure("chest", "Iron Chest", "chest", "TET_O", 17),
            new Treasure("idol", "Dragon Idol", "idol", "TET_T", 24),
            new Treasure("torc", "Serpent Torc", "torc", "TET_S", 21),
            new Treasure("staff", "Storm Staff", "staff", "TET_Z", 23),
            new Treasure("scepter", "Royal Scepter", "scepter", "TET_J", 20),
            new Treasure("horn", "Crystal Horn", "horn", "TET_L", 22),
            new Treasure("crown", "Golden Crown", "crown", "PENT_P", 26),
            new Treasure("amulet", "Sun Amulet", "amulet", "PENT_PLUS", 28),
            new Treasure("goblet", "Silver Goblet", "goblet", "PENT_U", 25)
    );

    private static final Map<String, Treasure> BY_SHAPE = new LinkedHashMap<>();
    private static final Map<String, Treasure> BY_ID = new LinkedHashMap<>();

    static {
        for (Treasure t : ALL) {
            BY_SHAPE.put(t.shapeId(), t);
            BY_ID.put(t.id(), t);
        }
    }

    public static List<Treasure> all() {
        return ALL;
    }

    public static Treasure byShape(String shapeId) {
        Treasure t = BY_SHAPE.get(shapeId);
        if (t == null) {
            throw new IllegalArgumentException("no treasure for shape: " + shapeId);
        }
        return t;
    }

    public static Treasure byId(String id) {
        Treasure t = BY_ID.get(id);
        if (t == null) {
            throw new IllegalArgumentException("unknown treasure: " + id);
        }
        return t;
    }
}
