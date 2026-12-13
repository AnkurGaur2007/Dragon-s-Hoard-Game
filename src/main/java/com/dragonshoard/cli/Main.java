package com.dragonshoard.cli;

import com.dragonshoard.level.Campaign;
import com.dragonshoard.level.CampaignBuilder;
import com.dragonshoard.level.LevelGenerator;
import com.dragonshoard.model.Cell;
import com.dragonshoard.model.Item;
import com.dragonshoard.model.Level;
import com.dragonshoard.model.Placement;
import com.dragonshoard.model.Shape;
import com.dragonshoard.solver.ExactSolver;
import com.dragonshoard.solver.GreedySolver;
import com.dragonshoard.solver.SolveResult;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Hand-written argument parser. Errors are one line on stderr with exit code 1. */
public final class Main {

    private Main() {
    }

    public static void main(String[] args) {
        int code;
        try {
            code = run(args);
        } catch (Exception e) {
            String message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            System.err.println("error: " + message);
            code = 1;
        }
        System.exit(code);
    }

    static int run(String[] args) throws Exception {
        if (args.length == 0) {
            System.err.println("usage: serve [--port 8080] [--host 127.0.0.1] | gen-campaign --out FILE | "
                    + "solve (--level cNN | --tier T --seed S) | selfcheck [--quick] [--http]");
            return 1;
        }
        switch (args[0]) {
            case "serve":
                return serve(args);
            case "gen-campaign":
                return genCampaign(args);
            case "solve":
                return solve(args);
            case "selfcheck":
                return selfcheck(args);
            default:
                System.err.println("error: unknown command: " + args[0]);
                return 1;
        }
    }

    private static int genCampaign(String[] args) throws Exception {
        String out = value(args, "--out");
        if (out == null) {
            System.err.println("error: gen-campaign needs --out FILE");
            return 1;
        }
        List<Campaign.Entry> entries = CampaignBuilder.build();
        Campaign.write(Path.of(out), entries);
        long worst = 0;
        for (Campaign.Entry e : entries) {
            worst = Math.max(worst, e.solveMs());
        }
        System.out.println("gen-campaign: " + entries.size() + " levels -> " + out
                + " (worst solve " + worst + " ms)");
        return 0;
    }

    private static int solve(String[] args) {
        String levelId = value(args, "--level");
        Level level;
        if (levelId != null) {
            level = null;
            for (Campaign.Entry e : Campaign.loadResource()) {
                if (e.level().id().equals(levelId)) {
                    level = e.level();
                }
            }
            if (level == null) {
                System.err.println("error: unknown level: " + levelId);
                return 1;
            }
        } else {
            String tierText = value(args, "--tier");
            String seedText = value(args, "--seed");
            if (tierText == null || seedText == null) {
                System.err.println("error: solve needs --level cNN or --tier T --seed S");
                return 1;
            }
            level = LevelGenerator.generate(parseInt(tierText, "--tier"), parseLong(seedText, "--seed"));
        }

        SolveResult result = ExactSolver.solve(level, ExactSolver.DEFAULT_TIME_BUDGET_MS,
                ExactSolver.DEFAULT_MAX_STATES);
        int greedy = GreedySolver.byDensity(level).value();

        System.out.println(level.id() + "  \"" + level.name() + "\"  tier " + level.tier()
                + "  " + level.w() + "x" + level.h() + "  seed " + level.seed());
        printBoard(level, result.placements());
        System.out.println("optimum " + result.value() + "  (" + result.placements().size()
                + " of " + level.items().size() + " items, A.. = level order)");
        System.out.println("ceiling " + result.areaBound() + "   greedy " + greedy);
        System.out.println("states " + result.statesExplored() + "  memoHits " + result.memoHits()
                + "  solve " + result.solveMs() + " ms");
        return 0;
    }

    private static void printBoard(Level level, List<Placement> placements) {
        char[][] grid = new char[level.h()][level.w()];
        for (char[] row : grid) {
            java.util.Arrays.fill(row, '.');
        }
        Map<Integer, Character> letters = new HashMap<>();
        for (int i = 0; i < level.items().size(); i++) {
            letters.put(level.items().get(i).id(), (char) ('A' + i));
        }
        for (Placement p : placements) {
            Item item = level.item(p.itemId());
            Shape shape = item.shape().rotation(p.turns());
            for (Cell c : shape.cells()) {
                grid[p.y() + c.y()][p.x() + c.x()] = letters.get(p.itemId());
            }
        }
        StringBuilder sb = new StringBuilder();
        for (char[] row : grid) {
            sb.append("  ").append(row).append('\n');
        }
        System.out.print(sb);
    }

    private static int serve(String[] args) throws Exception {
        int port = 8080;
        String host = "127.0.0.1";
        String portText = value(args, "--port");
        if (portText != null) {
            port = parseInt(portText, "--port");
        }
        String hostText = value(args, "--host");
        if (hostText != null) {
            host = hostText;
        }
        if (port < 0 || port > 65535) {
            System.err.println("error: --port must be 0..65535, got " + port);
            return 1;
        }
        com.dragonshoard.web.HoardServer.Handle handle = com.dragonshoard.web.HoardServer.start(port, host);
        Runtime.getRuntime().addShutdownHook(new Thread(handle::stop));
        System.out.println("Dragon's Hoard server on http://" + host + ":" + handle.port() + "/");
        new java.util.concurrent.CountDownLatch(1).await();
        return 0;
    }

    private static int selfcheck(String[] args) {
        boolean quick = false;
        boolean http = false;
        for (int i = 1; i < args.length; i++) {
            if ("--quick".equals(args[i])) {
                quick = true;
            } else if ("--http".equals(args[i])) {
                http = true;
            } else {
                System.err.println("error: unknown selfcheck option: " + args[i]);
                return 1;
            }
        }
        int core = SelfCheck.run(quick);
        if (!http) {
            System.out.println("selfcheck: http checks skipped (pass --http)");
            return core;
        }
        int web = com.dragonshoard.web.HttpSelfCheck.run();
        return core == 0 && web == 0 ? 0 : 1;
    }

    private static int parseInt(String text, String flag) {
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(flag + " must be a number, got " + text);
        }
    }

    private static long parseLong(String text, String flag) {
        try {
            return Long.parseLong(text);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(flag + " must be a number, got " + text);
        }
    }

    private static String value(String[] args, String flag) {
        for (int i = 1; i < args.length - 1; i++) {
            if (flag.equals(args[i])) {
                return args[i + 1];
            }
        }
        return null;
    }
}
