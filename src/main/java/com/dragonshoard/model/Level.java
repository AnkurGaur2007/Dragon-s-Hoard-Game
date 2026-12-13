package com.dragonshoard.model;

import java.util.List;

/** A level: board size, items, and the seed that produced it (derivedSeed after acceptance). */
public record Level(String id, String name, int tier, int w, int h, List<Item> items, long seed) {
    public Level {
        items = List.copyOf(items);
        if (w <= 0 || h <= 0) {
            throw new IllegalArgumentException("board must be at least 1x1");
        }
        if (w * h > 36 || items.size() > 20) {
            throw new IllegalArgumentException("board limited to 36 cells and 20 items, got "
                    + (w * h) + " cells and " + items.size() + " items");
        }
    }

    public int boardCells() {
        return w * h;
    }

    public int totalCells() {
        int sum = 0;
        for (Item it : items) {
            sum += it.cells();
        }
        return sum;
    }

    public Item item(int id) {
        for (Item it : items) {
            if (it.id() == id) {
                return it;
            }
        }
        return null;
    }

    public Level withId(String newId) {
        return new Level(newId, name, tier, w, h, items, seed);
    }
}
