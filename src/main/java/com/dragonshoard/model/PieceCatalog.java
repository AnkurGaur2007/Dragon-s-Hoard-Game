package com.dragonshoard.model;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The 14 polyomino shapes used by the game. */
public final class PieceCatalog {
    private static final Map<String, Shape> SHAPES = new LinkedHashMap<>();

    static {
        add("MONO", new Cell(0, 0));
        add("DOMINO", new Cell(0, 0), new Cell(1, 0));
        add("TRI_I", new Cell(0, 0), new Cell(1, 0), new Cell(2, 0));
        add("TRI_L", new Cell(0, 0), new Cell(0, 1), new Cell(1, 1));
        add("TET_I", new Cell(0, 0), new Cell(1, 0), new Cell(2, 0), new Cell(3, 0));
        add("TET_O", new Cell(0, 0), new Cell(1, 0), new Cell(0, 1), new Cell(1, 1));
        add("TET_T", new Cell(0, 0), new Cell(1, 0), new Cell(2, 0), new Cell(1, 1));
        add("TET_S", new Cell(1, 0), new Cell(2, 0), new Cell(0, 1), new Cell(1, 1));
        add("TET_Z", new Cell(0, 0), new Cell(1, 0), new Cell(1, 1), new Cell(2, 1));
        add("TET_J", new Cell(0, 0), new Cell(0, 1), new Cell(1, 1), new Cell(2, 1));
        add("TET_L", new Cell(2, 0), new Cell(0, 1), new Cell(1, 1), new Cell(2, 1));
        add("PENT_P", new Cell(0, 0), new Cell(1, 0), new Cell(0, 1), new Cell(1, 1), new Cell(0, 2));
        add("PENT_PLUS", new Cell(1, 0), new Cell(0, 1), new Cell(1, 1), new Cell(2, 1), new Cell(1, 2));
        add("PENT_U", new Cell(0, 0), new Cell(2, 0), new Cell(0, 1), new Cell(1, 1), new Cell(2, 1));
    }

    private PieceCatalog() {
    }

    private static void add(String id, Cell... cells) {
        SHAPES.put(id, new Shape(id, List.of(cells)));
    }

    public static Shape byId(String id) {
        Shape s = SHAPES.get(id);
        if (s == null) {
            throw new IllegalArgumentException("unknown shape: " + id);
        }
        return s;
    }

    public static List<Shape> all() {
        return List.copyOf(SHAPES.values());
    }

    public static int size() {
        return SHAPES.size();
    }
}
