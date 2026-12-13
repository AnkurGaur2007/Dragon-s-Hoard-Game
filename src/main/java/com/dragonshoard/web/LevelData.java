package com.dragonshoard.web;

import com.dragonshoard.model.Level;
import com.dragonshoard.model.Placement;

import java.util.List;

/** A level together with its exact optimum, greedy baseline and area ceiling. */
public record LevelData(Level level, int optimumValue, List<Placement> optimumPlacements,
                        long statesExplored, long solveMs, int greedyValue, int ceiling) {
    public LevelData {
        optimumPlacements = List.copyOf(optimumPlacements);
    }
}
