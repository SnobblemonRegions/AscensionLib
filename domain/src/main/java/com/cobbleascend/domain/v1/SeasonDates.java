package com.cobbleascend.domain.v1;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Locale;

/**
 * When everything of a season happens, worked out from its first day alone. Weeks turn at the opening hour in the season's own zone, so summer time
 * moves nothing. The day that limits Starlight is a UTC day, as everywhere in the store.
 */
public record SeasonDates(ZonedDateTime start) {
    public static final int WEEKS = 12;
    public static final LocalTime OPENING_HOUR = LocalTime.of(19, 0);
    public static final ZoneId ZONE = ZoneId.of("America/New_York");
    /** Saturday of week 12. */
    public static final int FINALE_DAY = 82;
    /** Monday of week 11: the last meteor falls an hour before that week begins. */
    public static final int LAST_METEOR_DAY = 70;
    private static final long DAY_MILLIS = 86_400_000L;

    public enum Phase {
        BEFORE, RUNNING, QUIET, FINALE, AFTER;
        public String id() { return name().toLowerCase(Locale.ROOT); }
    }

    /** One moment as the counting sees it. {@code lightDay} is the season day in UTC days, the one the daily limit and the lamp goals use. */
    public record Moment(Phase phase, int week, int day, double dayPart, int lightDay, boolean lampsClosed, double share) {
        public boolean counting() { return phase == Phase.RUNNING || phase == Phase.QUIET || phase == Phase.FINALE; }
    }

    public static SeasonDates of(LocalDate firstDay) { return new SeasonDates(firstDay.atTime(OPENING_HOUR).atZone(ZONE)); }

    public static boolean isMonday(LocalDate day) { return day.getDayOfWeek() == DayOfWeek.MONDAY; }

    /** The first day a season must have had for {@code now} to be the given season day. */
    public static LocalDate firstDayFor(Instant now, int day) {
        var local = now.atZone(ZONE);
        var opened = local.toLocalTime().isBefore(OPENING_HOUR) ? local.toLocalDate().minusDays(1) : local.toLocalDate();
        return opened.minusDays(day);
    }

    public Instant opening() { return start.toInstant(); }
    public Instant end() { return start.plusWeeks(WEEKS).toInstant(); }
    public Instant lastMeteor() { return start.plusDays(LAST_METEOR_DAY).minusHours(1).toInstant(); }
    /** The lamps stop counting and the ending is written. */
    public Instant finale() { return start.plusDays(FINALE_DAY).toInstant(); }
    /** Midnight after the finale: from now on it can be seen again. */
    public Instant replay() { return sunday(0); }
    /** The finale's second show, with the same ending. */
    public Instant secondShow() { return sunday(14); }
    /** The first look at what comes after the season. */
    public Instant hook() { return sunday(20); }

    private Instant sunday(int hour) { return start.toLocalDate().plusDays(FINALE_DAY + 1).atTime(hour, 0).atZone(start.getZone()).toInstant(); }

    public Phase phase(Instant now) {
        if (now.isBefore(opening())) return Phase.BEFORE;
        if (!now.isBefore(end())) return Phase.AFTER;
        if (!now.isBefore(start.plusDays(FINALE_DAY).truncatedTo(ChronoUnit.DAYS).toInstant())) return Phase.FINALE;
        return meteorsStopped(now) ? Phase.QUIET : Phase.RUNNING;
    }

    /** The season day, 0 on the opening Monday; negative before it. A day turns at the opening hour. */
    public int day(Instant now) {
        var local = now.atZone(start.getZone());
        long days = ChronoUnit.DAYS.between(start.toLocalDate(), local.toLocalDate());
        return (int) (local.toLocalTime().isBefore(start.toLocalTime()) ? days - 1 : days);
    }

    /** 1 to 12 while the season runs, 0 before it and 13 after it. */
    public int week(Instant now) {
        int day = day(now);
        return day < 0 ? 0 : Math.min(WEEKS + 1, day / 7 + 1);
    }

    /** The whole calendar day of the finale in the season's zone, midnight to midnight. */
    public boolean finaleDay(Instant now) { return now.atZone(start.getZone()).toLocalDate().equals(start.toLocalDate().plusDays(FINALE_DAY)); }

    public boolean meteorsStopped(Instant now) { return now.isAfter(lastMeteor()); }

    /** UTC days since the one that begins nearest to the opening hour (in New York they are at most an hour apart). */
    public int lightDay(Instant now) {
        long first = Math.floorDiv(opening().toEpochMilli() + DAY_MILLIS / 2, DAY_MILLIS);
        return (int) Math.max(0, Math.floorDiv(now.toEpochMilli(), DAY_MILLIS) - first);
    }

    public Moment at(Instant now, double share) {
        int day = day(now);
        double part = day + (double) (now.toEpochMilli() - start.plusDays(day).toInstant().toEpochMilli()) / DAY_MILLIS;
        return new Moment(phase(now), week(now), day, part, lightDay(now), !now.isBefore(finale()), share);
    }
}
