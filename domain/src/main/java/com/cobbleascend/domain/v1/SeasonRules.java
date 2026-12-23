package com.cobbleascend.domain.v1;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * The rules of a twelve week season (docs/SEASON.md): its challenges, what gives Starlight and how much fits in a day, how a lamp's goal is made,
 * and when lamps and chapters may open. Numbers only: the store counts, {@link SeasonDates} knows the time. Season days count from 0, the opening Monday.
 */
public final class SeasonRules {
    private SeasonRules() {}

    // --- challenges -----------------------------------------------------------------------------------

    /** {@code wave} 2 is the Second Wave: shown from the first day, counted from {@link #SECOND_WAVE_WEEK} on. {@code opensWeek} is for the page only. */
    public record Challenge(String id, String group, int target, int wave, int opensWeek) {}

    public static final int SECOND_WAVE_WEEK = 5;
    /** One group for each lamp, in lamp order. */
    public static final List<String> GROUPS = List.of("moon", "winter", "fire", "light", "hours", "star");
    /** The challenge that counts Starlight itself. */
    public static final String LIGHT_CHALLENGE = "beacon_light";
    public static final String BADGE_CHALLENGE = "winter_badges";

    public static final List<Challenge> CHALLENGES = List.of(
            first("moon_night_catch", "moon", 10), first("moon_all_types", "moon", 18), first("moon_species_50", "moon", 50),
            first("moon_species_150", "moon", 150), first("moon_evolve", "moon", 10), second("moon_hatch", "moon", 5), second("moon_berries", "moon", 30),
            first("winter_snow", "winter", 5), first("winter_biomes", "winter", 12), second("winter_high_low", "winter", 2),
            second("winter_ride", "winter", 200), first("winter_marks", "winter", 6), first(BADGE_CHALLENGE, "winter", 8), first("winter_elite", "winter", 1),
            first("fire_wins", "fire", 25), first("fire_team", "fire", 20), second("fire_underdog", "fire", 10), first("fire_raids_5", "fire", 5),
            second("fire_raids_25", "fire", 25), first("fire_floors", "fire", 15), first("fire_tower_tops", "fire", 2),
            first("beacon_together", "light", 3), first("beacon_requests", "light", 5), first("beacon_trades", "light", 3),
            second("beacon_supplies", "light", 5), first(LIGHT_CHALLENGE, "light", 100), first("beacon_shared", "light", 8),
            first("hours_raise", "hours", 6), first("hours_day", "hours", 4), first("hours_study", "hours", 3), second("hours_traits", "hours", 10),
            first("hours_hundred", "hours", 1), first("hours_prestige", "hours", 1),
            first("stars_crater", "star", 3), new Challenge("stars_torn", "star", 2, 1, 3), second("stars_make", "star", 1), first("stars_first_map", "star", 1),
            first("stars_six_types", "star", 6), second("stars_crown", "star", 3), first("stars_keeper", "star", 1));

    private static final Map<String, Challenge> BY_ID = byId();

    private static Challenge first(String id, String group, int target) { return new Challenge(id, group, target, 1, 1); }
    private static Challenge second(String id, String group, int target) { return new Challenge(id, group, target, 2, SECOND_WAVE_WEEK); }

    private static Map<String, Challenge> byId() {
        var out = new LinkedHashMap<String, Challenge>();
        for (var challenge : CHALLENGES) if (out.put(challenge.id(), challenge) != null) throw new IllegalStateException("Twice: " + challenge.id());
        return Map.copyOf(out);
    }

    public static Optional<Challenge> challenge(String id) { return Optional.ofNullable(BY_ID.get(id)); }

    /** Whether this challenge counts in that week. */
    public static boolean counts(Challenge challenge, int week) { return challenge.wave() == 1 || week >= SECOND_WAVE_WEEK; }

    /** The old marks and the lanterns a server really has. What cannot be done there is never asked for. */
    public record Places(int marks, int lanterns) {
        public static final String MARKS = "winter_marks", LANTERNS = "chapter4";
        public static final int MOST_MARKS = 6, MOST_LANTERNS = 4;
        /** The size of the lanterns' task when there are none: catches or wins at night or in a cave. */
        public static final int INSTEAD = 3;
        public static final Places ALL = new Places(MOST_MARKS, MOST_LANTERNS);

        public Places {
            marks = Math.max(0, Math.min(MOST_MARKS, marks));
            lanterns = Math.max(0, Math.min(MOST_LANTERNS, lanterns));
        }

        /** 0: this challenge cannot be done here, so it is not one of the season's. */
        public int target(Challenge challenge) { return challenge.id().equals(MARKS) ? marks : challenge.target(); }

        public int goal(Chapter chapter) { return !chapter.id().equals(LANTERNS) ? chapter.goal() : lanterns == 0 ? INSTEAD : lanterns; }

        /** How many challenges there are, and so how many the last reward asks for. */
        public int challenges() { return (int) CHALLENGES.stream().filter(challenge -> target(challenge) > 0).count(); }
    }

    /** How many finished challenges earn a reward. The last one means all that can be done ({@link Places#challenges}). */
    public static final List<Integer> STEPS = List.of(10, 20, 30, 40);

    // --- Starlight ------------------------------------------------------------------------------------

    /** What gives Starlight: how much each time, and at most how much of it in a day. */
    public enum Light {
        /** The first thing that gives Starlight on a day; the store adds it by itself. */
        FIRST(5, 5), CATCH(1, 5), BATTLE(1, 5), GROW(1, 3), REQUEST(3, 9), RAID(3, 9), BOSS(4, 8), FLOOR(1, 10), CHARTER(5, 15), BADGE(10, 20), CHALLENGE(5, 20);

        public final int each;
        public final int mostInADay;

        Light(int each, int mostInADay) { this.each = each; this.mostInADay = mostInADay; }

        public String id() { return name().toLowerCase(Locale.ROOT); }

        public static Optional<Light> of(String id) {
            for (var light : values()) if (light.id().equals(id)) return Optional.of(light);
            return Optional.empty();
        }
    }

    public static final int DAY_LIMIT = 20;
    public static final int LAST_DAY_LIMIT = 30;
    /** The first season day with the higher limit: week 12. */
    public static final int LAST_PUSH_DAY = 77;

    public static int dayLimit(int day) { return day >= LAST_PUSH_DAY ? LAST_DAY_LIMIT : DAY_LIMIT; }

    /** The Starlight {@code times} of one source really give, when {@code ofSource} of it and {@code inAll} of everything were already given today. */
    public static int given(Light source, int times, int ofSource, int inAll, int day) {
        long wanted = (long) Math.max(0, times) * source.each;
        long room = Math.min(source.mostInADay - ofSource, dayLimit(day) - inAll);
        return (int) Math.max(0, Math.min(wanted, room));
    }

    // --- lamps ----------------------------------------------------------------------------------------

    /** The days of one lamp: its weeks run from {@code opensDay} to {@code aimDay}, its goal is made on {@code goalDay}, and it may light from {@code storyDay}. */
    public record Lamp(int number, int opensDay, int goalDay, int storyDay, int aimDay) {
        public int weeks() { return (aimDay - opensDay) / 7; }
    }

    public static final List<Lamp> LAMPS = List.of(new Lamp(1, 0, 3, 7, 14), new Lamp(2, 14, 14, 21, 28), new Lamp(3, 28, 28, 35, 42),
            new Lamp(4, 42, 42, 42, 49), new Lamp(5, 49, 49, 56, 63), new Lamp(6, 63, 63, 70, 77));

    /** The one dial of the lamp goals. Chosen before the season opens, never turned during it. */
    public static final double SHARE = 1.31;
    /** One player counts for at most this much a week when a goal is made. Everything they give still goes into the lamps. */
    public static final int WEEK_MAX = 60;
    /** The first lamp has no two weeks behind it: players who gave this much in three days, times 1.5, times 40 a week. */
    public static final int FIRST_MIN = 5;
    public static final double FIRST_MORE = 1.5;
    public static final int FIRST_ASK = 40;

    /** The first lamp's goal, from how many players gave {@link #FIRST_MIN} or more in the first three days. */
    public static long firstGoal(int players) { return Math.max(1, (long) Math.rint(players * FIRST_MORE) * FIRST_ASK * LAMPS.get(0).weeks()); }

    /** A later lamp's goal. {@code playerWeeks} holds the Starlight of each player in each of the last two weeks, one entry for a player and week. */
    public static long laterGoal(Lamp lamp, Collection<Integer> playerWeeks, double share) {
        long counted = 0;
        for (int week : playerWeeks) counted += Math.min(WEEK_MAX, week);
        // a hair below, so that a product which should be whole is not pushed up by its binary fraction
        return Math.max(1, (long) Math.ceil(counted / 2.0 * share * lamp.weeks() - 1e-9));
    }

    public enum Pace {
        /** The goal is not made yet. */
        WAITING, LIT, AHEAD, CLOSE, BEHIND;
        public String id() { return name().toLowerCase(Locale.ROOT); }
    }

    /**
     * How a lamp is doing: its light against the even share of its goal by now, from the day its weeks begin to the day it should be lit.
     * {@code day} may hold a part of a day.
     */
    public static Pace pace(Lamp lamp, long goal, long light, boolean lit, double day) {
        if (lit) return Pace.LIT;
        if (goal <= 0) return Pace.WAITING;
        if (day > lamp.aimDay()) return Pace.BEHIND;
        double even = goal * Math.max(0, (day - lamp.opensDay()) / (lamp.aimDay() - lamp.opensDay()));
        return light >= even * 1.05 ? Pace.AHEAD : light >= even * 0.85 ? Pace.CLOSE : Pace.BEHIND;
    }

    public enum Ending {
        CAUGHT, SHATTERED;
        public String id() { return name().toLowerCase(Locale.ROOT); }
        /** All six lit is Caught; one dark lamp is Shattered. There is no hidden score. */
        public static Ending of(int lampsLit) { return lampsLit >= LAMPS.size() ? CAUGHT : SHATTERED; }
    }

    // --- chapters -------------------------------------------------------------------------------------

    /**
     * A chapter opens for everyone when its lamp is lit, or on {@code lastDay} if it is still dark. {@code goal} is the size of its small task;
     * a {@code taskless} one has none, so finishing it is the task.
     */
    public record Chapter(String id, int lamp, int goal, int lastDay, boolean taskless) {}

    public static final List<Chapter> CHAPTERS = List.of(new Chapter("prologue", 0, 1, 0, true), new Chapter("chapter1", 1, 3, 14, false),
            new Chapter("chapter2", 2, 5, 28, false), new Chapter("chapter3", 3, 10, 42, false), new Chapter("chapter4", 4, 4, 49, false),
            new Chapter("chapter5", 5, 2, 63, false), new Chapter("chapter6", 6, 1, 72, true));

    public static Optional<Chapter> chapter(String id) { return CHAPTERS.stream().filter(chapter -> chapter.id().equals(id)).findFirst(); }

    public static boolean opens(Chapter chapter, boolean lampLit, int day) { return chapter.lamp() == 0 || lampLit || day >= chapter.lastDay(); }
}
