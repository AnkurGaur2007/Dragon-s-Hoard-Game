package com.dragonshoard.solver;

import java.util.List;
import com.dragonshoard.model.Placement;

/** Result of an exact solve. */
public record SolveResult(int value, List<Placement> placements, long statesExplored, long memoHits,
                          long solveMs, int areaBound) {
    public SolveResult {
        placements = List.copyOf(placements);
    }
}
