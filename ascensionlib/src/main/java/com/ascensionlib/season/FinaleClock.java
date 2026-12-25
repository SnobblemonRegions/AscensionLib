package com.ascensionlib.season;

import com.cobbleascend.domain.v1.SeasonDates;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * One finale show: its beats, their times, the bar and who takes part. No Minecraft and no store in here; the time is always given. What changed waits
 * in {@link #takeNews} and is told by the server's next tick, never from inside a hit. It cannot be lost: when the last round is over the bar is pushed to zero.
 */
final class FinaleClock {
    enum Beat {
        DOORS(1800, 10), GATHER(180, 10), KEEPERS(180, 20), ROUND(240, 40), STILL(10, 5), ENDING(300, 20), PARTY(600, 20), DONE(5, 5);

        final long millis, fastMillis;
        Beat(int seconds, int fast) { millis = seconds * 1000L; fastMillis = fast * 1000L; }
        String id() { return name().toLowerCase(Locale.ROOT); }
    }

    /** How a show runs: {@code test} means that the ending was given, and nothing may be written or paid. */
    record Kind(String name, boolean again, boolean fast, boolean test) {}
    /** What the lamps decided. */
    record Outcome(String ending, List<Integer> lit) {}
    /** A show that should be open now, and when it starts. */
    record Due(String name, Instant start) {}

    static final String SATURDAY = "saturday", SUNDAY = "sunday";
    static final int ROUNDS = 3;
    static final double SPARK = 350;
    static final long SPARK_MILLIS = 8000;
    /** A show that broke off goes on by itself within this time; after it staff decide. */
    static final long RECOVER_MILLIS = Duration.ofMinutes(20).toMillis();
    /** How late a show may still begin by itself when the server was away at its start. */
    static final long LATE_MILLIS = Duration.ofHours(5).toMillis();
    static final long LATE_START_MILLIS = Duration.ofMinutes(10).toMillis();
    private static final double FIGHTER = 1700, CARRIER = 1050, SHARE = 0.6;
    /** Someone who did something this recently is here, whatever the last list says. */
    private static final long ACTIVE_MILLIS = 60_000;
    private static final int[] MARKS = {75, 50, 25, 0};

    private final Kind kind;
    private final int places;
    private Beat beat = Beat.DOORS;
    private int round;
    private long since, endsAt;
    private double size, left;
    private boolean pushed, stopped;
    /** How many of {@link #MARKS} were told. */
    private int told;
    private Outcome outcome;
    /** The people the bar is made for in this round, and how many of them fight. */
    private int people, fighting;
    private final Set<UUID> fighters = new LinkedHashSet<>(), carriers = new LinkedHashSet<>();
    private final Set<UUID> roundFighters = new LinkedHashSet<>(), roundCarriers = new LinkedHashSet<>();
    private final Map<UUID, Long> sparks = new HashMap<>(), active = new HashMap<>();
    private Set<UUID> present = Set.of();
    private final List<UUID> joined = new ArrayList<>();
    private final List<String> news = new ArrayList<>();

    /** Opens the doors now. {@code places} is how many can fight at once. */
    FinaleClock(Kind kind, Outcome known, int places, long now, long start) {
        this(kind, known, places);
        since = now;
        endsAt = Math.max(now, start);
        tell();
    }

    private FinaleClock(Kind kind, Outcome known, int places) {
        this.kind = kind;
        this.outcome = known;
        this.places = places;
    }

    // --- when a show is due ---------------------------------------------------------------------------

    /**
     * The show whose doors should be open now, or null. {@code played} are the shows that began, {@code moved} the starts staff chose. A server that was
     * away at the start opens the doors when it is back and begins ten minutes later.
     */
    static Due due(SeasonDates dates, Set<String> played, Map<String, Long> moved, long now) {
        var next = next(dates, played, moved, now);
        if (next == null || now < next.start.toEpochMilli() - Beat.DOORS.millis) return null;
        return now < next.start.toEpochMilli() ? next : new Due(next.name, Instant.ofEpochMilli(now + LATE_START_MILLIS));
    }

    /** When a show starts if nobody and nothing moved it. */
    static long planned(SeasonDates dates, String name) { return (name.equals(SATURDAY) ? dates.finale() : dates.secondShow()).toEpochMilli(); }

    /** The next show that can still begin by itself, or null. */
    static Due next(SeasonDates dates, Set<String> played, Map<String, Long> moved, long now) {
        for (var name : List.of(SATURDAY, SUNDAY)) {
            if (played.contains(name)) continue;
            long start = moved.getOrDefault(name, planned(dates, name));
            if (now < start + LATE_MILLIS) return new Due(name, Instant.ofEpochMilli(start));
        }
        return null;
    }

    // --- the beats ------------------------------------------------------------------------------------

    /** Goes on when it is time. {@code close} ends the count of the lamps; if it throws, the doors stay open and the next tick tries again. */
    synchronized void tick(long now, Supplier<Outcome> close) {
        if (beat == Beat.ROUND && left <= 0) { marks(); enter(Beat.STILL, 0, now); return; }
        if (now < endsAt) return;
        switch (beat) {
            case DOORS -> {
                if (!kind.test) outcome = close.get();
                enter(Beat.GATHER, 0, now);
            }
            case GATHER -> enter(Beat.KEEPERS, 0, now);
            case KEEPERS -> { firstPeople(); startRound(1, now); }
            case ROUND -> {
                if (round < ROUNDS) { nextPeople(); startRound(round + 1, now); return; }
                pushed = true;
                left = 0;
                told = MARKS.length;
                news.add("{\"state\":\"bar\",\"at\":0}");
                enter(Beat.STILL, 0, now);
            }
            case STILL -> enter(Beat.ENDING, 0, now);
            case ENDING -> enter(Beat.PARTY, 0, now);
            case PARTY -> enter(Beat.DONE, 0, now);
            case DONE -> { }
        }
    }

    private long length(Beat of) { return kind.fast ? of.fastMillis : of.millis; }

    private void enter(Beat next, int nextRound, long now) {
        beat = next;
        round = nextRound;
        since = now;
        endsAt = now + length(next);
        tell();
    }

    private void startRound(int number, long now) {
        roundFighters.clear();
        roundCarriers.clear();
        round = number;
        double share = number == 1 && size == 0 ? 1 : share();
        resize(share);
        enter(Beat.ROUND, number, now);
    }

    /** Half of those who are here, so that people who only watch make the bar no longer. */
    private void firstPeople() {
        people = Math.max(1, (present.size() + 1) / 2);
        fighting = Math.min(people, places);
    }

    /** Those who did something in the round before. */
    private void nextPeople() {
        people = Math.max(1, roundFighters.size() + roundCarriers.size());
        fighting = roundFighters.isEmpty() && roundCarriers.isEmpty() ? 1 : roundFighters.size();
    }

    /** The size for {@link #people}; the share of the bar stays what it was. */
    private void resize(double share) {
        double minutes = (ROUNDS + 1 - round) * length(Beat.ROUND) / 60_000.0;
        size = minutes * SHARE * (fighting * FIGHTER + (people - fighting) * CARRIER);
        left = share * size;
    }

    private double share() { return size <= 0 ? 0 : Math.min(1, left / size); }

    // --- the people -----------------------------------------------------------------------------------

    /** Who is in the hub. When there are fewer than the bar was made for, it gets smaller and keeps its share. */
    synchronized void present(Collection<UUID> inHub, long now) {
        present = Set.copyOf(inHub);
        if (beat != Beat.ROUND || present.isEmpty() || left <= 0) return;
        var here = new LinkedHashSet<>(present);
        active.forEach((player, at) -> { if (now - at < ACTIVE_MILLIS) here.add(player); });
        int most = round == 1 ? Math.max(1, (here.size() + 1) / 2) : here.size();
        if (most >= people) return;
        double share = share();
        fighting = Math.max(1, Math.round((float) fighting * most / people));
        people = most;
        resize(share);
    }

    synchronized void hit(UUID player, double weighted, long now) {
        if (beat != Beat.ROUND || left <= 0 || !(weighted > 0) || Double.isInfinite(weighted)) return;
        left = Math.max(0, left - weighted);
        takesPart(player);
        carriers.remove(player);
        roundCarriers.remove(player);
        fighters.add(player);
        roundFighters.add(player);
        active.put(player, now);
        marks();
    }

    synchronized boolean spark(UUID player, long now) {
        if (beat != Beat.ROUND || left <= 0) return false;
        var last = sparks.get(player);
        if (last != null && now - last < SPARK_MILLIS) return false;
        sparks.put(player, now);
        left = Math.max(0, left - SPARK);
        takesPart(player);
        if (!fighters.contains(player)) carriers.add(player);
        if (!roundFighters.contains(player)) roundCarriers.add(player);
        active.put(player, now);
        marks();
        return true;
    }

    private void takesPart(UUID player) { if (!fighters.contains(player) && !carriers.contains(player)) joined.add(player); }

    /** Tells each mark of the bar once. */
    private void marks() {
        while (told < MARKS.length && (MARKS[told] == 0 ? left <= 0 : share() * 100 <= MARKS[told])) news.add("{\"state\":\"bar\",\"at\":" + MARKS[told++] + "}");
    }

    // --- staff ----------------------------------------------------------------------------------------

    /** Moves the start while the doors are open; never before now. Returns the new start, or -1 when the show has begun. */
    synchronized long move(long millis, long now) {
        if (beat != Beat.DOORS) return -1;
        endsAt = Math.max(now, endsAt + millis);
        tell();
        return endsAt;
    }

    synchronized void stop(long now) {
        if (beat == Beat.DONE) return;
        stopped = true;
        enter(Beat.DONE, 0, now);
    }

    // --- a break --------------------------------------------------------------------------------------

    /** Everything needed to go on after a break. */
    synchronized JsonObject save(long now) {
        var out = new JsonObject();
        out.addProperty("name", kind.name);
        out.addProperty("again", kind.again);
        out.addProperty("fast", kind.fast);
        out.addProperty("beat", beat.id());
        out.addProperty("round", round);
        out.addProperty("endsAt", endsAt);
        out.addProperty("size", size);
        out.addProperty("left", left);
        out.addProperty("pushed", pushed);
        out.addProperty("told", told);
        out.addProperty("people", people);
        out.addProperty("fighting", fighting);
        if (outcome != null) {
            out.addProperty("ending", outcome.ending);
            out.add("lit", lit());
        }
        out.add("fighters", ids(fighters));
        out.add("carriers", ids(carriers));
        out.addProperty("savedAt", now);
        return out;
    }

    /** Whether a saved show goes on by itself: while it had not begun, or within twenty minutes; never when staff stopped it. */
    static boolean goesOn(JsonObject saved, long now) {
        if (saved.has("stopped")) return false;
        if (saved.get("beat").getAsString().equals(Beat.DOORS.id())) return now < saved.get("endsAt").getAsLong() + LATE_MILLIS;
        return now - saved.get("savedAt").getAsLong() <= RECOVER_MILLIS;
    }

    /** Goes on from the start of the beat that was running; a round has the bar as it was saved. */
    static FinaleClock resume(JsonObject saved, int places, long now) {
        Outcome outcome = null;
        if (saved.has("ending")) {
            var lit = new ArrayList<Integer>();
            saved.getAsJsonArray("lit").forEach(n -> lit.add(n.getAsInt()));
            outcome = new Outcome(saved.get("ending").getAsString(), List.copyOf(lit));
        }
        var out = new FinaleClock(new Kind(saved.get("name").getAsString(), saved.get("again").getAsBoolean(), saved.get("fast").getAsBoolean(), false), outcome, places);
        out.size = saved.get("size").getAsDouble();
        out.left = saved.get("left").getAsDouble();
        out.pushed = saved.get("pushed").getAsBoolean();
        out.told = saved.get("told").getAsInt();
        out.people = saved.get("people").getAsInt();
        out.fighting = saved.get("fighting").getAsInt();
        saved.getAsJsonArray("fighters").forEach(id -> out.fighters.add(UUID.fromString(id.getAsString())));
        saved.getAsJsonArray("carriers").forEach(id -> out.carriers.add(UUID.fromString(id.getAsString())));
        var beat = Beat.valueOf(saved.get("beat").getAsString().toUpperCase(Locale.ROOT));
        if (beat == Beat.DOORS) {
            long start = saved.get("endsAt").getAsLong();
            out.since = now;
            out.endsAt = start > now ? start : now + LATE_START_MILLIS;
            out.tell();
        } else out.enter(beat, saved.get("round").getAsInt(), now);
        return out;
    }

    /** The same show from the moment the doors close, with a full bar; one whose doors are still open keeps them open. Who took part stays so. */
    static FinaleClock restart(JsonObject saved, int places, long now) {
        var out = resume(saved, places, now);
        if (out.beat == Beat.DOORS) return out;                // the lamps may still count: never close them early
        out.size = out.left = 0;
        out.pushed = false;
        out.told = 0;
        out.news.clear();
        out.enter(Beat.GATHER, 0, now);
        return out;
    }

    // --- what the others see --------------------------------------------------------------------------

    synchronized JsonObject show() {
        var out = new JsonObject();
        out.addProperty("beat", beat.id());
        out.addProperty("round", round);
        out.addProperty("since", since);
        out.addProperty("endsAt", endsAt);
        out.addProperty("bar", bar());
        out.addProperty("size", size);
        out.addProperty("left", left);
        out.addProperty("pushed", pushed);
        out.addProperty("again", kind.again);
        out.addProperty("fast", kind.fast);
        out.addProperty("test", kind.test);
        out.add("lit", lit());
        out.addProperty("ending", outcome == null ? "" : outcome.ending);
        out.addProperty("fighters", fighters.size());
        out.addProperty("carriers", carriers.size());
        return out;
    }

    /** Full before the first round, empty after the last. A bar that is not empty never shows as empty. */
    private double bar() {
        if (beat.ordinal() < Beat.ROUND.ordinal()) return 1;
        return Math.ceil(share() * 10_000) / 10_000;
    }

    private JsonArray lit() {
        var out = new JsonArray();
        if (outcome != null) outcome.lit.forEach(out::add);
        return out;
    }

    private static JsonArray ids(Set<UUID> players) {
        var out = new JsonArray();
        players.forEach(player -> out.add(player.toString()));
        return out;
    }

    private void tell() {
        var out = new JsonObject();
        out.addProperty("state", "beat");
        show().entrySet().forEach(entry -> out.add(entry.getKey(), entry.getValue()));
        news.add(out.toString());
    }

    synchronized List<String> takeNews() { var out = List.copyOf(news); news.clear(); return out; }
    /** Who took part for the first time since the last call. */
    synchronized List<UUID> takeJoined() { var out = List.copyOf(joined); joined.clear(); return out; }
    /** Those could not be saved: they come again. */
    synchronized void joinedAgain(List<UUID> players) { joined.addAll(0, players); }

    Kind kind() { return kind; }
    synchronized Beat beat() { return beat; }
    synchronized long endsAt() { return endsAt; }
    synchronized boolean over(long now) { return beat == Beat.DONE && now >= endsAt; }
    synchronized boolean stopped() { return stopped; }
}
