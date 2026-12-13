package com.dragonshoard.model;

import java.util.List;

/** Validator output: errors carry the placement index and a machine-readable code. */
public record ValidationResult(boolean valid, List<Error> errors, int score, long occupiedMask) {

    public ValidationResult {
        errors = List.copyOf(errors);
    }

    public record Error(int index, String code, String message) {
    }

    public boolean has(String code) {
        for (Error e : errors) {
            if (e.code().equals(code)) {
                return true;
            }
        }
        return false;
    }
}
