package com.dragonshoard.model;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Validates a player's or solver's layout. Bit index is row-major: y * w + x. */
public final class PlacementValidator {

    private PlacementValidator() {
    }

    public static ValidationResult validate(Level level, List<Placement> placements) {
        List<ValidationResult.Error> errors = new ArrayList<>();
        Set<Integer> seen = new HashSet<>();
        long occupied = 0L;
        int score = 0;
        int w = level.w();
        int h = level.h();

        for (int i = 0; i < placements.size(); i++) {
            Placement p = placements.get(i);
            Item item = level.item(p.itemId());
            if (item == null) {
                errors.add(new ValidationResult.Error(i, "UNKNOWN_ITEM", "no item with id " + p.itemId()));
                continue;
            }
            if (!seen.add(p.itemId())) {
                errors.add(new ValidationResult.Error(i, "DUPLICATE_ITEM", "item " + p.itemId() + " placed twice"));
                continue;
            }
            if (p.turns() < 0 || p.turns() > 3) {
                errors.add(new ValidationResult.Error(i, "BAD_ROTATION", "turns must be 0..3, got " + p.turns()));
                continue;
            }
            Shape shape = item.shape().rotation(p.turns());
            long mask = 0L;
            boolean outOfBounds = false;
            for (Cell c : shape.cells()) {
                int x = p.x() + c.x();
                int y = p.y() + c.y();
                if (x < 0 || y < 0 || x >= w || y >= h) {
                    outOfBounds = true;
                    break;
                }
                mask |= 1L << (y * w + x);
            }
            if (outOfBounds) {
                errors.add(new ValidationResult.Error(i, "OUT_OF_BOUNDS",
                        "item " + p.itemId() + " at (" + p.x() + "," + p.y() + ") leaves the board"));
                continue;
            }
            if ((mask & occupied) != 0L) {
                errors.add(new ValidationResult.Error(i, "OVERLAP", "item " + p.itemId() + " overlaps another item"));
                continue;
            }
            occupied |= mask;
            score += item.value();
        }
        return new ValidationResult(errors.isEmpty(), errors, score, occupied);
    }
}
