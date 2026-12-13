package com.dragonshoard.model;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Polyomino shape: normalized cells (min x = 0, min y = 0) sorted row-major (by y, then x).
 * Rotation is one 90 degree CLOCKWISE turn: (x,y) -> (H-1-y, x) with H = maxY+1, then re-normalized.
 */
public final class Shape {
    private final String id;
    private final List<Cell> cells;
    private final Shape[] turnCache = new Shape[4];

    public Shape(String id, List<Cell> cells) {
        this.id = id;
        this.cells = normalize(cells);
        this.turnCache[0] = this;
    }

    static List<Cell> normalize(List<Cell> in) {
        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        for (Cell c : in) {
            minX = Math.min(minX, c.x());
            minY = Math.min(minY, c.y());
        }
        List<Cell> out = new ArrayList<>(in.size());
        for (Cell c : in) {
            out.add(new Cell(c.x() - minX, c.y() - minY));
        }
        out.sort((a, b) -> a.y() != b.y() ? Integer.compare(a.y(), b.y()) : Integer.compare(a.x(), b.x()));
        List<Cell> unique = new ArrayList<>(out.size());
        for (Cell c : out) {
            if (unique.isEmpty() || !unique.get(unique.size() - 1).equals(c)) {
                unique.add(c);
            }
        }
        return List.copyOf(unique);
    }

    public String id() {
        return id;
    }

    public List<Cell> cells() {
        return cells;
    }

    public int cellCount() {
        return cells.size();
    }

    public int width() {
        int w = 0;
        for (Cell c : cells) {
            w = Math.max(w, c.x() + 1);
        }
        return w;
    }

    public int height() {
        int h = 0;
        for (Cell c : cells) {
            h = Math.max(h, c.y() + 1);
        }
        return h;
    }

    /** Applies {@code turns} clockwise quarter turns (0..3). */
    public Shape rotation(int turns) {
        int t = ((turns % 4) + 4) % 4;
        Shape cached = turnCache[t];
        if (cached != null) {
            return cached;
        }
        Shape current = this;
        for (int i = 0; i < t; i++) {
            current = current.rotateOnce();
        }
        turnCache[t] = current;
        return current;
    }

    private Shape rotateOnce() {
        int h = height();
        List<Cell> rotated = new ArrayList<>(cells.size());
        for (Cell c : cells) {
            rotated.add(new Cell(h - 1 - c.y(), c.x()));
        }
        return new Shape(id, rotated);
    }

    /** Smallest turn index for each distinct rotated shape, in ascending order. */
    public List<Integer> distinctTurns() {
        Set<String> seen = new LinkedHashSet<>();
        List<Integer> out = new ArrayList<>(4);
        for (int t = 0; t < 4; t++) {
            if (seen.add(key(rotation(t).cells))) {
                out.add(t);
            }
        }
        return List.copyOf(out);
    }

    private static String key(List<Cell> cells) {
        StringBuilder sb = new StringBuilder();
        for (Cell c : cells) {
            sb.append(c.x()).append(',').append(c.y()).append(';');
        }
        return sb.toString();
    }

    @Override
    public String toString() {
        return id + cells;
    }
}
