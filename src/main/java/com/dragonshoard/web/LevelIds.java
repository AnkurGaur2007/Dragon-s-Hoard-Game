package com.dragonshoard.web;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.time.temporal.ChronoUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Strict level id parsing: campaign c01..c12, random r:tier:seed, daily d:YYYY-MM-DD (UTC). */
public final class LevelIds {
    public static final long MAX_SEED = 2147483647L;
    public static final int DAILY_TIER = 3;
    public static final int DAILY_WINDOW_DAYS = 400;

    private static final Pattern CAMPAIGN = Pattern.compile("c(0[1-9]|1[0-2])");
    private static final Pattern RANDOM = Pattern.compile("r:([1-4]):(0|[1-9][0-9]{0,9})");
    private static final Pattern DAILY = Pattern.compile("d:(\\d{4}-\\d{2}-\\d{2})");
    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT);

    private LevelIds() {
    }

    public sealed interface Ref permits Campaign, Random, Daily {
    }

    public record Campaign(String id) implements Ref {
    }

    public record Random(int tier, long seed) implements Ref {
    }

    public record Daily(String id, LocalDate date) implements Ref {
    }

    public static Ref parse(String raw) {
        if (raw == null) {
            throw notFound();
        }
        Matcher campaign = CAMPAIGN.matcher(raw);
        if (campaign.matches()) {
            return new Campaign(raw);
        }
        Matcher random = RANDOM.matcher(raw);
        if (random.matches()) {
            long seed = Long.parseLong(random.group(2));
            if (seed > MAX_SEED) {
                throw notFound();
            }
            return new Random(Integer.parseInt(random.group(1)), seed);
        }
        Matcher daily = DAILY.matcher(raw);
        if (daily.matches()) {
            LocalDate date = parseDate(daily.group(1));
            checkDailyWindow(date);
            return new Daily(raw, date);
        }
        throw notFound();
    }

    public static String randomId(int tier, long seed) {
        return "r:" + tier + ":" + seed;
    }

    public static String dailyId(LocalDate date) {
        return "d:" + date;
    }

    /** Daily seed: the date digits as one decimal number, e.g. 2026-12-10 -> 20261210. */
    public static long dailySeed(LocalDate date) {
        return date.getYear() * 10000L + date.getMonthValue() * 100L + date.getDayOfMonth();
    }

    public static LocalDate today() {
        return LocalDate.now(java.time.ZoneOffset.UTC);
    }

    public static LocalDate parseDate(String text) {
        try {
            return LocalDate.parse(text, DATE_FORMAT);
        } catch (RuntimeException e) {
            throw notFound();
        }
    }

    public static void checkDailyWindow(LocalDate date) {
        long days = Math.abs(ChronoUnit.DAYS.between(today(), date));
        if (days > DAILY_WINDOW_DAYS) {
            throw notFound();
        }
    }

    public static ApiException notFound() {
        return new ApiException(404, "LEVEL_NOT_FOUND", "no level with that id");
    }
}
