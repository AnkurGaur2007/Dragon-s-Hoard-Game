package com.dragonshoard.solver;

import com.dragonshoard.model.Item;
import com.dragonshoard.model.Level;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Classic 0/1 knapsack over item area and value, capacity = board cells.
 * Geometry-blind, so its best value is an upper bound (ceiling) on any real layout.
 */
public final class AreaKnapsack {

    private AreaKnapsack() {
    }

    /** table[i][c] = best value using items i..n-1 with capacity c. */
    public record AreaResult(int[][] table, int bestValue, List<Integer> chosenIds) {
        public AreaResult {
            chosenIds = List.copyOf(chosenIds);
        }
    }

    public static AreaResult solve(Level level) {
        List<Item> items = new ArrayList<>(level.items());
        items.sort(Comparator.comparingInt(Item::id));
        int n = items.size();
        int cap = level.boardCells();
        int[][] table = new int[n + 1][cap + 1];

        for (int i = n - 1; i >= 0; i--) {
            Item item = items.get(i);
            int c = item.cells();
            int v = item.value();
            int[] next = table[i + 1];
            int[] row = table[i];
            for (int k = 0; k <= cap; k++) {
                int skip = next[k];
                int take = c <= k ? v + next[k - c] : Integer.MIN_VALUE / 4;
                row[k] = Math.max(skip, take);
            }
        }

        // Forward reconstruction: take the item when it keeps the optimum, so lower ids win ties.
        List<Integer> chosen = new ArrayList<>();
        int k = cap;
        for (int i = 0; i < n; i++) {
            Item item = items.get(i);
            if (item.cells() <= k && item.value() + table[i + 1][k - item.cells()] == table[i][k]) {
                chosen.add(item.id());
                k -= item.cells();
            }
        }
        return new AreaResult(table, table[0][cap], chosen);
    }
}
