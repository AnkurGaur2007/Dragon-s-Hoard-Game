package com.dragonshoard.solver;

import com.dragonshoard.model.Level;
import com.dragonshoard.model.Placement;
import com.dragonshoard.model.Shape;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** The naive hoarder: greediest density first, first free spot wins. */
public final class GreedySolver {

    private GreedySolver() {
    }

    public record GreedyResult(int value, List<Placement> placements) {
        public GreedyResult {
            placements = List.copyOf(placements);
        }
    }

    public static GreedyResult byDensity(Level level) {
        List<com.dragonshoard.model.Item> items = new ArrayList<>(level.items());
        items.sort(Comparator
                .comparingDouble((com.dragonshoard.model.Item it) -> it.density()).reversed()
                .thenComparing(Comparator.comparingInt(com.dragonshoard.model.Item::value).reversed())
                .thenComparingInt(com.dragonshoard.model.Item::id));

        int w = level.w();
        int h = level.h();
        long occupied = 0L;
        int total = 0;
        List<Placement> placements = new ArrayList<>();

        for (com.dragonshoard.model.Item item : items) {
            boolean placed = false;
            for (int turns = 0; turns < 4 && !placed; turns++) {
                Shape shape = item.shape().rotation(turns);
                for (int y = 0; y < h && !placed; y++) {
                    for (int x = 0; x < w && !placed; x++) {
                        long mask = 0L;
                        boolean fits = true;
                        for (com.dragonshoard.model.Cell c : shape.cells()) {
                            int cx = x + c.x();
                            int cy = y + c.y();
                            if (cx < 0 || cy < 0 || cx >= w || cy >= h) {
                                fits = false;
                                break;
                            }
                            mask |= 1L << (cy * w + cx);
                        }
                        if (fits && (mask & occupied) == 0L) {
                            occupied |= mask;
                            total += item.value();
                            placements.add(new Placement(item.id(), turns, x, y));
                            placed = true;
                        }
                    }
                }
            }
        }
        return new GreedyResult(total, placements);
    }
}
