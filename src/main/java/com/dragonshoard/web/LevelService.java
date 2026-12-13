package com.dragonshoard.web;

import com.dragonshoard.level.Campaign;
import com.dragonshoard.level.LevelGenerator;
import com.dragonshoard.model.Level;
import com.dragonshoard.solver.AreaKnapsack;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Owns campaign optima and generated levels. Generated levels are solved once, cached in an LRU of
 * 200, and produced inside a two-thread pool with a 2 s timeout. A full pool answers BUSY.
 */
public final class LevelService {
    public static final int CACHE_SIZE = 200;
    public static final long SOLVE_TIMEOUT_MS = 2000L;
    public static final String DEMO_ID = "x1";
    public static final int DEMO_TIER = 1;
    public static final long DEMO_SEED = 7L;

    private final List<Campaign.Entry> campaign;
    private final Map<String, LevelData> campaignById;
    private final Map<String, LevelData> cache = new LinkedHashMap<>(64, 0.75f, true);
    private final Map<String, CompletableFuture<LevelData>> pending = new ConcurrentHashMap<>();
    private final ThreadPoolExecutor pool;
    private final long timeoutMs;

    public LevelService() {
        this(SOLVE_TIMEOUT_MS);
    }

    public LevelService(long timeoutMs) {
        this.timeoutMs = timeoutMs;
        List<Campaign.Entry> entries;
        try {
            entries = Campaign.loadResource();
        } catch (RuntimeException e) {
            entries = List.of();
        }
        this.campaign = List.copyOf(entries);
        Map<String, LevelData> byId = new LinkedHashMap<>();
        for (Campaign.Entry e : campaign) {
            byId.put(e.level().id(), new LevelData(e.level(), e.optimumValue(), e.optimumPlacements(),
                    e.statesExplored(), e.solveMs(), e.greedyValue(), e.areaBound()));
        }
        this.campaignById = Map.copyOf(byId);
        AtomicInteger counter = new AtomicInteger();
        this.pool = new ThreadPoolExecutor(2, 2, 30, TimeUnit.SECONDS, new SynchronousQueue<>(),
                runnable -> {
                    Thread t = new Thread(runnable, "hoard-solver-" + counter.incrementAndGet());
                    t.setDaemon(true);
                    return t;
                }, new ThreadPoolExecutor.AbortPolicy());
    }

    public List<Campaign.Entry> campaignEntries() {
        return campaign;
    }

    public LevelData campaign(String id) {
        if (campaignById.isEmpty()) {
            throw new ApiException(503, "LEVEL_UNAVAILABLE", "campaign data is not available");
        }
        LevelData data = campaignById.get(id);
        if (data == null) {
            throw LevelIds.notFound();
        }
        return data;
    }

    public LevelData demo() {
        return resolve(DEMO_ID, DEMO_TIER, DEMO_SEED);
    }

    public LevelData resolve(LevelIds.Ref ref) {
        if (ref instanceof LevelIds.Campaign c) {
            return campaign(c.id());
        }
        if (ref instanceof LevelIds.Random r) {
            return resolve(LevelIds.randomId(r.tier(), r.seed()), r.tier(), r.seed());
        }
        LevelIds.Daily d = (LevelIds.Daily) ref;
        return resolve(d.id(), LevelIds.DAILY_TIER, LevelIds.dailySeed(d.date()));
    }

    public LevelData daily(LocalDate date) {
        LevelIds.checkDailyWindow(date);
        return resolve(LevelIds.dailyId(date), LevelIds.DAILY_TIER, LevelIds.dailySeed(date));
    }

    private LevelData resolve(String id, int tier, long seed) {
        LevelData hit = cacheGet(id);
        if (hit != null) {
            return hit;
        }
        CompletableFuture<LevelData> mine = new CompletableFuture<>();
        CompletableFuture<LevelData> existing = pending.putIfAbsent(id, mine);
        if (existing != null) {
            return await(id, existing);
        }
        try {
            pool.execute(() -> {
                try {
                    LevelData data = compute(id, tier, seed);
                    // Cache from the worker: a request that timed out still warms the LRU.
                    cachePut(id, data);
                    mine.complete(data);
                } catch (Throwable t) {
                    mine.completeExceptionally(t);
                } finally {
                    pending.remove(id, mine);
                }
            });
        } catch (RejectedExecutionException e) {
            pending.remove(id, mine);
            throw new ApiException(429, "BUSY", "solver is busy, try again");
        }
        return await(id, mine);
    }

    private LevelData await(String id, CompletableFuture<LevelData> future) {
        try {
            return future.get(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            // Let a retry start a fresh attempt instead of queueing behind the stale future.
            pending.remove(id, future);
            throw new ApiException(503, "LEVEL_UNAVAILABLE", "level generation timed out");
        } catch (ExecutionException e) {
            throw new ApiException(503, "LEVEL_UNAVAILABLE", "level generation failed");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ApiException(503, "LEVEL_UNAVAILABLE", "level generation was interrupted");
        }
    }

    private LevelData compute(String id, int tier, long seed) {
        LevelGenerator.Accepted accepted = LevelGenerator.generateAccepted(tier, seed);
        Level level = accepted.level().withId(id);
        int ceiling = AreaKnapsack.solve(level).bestValue();
        return new LevelData(level, accepted.result().value(), accepted.result().placements(),
                accepted.result().statesExplored(), accepted.result().solveMs(),
                accepted.greedyValue(), ceiling);
    }

    private synchronized LevelData cacheGet(String id) {
        return cache.get(id);
    }

    private synchronized void cachePut(String id, LevelData data) {
        cache.put(id, data);
        while (cache.size() > CACHE_SIZE) {
            var it = cache.entrySet().iterator();
            it.next();
            it.remove();
        }
    }

    public synchronized int cacheSize() {
        return cache.size();
    }

    /** Clears the LRU but keeps campaign data; used by the selfcheck. */
    public synchronized void clearCache() {
        cache.clear();
    }

    public List<String> cachedIds() {
        synchronized (this) {
            return new ArrayList<>(cache.keySet());
        }
    }

    public void close() {
        pool.shutdownNow();
    }
}
