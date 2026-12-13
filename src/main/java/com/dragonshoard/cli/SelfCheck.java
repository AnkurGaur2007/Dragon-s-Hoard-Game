package com.dragonshoard.cli;

import com.dragonshoard.level.Campaign;
import com.dragonshoard.level.LevelGenerator;
import com.dragonshoard.model.Cell;
import com.dragonshoard.model.Item;
import com.dragonshoard.model.Level;
import com.dragonshoard.model.PieceCatalog;
import com.dragonshoard.model.Placement;
import com.dragonshoard.model.PlacementValidator;
import com.dragonshoard.model.Shape;
import com.dragonshoard.model.Treasure;
import com.dragonshoard.model.ValidationResult;
import com.dragonshoard.solver.AreaKnapsack;
import com.dragonshoard.solver.ExactSolver;
import com.dragonshoard.solver.GreedySolver;
import com.dragonshoard.solver.SolveResult;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Built-in correctness harness. Prints PASS/FAIL per check; exit code 1 on any failure. */
public final class SelfCheck {

    private interface Body {
        String run() throws Exception;
    }

    private record Named(String name, Body body) {
    }

    private static List<Level> tinyCache;
    private static List<Level> adversarialCache;
    private static List<Campaign.Entry> campaignCache;

    private final boolean quick;

    private SelfCheck(boolean quick) {
        this.quick = quick;
    }

    public static int run(boolean quick) {
        SelfCheck self = new SelfCheck(quick);
        List<Named> checks = List.of(
                new Named("rotation", self::checkRotation),
                new Named("validator", self::checkValidator),
                new Named("exact-vs-bruteforce", self::checkExact),
                new Named("ceiling", self::checkCeiling),
                new Named("reconstruction", self::checkReconstruction),
                new Named("determinism", self::checkDeterminism),
                new Named("campaign", self::checkCampaign),
                new Named("generator-health", self::checkGenerator),
                new Named("performance", self::checkPerformance));
        int passed = 0;
        int failed = 0;
        for (Named check : checks) {
            String error;
            try {
                error = check.body().run();
            } catch (Throwable t) {
                error = t.getClass().getSimpleName() + ": " + t.getMessage();
            }
            if (error == null) {
                System.out.println("PASS " + check.name());
                passed++;
            } else {
                System.out.println("FAIL " + check.name() + ": " + error);
                failed++;
            }
        }
        System.out.println("selfcheck: " + passed + " passed, " + failed + " failed");
        return failed == 0 ? 0 : 1;
    }

    // ---------------------------------------------------------------- 1 rotation

    private String checkRotation() {
        String err = expectRotation("TET_L", 1,
                List.of(new Cell(0, 0), new Cell(0, 1), new Cell(0, 2), new Cell(1, 2)));
        if (err != null) {
            return err;
        }
        err = expectRotation("TRI_L", 1, List.of(new Cell(0, 0), new Cell(1, 0), new Cell(0, 1)));
        if (err != null) {
            return err;
        }
        err = expectRotation("TET_I", 1,
                List.of(new Cell(0, 0), new Cell(0, 1), new Cell(0, 2), new Cell(0, 3)));
        if (err != null) {
            return err;
        }
        for (Shape shape : PieceCatalog.all()) {
            if (!shape.rotation(4).cells().equals(shape.rotation(0).cells())) {
                return shape.id() + ": 4 turns did not return the original";
            }
            for (int t = 0; t < 4; t++) {
                Shape rotated = shape.rotation(t);
                if (rotated.cellCount() != shape.cellCount()) {
                    return shape.id() + " turn " + t + ": cell count changed";
                }
                if (!normalized(rotated.cells())) {
                    return shape.id() + " turn " + t + ": cells not normalized/sorted";
                }
            }
            if (shape.distinctTurns().isEmpty()) {
                return shape.id() + ": no distinct turns";
            }
        }
        return null;
    }

    private String expectRotation(String id, int turns, List<Cell> expected) {
        List<Cell> actual = PieceCatalog.byId(id).rotation(turns).cells();
        if (!actual.equals(normalizedCopy(expected))) {
            return id + " turn " + turns + ": expected " + expected + " got " + actual;
        }
        return null;
    }

    private static boolean normalized(List<Cell> cells) {
        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        for (Cell c : cells) {
            minX = Math.min(minX, c.x());
            minY = Math.min(minY, c.y());
        }
        if (minX != 0 || minY != 0) {
            return false;
        }
        for (int i = 1; i < cells.size(); i++) {
            Cell a = cells.get(i - 1);
            Cell b = cells.get(i);
            boolean ordered = a.y() < b.y() || (a.y() == b.y() && a.x() < b.x());
            if (!ordered) {
                return false;
            }
        }
        return true;
    }

    private static List<Cell> normalizedCopy(List<Cell> cells) {
        return new Shape("tmp", cells).cells();
    }

    // ---------------------------------------------------------------- 2 validator

    private String checkValidator() {
        Level level = validatorLevel();
        List<String> failures = new ArrayList<>();

        expect(level, "valid mono", List.of(new Placement(0, 0, 0, 0)), true, null, 10, failures);
        expect(level, "valid tet-o", List.of(new Placement(1, 0, 0, 0)), true, null, 20, failures);
        expect(level, "unknown item", List.of(new Placement(99, 0, 0, 0)), false, "UNKNOWN_ITEM", 0, failures);
        expect(level, "duplicate item", List.of(new Placement(0, 0, 0, 0), new Placement(0, 0, 1, 0)),
                false, "DUPLICATE_ITEM", 10, failures);
        expect(level, "bad rotation 4", List.of(new Placement(0, 4, 0, 0)), false, "BAD_ROTATION", 0, failures);
        expect(level, "bad rotation -1", List.of(new Placement(0, -1, 0, 0)), false, "BAD_ROTATION", 0, failures);
        expect(level, "out of bounds tet-o", List.of(new Placement(1, 0, 3, 3)),
                false, "OUT_OF_BOUNDS", 0, failures);
        expect(level, "out of bounds negative", List.of(new Placement(0, 0, -1, 0)),
                false, "OUT_OF_BOUNDS", 0, failures);
        expect(level, "overlap exact", List.of(new Placement(0, 0, 0, 0), new Placement(2, 0, 0, 0)),
                false, "OVERLAP", 10, failures);
        expect(level, "overlap partial", List.of(new Placement(1, 0, 0, 0), new Placement(0, 0, 1, 1)),
                false, "OVERLAP", 20, failures);
        expect(level, "valid pair", List.of(new Placement(0, 0, 0, 0), new Placement(2, 0, 0, 1)),
                true, null, 15, failures);
        expect(level, "valid empty", List.of(), true, null, 0, failures);
        expect(level, "valid rotated", List.of(new Placement(2, 1, 0, 0)), true, null, 5, failures);
        expect(level, "valid pentomino", List.of(new Placement(4, 0, 0, 0)), true, null, 30, failures);

        return failures.isEmpty() ? null : String.join(" | ", failures);
    }

    private static void expect(Level level, String label, List<Placement> placements, boolean valid,
                               String code, int score, List<String> failures) {
        ValidationResult result = PlacementValidator.validate(level, placements);
        if (result.valid() != valid) {
            failures.add(label + ": valid expected " + valid + " got " + result.valid() + " " + result.errors());
            return;
        }
        if (code != null && !result.has(code)) {
            failures.add(label + ": expected code " + code + " got " + result.errors());
        }
        if (result.score() != score) {
            failures.add(label + ": expected score " + score + " got " + result.score());
        }
    }

    private static Level validatorLevel() {
        List<Item> items = List.of(
                new Item(0, "coin", "MONO", "Gold Coin", 10),
                new Item(1, "chest", "TET_O", "Iron Chest", 20),
                new Item(2, "ingot", "TRI_I", "Silver Ingot", 5),
                new Item(3, "chest", "TET_O", "Iron Chest", 20),
                new Item(4, "amulet", "PENT_PLUS", "Sun Amulet", 30));
        return new Level("validator", "validator", 1, 4, 4, items, 1L);
    }

    // ---------------------------------------------------------------- 3 exact vs brute force

    private String checkExact() {
        int compared = 0;
        for (Level level : tinyInstances()) {
            int brute = BruteForce.best(level);
            int exact = ExactSolver.solve(level, 5000, 10_000_000L).value();
            if (exact != brute) {
                return level.id() + ": exact " + exact + " != brute " + brute;
            }
            compared++;
        }
        for (Level level : adversarialCases()) {
            int brute = BruteForce.best(level);
            int exact = ExactSolver.solve(level, 5000, 10_000_000L).value();
            if (exact != brute) {
                return level.id() + ": exact " + exact + " != brute " + brute;
            }
            compared++;
        }
        System.out.println("  brute-force instances compared: " + compared);
        return null;
    }

    private String checkCeiling() {
        for (Level level : tinyInstances()) {
            int exact = ExactSolver.solve(level, 5000, 10_000_000L).value();
            AreaKnapsack.AreaResult result = AreaKnapsack.solve(level);
            if (result.bestValue() < exact) {
                return level.id() + ": ceiling " + result.bestValue() + " < optimum " + exact;
            }
            int areaBrute = BruteForce.areaBest(level);
            if (result.bestValue() != areaBrute) {
                return level.id() + ": area dp " + result.bestValue() + " != area brute " + areaBrute;
            }
        }
        for (Level level : adversarialCases()) {
            int exact = ExactSolver.solve(level, 5000, 10_000_000L).value();
            if (AreaKnapsack.solve(level).bestValue() < exact) {
                return level.id() + ": ceiling below optimum";
            }
        }
        return null;
    }

    // ---------------------------------------------------------------- 5 reconstruction

    private String checkReconstruction() {
        for (Campaign.Entry entry : campaign()) {
            SolveResult result = ExactSolver.solve(entry.level(), 1500, 20_000_000L);
            ValidationResult validated = PlacementValidator.validate(entry.level(), result.placements());
            if (!validated.valid()) {
                return entry.level().id() + ": layout invalid " + validated.errors();
            }
            if (validated.score() != result.value()) {
                return entry.level().id() + ": score " + validated.score() + " != value " + result.value();
            }
            GreedySolver.GreedyResult greedy = GreedySolver.byDensity(entry.level());
            ValidationResult greedyValid = PlacementValidator.validate(entry.level(), greedy.placements());
            if (!greedyValid.valid()) {
                return entry.level().id() + ": greedy layout invalid " + greedyValid.errors();
            }
            if (greedyValid.score() != greedy.value()) {
                return entry.level().id() + ": greedy score mismatch";
            }
            if (greedy.value() > result.value()) {
                return entry.level().id() + ": greedy beats the optimum";
            }
        }
        return checkSolverLimits();
    }

    /** Adversarial shapes at the documented limits: 36 cells, 20 items, nothing fits, zero value. */
    private String checkSolverLimits() {
        String[] twenty = new String[20];
        int[] ones = new int[20];
        for (int i = 0; i < 20; i++) {
            twenty[i] = "MONO";
            ones[i] = 1;
        }
        String err = expectSolve(make("limit-6x6-20-mono", 6, 6, twenty, ones), 20);
        if (err != null) {
            return err;
        }
        err = expectSolve(make("limit-1x1-tet-i", 1, 1, new String[]{"TET_I"}, new int[]{9}), 0);
        if (err != null) {
            return err;
        }
        int[] zeros = new int[20];
        return expectSolve(make("limit-zero-value", 6, 6, twenty, zeros), 0);
    }

    private String expectSolve(Level level, int expected) {
        SolveResult result = ExactSolver.solve(level, 5000, 20_000_000L);
        if (result.value() != expected) {
            return level.id() + ": expected " + expected + " got " + result.value();
        }
        ValidationResult validated = PlacementValidator.validate(level, result.placements());
        if (!validated.valid() || validated.score() != expected) {
            return level.id() + ": layout does not validate to " + expected;
        }
        return null;
    }

    // ---------------------------------------------------------------- 6 determinism

    private String checkDeterminism() {
        Level level = campaign().get(0).level();
        SolveResult first = ExactSolver.solve(level, 1500, 20_000_000L);
        SolveResult second = ExactSolver.solve(level, 1500, 20_000_000L);
        if (!first.placements().equals(second.placements())) {
            return "two solves of " + level.id() + " gave different layouts";
        }
        Level a = LevelGenerator.generate(3, 424242L);
        Level b = LevelGenerator.generate(3, 424242L);
        if (!a.equals(b)) {
            return "generator(3, 424242) differs between two calls";
        }
        for (Item item : a.items()) {
            Treasure treasure = Treasure.byShape(item.shapeId());
            if (!treasure.id().equals(item.treasureId()) || !treasure.name().equals(item.name())) {
                return "item " + item.id() + " does not match its treasure table row";
            }
        }
        return null;
    }

    // ---------------------------------------------------------------- 7 campaign

    private String checkCampaign() {
        List<Campaign.Entry> entries = campaign();
        List<Campaign.Entry> subset = quick ? entries.subList(0, Math.min(3, entries.size())) : entries;
        for (Campaign.Entry entry : subset) {
            SolveResult fresh = ExactSolver.solve(entry.level(), 1500, 20_000_000L);
            if (fresh.value() != entry.optimumValue()) {
                return entry.level().id() + ": cached value " + entry.optimumValue()
                        + " != fresh " + fresh.value();
            }
            if (!fresh.placements().equals(entry.optimumPlacements())) {
                return entry.level().id() + ": cached placements differ from fresh solve";
            }
            if (fresh.solveMs() > 1500) {
                return entry.level().id() + ": solve took " + fresh.solveMs() + " ms";
            }
            int greedy = GreedySolver.byDensity(entry.level()).value();
            if (!LevelGenerator.acceptable(entry.level(), fresh, greedy)) {
                return entry.level().id() + ": acceptance rules do not hold";
            }
        }
        return null;
    }

    // ---------------------------------------------------------------- 8 generator health

    private String checkGenerator() {
        int seeds = quick ? 3 : 50;
        int accepted = 0;
        int attempts = 0;
        for (int tier = 1; tier <= 4; tier++) {
            for (int i = 0; i < seeds; i++) {
                long seed = tier * 100_000L + i * 1_000L;
                LevelGenerator.Accepted result = LevelGenerator.generateAccepted(tier, seed);
                accepted++;
                attempts += result.attempts();
            }
        }
        double rate = 100.0 * accepted / attempts;
        System.out.printf("  generator: %d levels accepted in %d raw attempts (%.1f%%), %d seeds per tier%n",
                accepted, attempts, rate, seeds);
        System.gc();
        Runtime runtime = Runtime.getRuntime();
        long totalMb = runtime.totalMemory() / (1024 * 1024);
        long freeMb = runtime.freeMemory() / (1024 * 1024);
        System.out.println("  heap after " + accepted + " generated levels (after GC): " + (totalMb - freeMb)
                + " MB used of " + totalMb + " MB");
        return null;
    }

    // ---------------------------------------------------------------- 9 performance

    private String checkPerformance() {
        long worst = 0;
        String worstId = "";
        for (Campaign.Entry entry : campaign()) {
            if (entry.solveMs() > worst) {
                worst = entry.solveMs();
                worstId = entry.level().id();
            }
        }
        System.out.println("  worst campaign solve: " + worst + " ms (" + worstId + ")");
        if (worst > 1500) {
            return "worst campaign solve " + worst + " ms exceeds 1500 ms";
        }
        return null;
    }

    // ---------------------------------------------------------------- fixtures

    private static List<Campaign.Entry> campaign() {
        if (campaignCache == null) {
            campaignCache = Campaign.loadResource();
        }
        return campaignCache;
    }

    private static List<Level> tinyInstances() {
        if (tinyCache != null) {
            return tinyCache;
        }
        Random rnd = new Random(42);
        List<Shape> shapes = new ArrayList<>();
        for (Shape shape : PieceCatalog.all()) {
            if (shape.cellCount() <= 4) {
                shapes.add(shape);
            }
        }
        List<Level> out = new ArrayList<>();
        for (int k = 0; k < 300; k++) {
            int w = 1 + rnd.nextInt(4);
            int h = 1 + rnd.nextInt(3);
            int n = 1 + rnd.nextInt(5);
            List<Item> items = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                Shape shape = shapes.get(rnd.nextInt(shapes.size()));
                int value = rnd.nextInt(20);
                items.add(new Item(i, "test", shape.id(), "test", value));
            }
            out.add(new Level("tiny-" + k, "tiny", 1, w, h, items, 42L + k));
        }
        tinyCache = List.copyOf(out);
        return tinyCache;
    }

    private static List<Level> adversarialCases() {
        if (adversarialCache != null) {
            return adversarialCache;
        }
        List<Level> out = new ArrayList<>();
        out.add(make("adv-1x1-mono", 1, 1, new String[]{"MONO"}, new int[]{5}));
        out.add(make("adv-1x1-tet-i", 1, 1, new String[]{"TET_I"}, new int[]{9}));
        out.add(make("adv-2x2-tet-o", 2, 2, new String[]{"TET_O"}, new int[]{7}));
        out.add(make("adv-4x4-four-o", 4, 4,
                new String[]{"TET_O", "TET_O", "TET_O", "TET_O"}, new int[]{10, 10, 10, 10}));
        out.add(make("adv-4x1-two-i", 4, 1, new String[]{"TET_I", "TET_I"}, new int[]{6, 6}));
        out.add(make("adv-2x1-four-mono", 2, 1,
                new String[]{"MONO", "MONO", "MONO", "MONO"}, new int[]{3, 3, 3, 3}));
        out.add(make("adv-zero-value", 2, 2,
                new String[]{"MONO", "MONO", "MONO", "MONO"}, new int[]{0, 0, 0, 0}));
        out.add(make("adv-3x3-nine-mono", 3, 3,
                new String[]{"MONO", "MONO", "MONO", "MONO", "MONO", "MONO", "MONO", "MONO", "MONO"},
                new int[]{5, 5, 5, 5, 5, 5, 5, 5, 5}));
        out.add(make("adv-2x2-pent", 2, 2, new String[]{"PENT_U"}, new int[]{50}));
        out.add(make("adv-3x2-pent-p", 3, 2, new String[]{"PENT_P"}, new int[]{20}));
        out.add(make("adv-4x2-sz", 4, 2, new String[]{"TET_S", "TET_Z"}, new int[]{8, 9}));
        out.add(make("adv-2x2-two-o", 2, 2, new String[]{"TET_O", "TET_O"}, new int[]{10, 10}));
        out.add(make("adv-1x4-i-mono", 4, 1, new String[]{"TET_I", "MONO"}, new int[]{4, 3}));
        out.add(make("adv-3x3-two-t", 3, 3, new String[]{"TET_T", "TET_T"}, new int[]{10, 10}));
        out.add(make("adv-3x1-i-tri", 3, 1, new String[]{"TET_I", "TRI_I"}, new int[]{5, 4}));
        out.add(make("adv-2x3-o-domino", 3, 2, new String[]{"TET_O", "DOMINO", "DOMINO"},
                new int[]{4, 3, 3}));
        out.add(make("adv-4x4-three-plus", 4, 4, new String[]{"PENT_PLUS", "PENT_PLUS", "PENT_PLUS"},
                new int[]{10, 11, 12}));
        out.add(make("adv-5x5-six-mono", 5, 5,
                new String[]{"MONO", "MONO", "MONO", "MONO", "MONO", "MONO"},
                new int[]{1, 1, 1, 1, 1, 1}));
        out.add(make("adv-3x3-two-l", 3, 3, new String[]{"TET_L", "TET_L"}, new int[]{4, 4}));
        out.add(make("adv-6x6-pent-u", 6, 6, new String[]{"PENT_U"}, new int[]{9}));
        adversarialCache = List.copyOf(out);
        return adversarialCache;
    }

    private static Level make(String id, int w, int h, String[] shapes, int[] values) {
        List<Item> items = new ArrayList<>();
        for (int i = 0; i < shapes.length; i++) {
            items.add(new Item(i, "test", shapes[i], "test", values[i]));
        }
        return new Level(id, id, 1, w, h, items, 7L);
    }
}
