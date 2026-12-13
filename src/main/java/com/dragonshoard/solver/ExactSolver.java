package com.dragonshoard.solver;

import com.dragonshoard.model.Cell;
import com.dragonshoard.model.Item;
import com.dragonshoard.model.Level;
import com.dragonshoard.model.PieceCatalog;
import com.dragonshoard.model.Placement;
import com.dragonshoard.model.Shape;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Exact bitmask DP over (occ, used). Every arrangement is enumerated once: the first empty cell in
 * row-major order is either wasted or receives the row-major first cell of some unused item.
 * Only state-local pruning is used, so memo values stay exact.
 */
public final class ExactSolver {
    public static final long DEFAULT_TIME_BUDGET_MS = 1500L;
    public static final long DEFAULT_MAX_STATES = 20_000_000L;
    public static final int DEFAULT_MEMO_BITS = 22;

    private ExactSolver() {
    }

    public static SolveResult solve(Level level, long timeBudgetMs, long maxStates) {
        return solve(level, timeBudgetMs, maxStates, memoBitsFor(level.boardCells()));
    }

    /**
     * One memo slot is 12 bytes (8 key + 4 value). Small boards need far fewer slots: a full
     * campaign slate then costs about 20 MB per solve instead of 48 MB, with the same results.
     */
    public static int memoBitsFor(int boardCells) {
        if (boardCells <= 20) {
            return 20;
        }
        if (boardCells <= 30) {
            return 21;
        }
        return DEFAULT_MEMO_BITS;
    }

    public static SolveResult solve(Level level, long timeBudgetMs, long maxStates, int memoBits) {
        long start = System.nanoTime();
        Engine engine = new Engine(level, timeBudgetMs, maxStates, memoBits);
        int best = engine.best();
        List<Placement> placements = engine.reconstruct();
        long ms = (System.nanoTime() - start) / 1_000_000L;
        int areaBound = AreaKnapsack.solve(level).bestValue();
        return new SolveResult(best, placements, engine.statesExplored, engine.memoHits, ms, areaBound);
    }

    /** Geometry for one shape at one rotation, indexed by the board cell where its first cell lands. */
    private static final class Geom {
        final int turn;
        final long[] mask;
        final int[] px;
        final int[] py;

        Geom(int turn, long[] mask, int[] px, int[] py) {
            this.turn = turn;
            this.mask = mask;
            this.px = px;
            this.py = py;
        }
    }

    private static final class Engine {
        private final int n;
        private final int boardCells;
        private final long boardMask;
        private final int[] value;
        private final int[] cells;
        private final long[] itemBit;
        private final int[] valueOrder;
        private final int[] densityOrder;
        private final int[] groupOf;
        private final int[][] groupMembers;
        private final Geom[][] rotations;
        private final Level level;

        private final long deadlineNanos;
        private final long maxStates;
        private final long[] keys;
        private final int[] vals;
        private final int memoMask;
        private final int memoLimit;
        private int memoCount;
        private boolean reconstructing;
        long statesExplored;
        long memoHits;

        Engine(Level level, long timeBudgetMs, long maxStates, int memoBits) {
            this.level = level;
            this.n = level.items().size();
            this.boardCells = level.boardCells();
            this.boardMask = boardCells >= 64 ? -1L : (1L << boardCells) - 1L;
            this.value = new int[n];
            this.cells = new int[n];
            this.itemBit = new long[n];
            this.rotations = new Geom[n][];
            this.deadlineNanos = System.nanoTime() + timeBudgetMs * 1_000_000L;
            this.maxStates = maxStates;

            int w = level.w();
            int h = level.h();
            for (int i = 0; i < n; i++) {
                Item item = level.items().get(i);
                value[i] = item.value();
                cells[i] = item.cells();
                itemBit[i] = 1L << i;
            }
            buildRotations(w, h);

            this.valueOrder = new int[n];
            for (int i = 0; i < n; i++) {
                valueOrder[i] = i;
            }
            sortBy(valueOrder, (a, b) -> value[a] != value[b]
                    ? Integer.compare(value[b], value[a]) : Integer.compare(a, b));

            this.densityOrder = new int[n];
            for (int i = 0; i < n; i++) {
                densityOrder[i] = i;
            }
            sortBy(densityOrder, (a, b) -> {
                long lhs = (long) value[a] * cells[b];
                long rhs = (long) value[b] * cells[a];
                return lhs != rhs ? Long.compare(rhs, lhs) : Integer.compare(a, b);
            });

            // Symmetry groups: identical (shapeId, value) items are interchangeable.
            Map<String, List<Integer>> groups = new HashMap<>();
            for (int i = 0; i < n; i++) {
                Item it = level.items().get(i);
                groups.computeIfAbsent(it.shapeId() + '|' + it.value(), k -> new ArrayList<>()).add(i);
            }
            this.groupOf = new int[n];
            this.groupMembers = new int[groups.size()][];
            int g = 0;
            for (List<Integer> members : groups.values()) {
                groupMembers[g] = members.stream().mapToInt(Integer::intValue).toArray();
                for (int member : members) {
                    groupOf[member] = g;
                }
                g++;
            }

            int bits = Math.max(10, Math.min(26, memoBits));
            this.keys = new long[1 << bits];
            this.vals = new int[1 << bits];
            this.memoMask = (1 << bits) - 1;
            this.memoLimit = (1 << bits) / 2;
        }

        private void buildRotations(int w, int h) {
            Map<String, Geom[]> cache = new HashMap<>();
            for (int i = 0; i < n; i++) {
                Item item = level.items().get(i);
                Geom[] geoms = cache.get(item.shapeId());
                if (geoms == null) {
                    Shape shape = PieceCatalog.byId(item.shapeId());
                    List<Integer> turns = shape.distinctTurns();
                    geoms = new Geom[turns.size()];
                    for (int k = 0; k < turns.size(); k++) {
                        geoms[k] = buildGeom(shape, turns.get(k), w, h);
                    }
                    cache.put(item.shapeId(), geoms);
                }
                rotations[i] = geoms;
            }
        }

        private Geom buildGeom(Shape base, int turn, int w, int h) {
            Shape shape = base.rotation(turn);
            int slots = w * h;
            long[] mask = new long[slots];
            int[] px = new int[slots];
            int[] py = new int[slots];
            java.util.Arrays.fill(mask, -1L);
            Cell first = shape.cells().get(0);
            for (int a = 0; a < slots; a++) {
                int ox = (a % w) - first.x();
                int oy = (a / w) - first.y();
                long m = 0L;
                boolean fits = true;
                for (Cell c : shape.cells()) {
                    int x = ox + c.x();
                    int y = oy + c.y();
                    if (x < 0 || y < 0 || x >= w || y >= h) {
                        fits = false;
                        break;
                    }
                    m |= 1L << (y * w + x);
                }
                if (fits) {
                    mask[a] = m;
                    px[a] = ox;
                    py[a] = oy;
                }
            }
            return new Geom(turn, mask, px, py);
        }

        private static void sortBy(int[] arr, java.util.Comparator<Integer> cmp) {
            Integer[] boxed = new Integer[arr.length];
            for (int i = 0; i < arr.length; i++) {
                boxed[i] = arr[i];
            }
            java.util.Arrays.sort(boxed, cmp);
            for (int i = 0; i < arr.length; i++) {
                arr[i] = boxed[i];
            }
        }

        int best() {
            return f(0L, 0L);
        }

        private int f(long occ, long used) {
            long key = (used << 36) | occ;
            int slot = mix(key) & memoMask;
            while (true) {
                long k = keys[slot];
                if (k == 0L) {
                    break;
                }
                if (k == key + 1L) {
                    memoHits++;
                    return vals[slot];
                }
                slot = (slot + 1) & memoMask;
            }

            statesExplored++;
            if ((statesExplored & 4095L) == 0L) {
                checkBudget();
            }

            long avail = boardMask & ~occ;
            int result;
            if (avail == 0L) {
                result = 0;
            } else {
                int c = Long.numberOfTrailingZeros(avail);
                int bound = bound(avail, used);
                int best = 0;
                boolean done = false;
                for (int k = 0; k < n && !done; k++) {
                    int idx = valueOrder[k];
                    long bit = itemBit[idx];
                    if ((used & bit) != 0L || !isLeader(idx, used)) {
                        continue;
                    }
                    Geom[] geoms = rotations[idx];
                    for (int t = 0; t < geoms.length; t++) {
                        long m = geoms[t].mask[c];
                        if (m < 0L || (m & occ) != 0L) {
                            continue;
                        }
                        int cand = value[idx] + f(occ | m, used | bit);
                        if (cand > best) {
                            best = cand;
                            if (best == bound) {
                                done = true;
                                break;
                            }
                        }
                    }
                }
                if (!done && best < bound) {
                    int cand = f(occ | (1L << c), used);
                    if (cand > best) {
                        best = cand;
                    }
                }
                result = best;
            }

            if (memoCount < memoLimit) {
                keys[slot] = key + 1L;
                vals[slot] = result;
                memoCount++;
            }
            return result;
        }

        private boolean isLeader(int idx, long used) {
            int[] members = groupMembers[groupOf[idx]];
            if (members.length == 1) {
                for (int j = 0; j < idx; j++) {
                    if ((used & itemBit[j]) == 0L && groupOf[j] == groupOf[idx]) {
                        return false;
                    }
                }
                return true;
            }
            for (int j : members) {
                if (j < idx && (used & itemBit[j]) == 0L) {
                    return false;
                }
            }
            return true;
        }

        /** Fractional-knapsack bound over the unused items with capacity = empty cells, rounded up. */
        private int bound(long avail, long used) {
            int cap = Long.bitCount(avail);
            if (cap == 0) {
                return 0;
            }
            long total = 0;
            for (int k = 0; k < n; k++) {
                int idx = densityOrder[k];
                if ((used & itemBit[idx]) != 0L) {
                    continue;
                }
                int c = cells[idx];
                if (c <= cap) {
                    cap -= c;
                    total += value[idx];
                } else {
                    // only the final term is fractional, so rounding it up keeps the bound admissible
                    total += ((long) value[idx] * cap + c - 1) / c;
                    break;
                }
            }
            return (int) total;
        }

        private void checkBudget() {
            if (reconstructing) {
                return;
            }
            if (statesExplored > maxStates) {
                throw new SolveTimeout("state budget exceeded: " + statesExplored);
            }
            if (System.nanoTime() > deadlineNanos) {
                throw new SolveTimeout("time budget exceeded after " + statesExplored + " states");
            }
        }

        List<Placement> reconstruct() {
            reconstructing = true;
            List<Placement> out = new ArrayList<>();
            long occ = 0L;
            long used = 0L;
            while (true) {
                long avail = boardMask & ~occ;
                if (avail == 0L) {
                    break;
                }
                int c = Long.numberOfTrailingZeros(avail);
                int cur = f(occ, used);
                if (cur == 0) {
                    break;
                }
                boolean placed = false;
                for (int k = 0; k < n && !placed; k++) {
                    int idx = valueOrder[k];
                    long bit = itemBit[idx];
                    if ((used & bit) != 0L || !isLeader(idx, used)) {
                        continue;
                    }
                    Geom[] geoms = rotations[idx];
                    for (int t = 0; t < geoms.length; t++) {
                        long m = geoms[t].mask[c];
                        if (m < 0L || (m & occ) != 0L) {
                            continue;
                        }
                        if (value[idx] + f(occ | m, used | bit) == cur) {
                            out.add(new Placement(level.items().get(idx).id(), geoms[t].turn,
                                    geoms[t].px[c], geoms[t].py[c]));
                            occ |= m;
                            used |= bit;
                            placed = true;
                            break;
                        }
                    }
                }
                if (!placed) {
                    occ |= 1L << c;
                }
            }
            return List.copyOf(out);
        }

        private static int mix(long k) {
            k ^= k >>> 33;
            k *= 0xff51afd7ed558ccdL;
            k ^= k >>> 33;
            k *= 0xc4ceb9fe1a85ec53L;
            k ^= k >>> 33;
            return (int) k;
        }
    }
}
