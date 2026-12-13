package com.dragonshoard.level;

import com.dragonshoard.model.Item;
import com.dragonshoard.model.Level;
import com.dragonshoard.model.PieceCatalog;
import com.dragonshoard.model.Shape;
import com.dragonshoard.model.Treasure;
import com.dragonshoard.solver.ExactSolver;
import com.dragonshoard.solver.GreedySolver;
import com.dragonshoard.solver.SolveResult;
import com.dragonshoard.solver.SolveTimeout;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Deterministic level generator: java.util.Random(seed), fixed draw order, stable across JVMs. */
public final class LevelGenerator {
    public static final int MAX_ATTEMPTS = 200;
    public static final long SOLVE_BUDGET_MS = 1500L;
    public static final long SOLVE_MAX_STATES = 20_000_000L;
    /** Generation uses a wide budget so seed selection never depends on a borderline wall-clock finish. */
    public static final long GENERATE_BUDGET_MS = 6000L;
    /** Deterministic stand-in for the 1500 ms rule: a level must stay well under the state count. */
    public static final long MAX_ACCEPTED_STATES = 250_000L;

    private static final String[] TIER_NAMES = {
            "Kobold Cache", "Goblin Stash", "Marauder's Vault", "The Dragon's Hoard"};
    private static final int[][] BOARDS = {{4, 4}, {5, 4}, {5, 5}, {6, 5}};
    private static final int[] ITEM_COUNTS = {6, 8, 9, 11};
    private static final String[] SHAPE_ORDER = {
            "MONO", "DOMINO", "TRI_I", "TRI_L", "TET_I", "TET_O", "TET_T", "TET_S",
            "TET_Z", "TET_J", "TET_L", "PENT_P", "PENT_PLUS", "PENT_U"};
    private static final int[][] WEIGHTS = {
            {1, 1, 1, 1, 8, 8, 8, 8, 8, 8, 8, 0, 0, 0},
            {1, 1, 1, 1, 4, 4, 4, 4, 4, 4, 4, 1, 1, 1},
            {1, 1, 1, 1, 4, 4, 4, 4, 4, 4, 4, 2, 2, 2},
            {1, 1, 1, 1, 4, 4, 4, 4, 4, 4, 4, 3, 3, 3}};

    private LevelGenerator() {
    }

    public record Accepted(Level level, long derivedSeed, int attempts, SolveResult result, int greedyValue) {
    }

    public static Level generate(int tier, long seed) {
        if (tier < 1 || tier > 4) {
            throw new IllegalArgumentException("tier must be 1..4, got " + tier);
        }
        int[] board = BOARDS[tier - 1];
        Random rnd = new Random(seed);
        List<Item> items = new ArrayList<>();
        int[] weights = WEIGHTS[tier - 1];
        int totalWeight = 0;
        for (int w : weights) {
            totalWeight += w;
        }
        for (int i = 0; i < ITEM_COUNTS[tier - 1]; i++) {
            int pick = rnd.nextInt(totalWeight);
            int index = 0;
            while (pick >= weights[index]) {
                pick -= weights[index];
                index++;
            }
            Shape shape = PieceCatalog.byId(SHAPE_ORDER[index]);
            double rarity = rarity(rnd.nextDouble());
            Treasure treasure = Treasure.byShape(shape.id());
            int value = (int) Math.round(treasure.baseDensity() * shape.cellCount() * rarity);
            items.add(new Item(i, treasure.id(), shape.id(), treasure.name(), value));
        }
        return new Level("t" + tier + "-" + seed, TIER_NAMES[tier - 1], tier,
                board[0], board[1], items, seed);
    }

    private static double rarity(double r) {
        if (r < 0.20) {
            return 0.8;
        }
        if (r < 0.70) {
            return 1.0;
        }
        if (r < 0.90) {
            return 1.25;
        }
        return 1.6;
    }

    /** Rejects and retries seed+1, seed+2, ... until every acceptance rule holds. */
    public static Accepted generateAccepted(int tier, long seed) {
        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            long candidate = seed + attempt;
            Level level = generate(tier, candidate);
            SolveResult result;
            try {
                // state cap (not the clock) decides: a level over the cap is rejected deterministically
                result = ExactSolver.solve(level, GENERATE_BUDGET_MS, MAX_ACCEPTED_STATES);
            } catch (SolveTimeout timeout) {
                continue;
            }
            int greedy = GreedySolver.byDensity(level).value();
            if (quality(level, result, greedy)) {
                return new Accepted(level, candidate, attempt + 1, result, greedy);
            }
        }
        throw new IllegalStateException("no acceptable level for tier " + tier + " from seed " + seed
                + " in " + MAX_ATTEMPTS + " attempts");
    }

    /**
     * Deterministic part of acceptance: no clocks. Seed selection uses only this, so regenerating
     * the same campaign gives the same seeds.
     */
    public static boolean quality(Level level, SolveResult result, int greedyValue) {
        int board = level.boardCells();
        long area = level.totalCells();
        if (area * 100 < board * 135L || area * 100 > board * 200L) {
            return false;
        }
        if (result.statesExplored() > MAX_ACCEPTED_STATES) {
            return false;
        }
        if (result.placements().size() < 3 || result.value() <= 0) {
            return false;
        }
        if ((long) result.areaBound() * 100 > (long) result.value() * 125) {
            return false;
        }
        if (level.tier() >= 2 && (long) greedyValue * 100 > (long) result.value() * 97) {
            return false;
        }
        return true;
    }

    /** The full acceptance rule, including the 1500 ms gate; used by selfcheck on a fresh solve. */
    public static boolean acceptable(Level level, SolveResult result, int greedyValue) {
        return result.solveMs() <= SOLVE_BUDGET_MS && quality(level, result, greedyValue);
    }

    /** The tier name plus a roman numeral, for campaign levels. */
    public static String campaignName(int tier, int index) {
        String[] numerals = {"I", "II", "III"};
        return TIER_NAMES[tier - 1] + " " + numerals[index];
    }

    public static int shapeCount() {
        return SHAPE_ORDER.length;
    }

    public static int boardW(int tier) {
        return BOARDS[tier - 1][0];
    }

    public static int boardH(int tier) {
        return BOARDS[tier - 1][1];
    }

    public static int itemCount(int tier) {
        return ITEM_COUNTS[tier - 1];
    }

    public static String tierName(int tier) {
        return TIER_NAMES[tier - 1];
    }
}
