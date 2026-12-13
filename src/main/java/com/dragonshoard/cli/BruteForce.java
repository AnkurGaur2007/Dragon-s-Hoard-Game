package com.dragonshoard.cli;

import com.dragonshoard.model.Cell;
import com.dragonshoard.model.Item;
import com.dragonshoard.model.Level;
import com.dragonshoard.model.PieceCatalog;
import com.dragonshoard.model.Shape;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Independent reference solver for tiny levels: recursion over items (skip or try every distinct
 * placement) with a boolean-free bitmask grid. It shares no search code with {@code ExactSolver}.
 */
final class BruteForce {

    private BruteForce() {
    }

    static int best(Level level) {
        List<long[]> options = new ArrayList<>();
        for (Item item : level.items()) {
            Shape base = PieceCatalog.byId(item.shapeId());
            Set<Long> masks = new HashSet<>();
            for (int turns = 0; turns < 4; turns++) {
                Shape shape = base.rotation(turns);
                for (int y = 0; y < level.h(); y++) {
                    for (int x = 0; x < level.w(); x++) {
                        long mask = 0L;
                        boolean fits = true;
                        for (Cell c : shape.cells()) {
                            int cx = x + c.x();
                            int cy = y + c.y();
                            if (cx < 0 || cy < 0 || cx >= level.w() || cy >= level.h()) {
                                fits = false;
                                break;
                            }
                            mask |= 1L << (cy * level.w() + cx);
                        }
                        if (fits) {
                            masks.add(mask);
                        }
                    }
                }
            }
            options.add(masks.stream().mapToLong(Long::longValue).toArray());
        }
        return recurse(level, options, 0, 0L);
    }

    private static int recurse(Level level, List<long[]> options, int index, long occupied) {
        if (index == options.size()) {
            return 0;
        }
        int best = recurse(level, options, index + 1, occupied);
        int value = level.items().get(index).value();
        for (long mask : options.get(index)) {
            if ((mask & occupied) != 0L) {
                continue;
            }
            int candidate = value + recurse(level, options, index + 1, occupied | mask);
            if (candidate > best) {
                best = candidate;
            }
        }
        return best;
    }

    /** Area-only optimum: subset sum over item areas, ignoring geometry. */
    static int areaBest(Level level) {
        int n = level.items().size();
        int best = 0;
        for (int subset = 0; subset < (1 << n); subset++) {
            int area = 0;
            int value = 0;
            for (int i = 0; i < n; i++) {
                if ((subset & (1 << i)) != 0) {
                    area += level.items().get(i).cells();
                    value += level.items().get(i).value();
                }
            }
            if (area <= level.boardCells() && value > best) {
                best = value;
            }
        }
        return best;
    }
}
