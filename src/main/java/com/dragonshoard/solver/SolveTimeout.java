package com.dragonshoard.solver;

/** Thrown when the exact search exceeds its time or state budget. */
public class SolveTimeout extends RuntimeException {
    public SolveTimeout(String message) {
        super(message);
    }
}
