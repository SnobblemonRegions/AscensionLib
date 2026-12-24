package com.cobbleascend.domain.v1;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/** The Hanging Foundry (docs/EXPEDITIONS-DESIGN.md): a crucible on giant chains and an unfinished Poke Ball. Its goal, its steps, the work logs and the pour. */
public final class HangingFoundry {
    private HangingFoundry() {}

    public static final String KEYS = "keys", LOGS = "logs", CAST = "cast";

    public static final Expedition EXPEDITION = new Expedition("hanging_foundry", "The Hanging Foundry",
            "The greatest Poke Ball ever cast hangs here unfinished. Win the foremen's three valve keys, pour its metal, and beat the Forgemaster.",
            "Metal Alloy, Auspicious and Malicious Armor, Cherish Balls and the TMs of steel",
            List.of(
                    new Expedition.Step(KEYS, "Win the foremen's valve keys", Set.of(Foreman.BELLOWS.post(), Foreman.MOULDS.post(), Foreman.CRANE.post()), Set.of(), "", List.of(
                            "Cross the bridge to the ring round the crucible. The tracker names the foreman who still has a key.",
                            "Bessa works the bellows, left of the crucible. Tarn runs the mould shop, on the right. Pike is on the crane: climb the tower left of the bridge.")),
                    new Expedition.Step(LOGS, "Read the work logs", Set.of("1", "2", "3"), Set.of(), CAST, List.of(
                            "Three work logs say how many minutes lay between the valves at the last good pour.",
                            "One log is in the office by the bridge, one in the crane's cab above the Ball, one on the tapping floor: go down the tower right of the bridge.")),
                    new Expedition.Step(CAST, "Pour the great Poke Ball", Set.of(Expedition.DONE), Set.of(KEYS), "", List.of(
                            "Four valves stand round the crucible, each with a pipe in its own colour. Open them in the order of the logs, the earliest first.",
                            "Set one valve at 0 minutes and work out the others from the logs. All four must be open within " + Pour.SECONDS + " seconds, so plan first and then run.")),
                    new Expedition.Step(Expedition.LEAD, "Face Forgemaster Hild", Set.of(Expedition.DONE), Set.of(CAST), "", List.of(
                            "The Forgemaster waits in the casting hall, on the far side of the crucible.",
                            "Walk round the ring to the side opposite the bridge you came by, and in between the furnaces. Heal your team first.")),
                    new Expedition.Step(Expedition.VAULT, "Open the vault behind the casting hall", Set.of(Expedition.DONE), Set.of(Expedition.LEAD), "", List.of(
                            "The door behind the Forgemaster leads to the vault.",
                            "The vault chest stands at the end of the red carpet."))),
            Set.of("ball", "slag", "bellows"));

    /** The three with a key. The post is also their mark in {@link #KEYS}, and written into saves: never rename. */
    public enum Foreman {
        BELLOWS("bellows", "Foreman Bessa", "at the bellows, left of the crucible"),
        MOULDS("moulds", "Foreman Tarn", "in the mould shop, right of the crucible"),
        CRANE("crane", "Foreman Pike", "on the crane, up the tower left of the bridge");

        private final String post, title, where;

        Foreman(String post, String title, String where) {
            this.post = post;
            this.title = title;
            this.where = where;
        }

        public String post() { return post; }
        public String title() { return title; }
        /** Seen from the front bridge. */
        public String where() { return where; }

        /** Whoever a player has not beaten yet, in the order they are met. */
        public static List<Foreman> left(Set<String> beaten) {
            return Arrays.stream(values()).filter(foreman -> !beaten.contains(foreman.post)).toList();
        }
    }

    /** The four valves; each pours one part of the Ball. The order is part of every player's answer and the ids are written into chunks and saves: append only. */
    public enum Valve {
        RED("red", "Red Valve"), WHITE("white", "White Valve"), BLACK("black", "Black Valve"), GOLD("gold", "Gold Valve");

        private final String id, title;

        Valve(String id, String title) {
            this.id = id;
            this.title = title;
        }

        public String id() { return id; }
        public String title() { return title; }

        public static Optional<Valve> of(String id) {
            return Arrays.stream(values()).filter(valve -> valve.id.equals(id)).findFirst();
        }
    }

    /** One work log: {@code valve} was opened this many minutes after {@code other}, or before it. */
    public record Log(Valve valve, int minutes, boolean after, Valve other) {
        public boolean fits(Map<Valve, Integer> times) {
            return times.get(valve) - times.get(other) == (after ? minutes : -minutes);
        }

        public String text() { return "the " + valve.title() + " was opened " + minutes + " minutes " + (after ? "after" : "before") + " the " + other.title(); }
    }

    private static Random random(String what, String site, UUID player) {
        var seed = UUID.nameUUIDFromBytes((what + "|" + site + "|" + player).getBytes(StandardCharsets.UTF_8));
        return new Random(seed.getMostSignificantBits() ^ seed.getLeastSignificantBits());
    }

    /** The order this player must open the valves in here. Everyone has their own. */
    public static List<Valve> order(String site, UUID player) {
        var valves = new ArrayList<>(Arrays.asList(Valve.values()));
        Collections.shuffle(valves, random("hanging_foundry", site, player));
        return List.copyOf(valves);
    }

    /** When each valve was opened at the last good pour, in minutes from the first: 5 to 25 between one and the next. */
    static Map<Valve, Integer> times(String site, UUID player) {
        var random = random("hanging_foundry/times", site, player);
        var times = new EnumMap<Valve, Integer>(Valve.class);
        int at = 0;
        for (var valve : order(site, player)) {
            times.put(valve, at);
            at += 5 * (1 + random.nextInt(5));
        }
        return times;
    }

    /**
     * The three logs as this player finds them. They link all four valves, so together they give the whole order, and any two leave a valve out. They are
     * never simply first to second to third to fourth: there is always something to work out.
     */
    public static List<Log> logs(String site, UUID player) {
        var order = order(site, player);
        var times = times(site, player);
        var random = random("hanging_foundry/logs", site, player);
        var pairs = new ArrayList<int[]>();
        for (int a = 0; a < order.size(); a++) for (int b = a + 1; b < order.size(); b++) pairs.add(new int[] {a, b});
        Collections.shuffle(pairs, random);
        for (int i = 0; i < pairs.size(); i++) for (int j = i + 1; j < pairs.size(); j++) for (int k = j + 1; k < pairs.size(); k++) {
            var chosen = List.of(pairs.get(i), pairs.get(j), pairs.get(k));
            if (!linked(chosen) || chosen.stream().allMatch(pair -> pair[1] == pair[0] + 1)) continue;
            var logs = new ArrayList<Log>();
            for (var pair : chosen) {
                Valve early = order.get(pair[0]), late = order.get(pair[1]);
                int minutes = times.get(late) - times.get(early);
                logs.add(random.nextBoolean() ? new Log(late, minutes, true, early) : new Log(early, minutes, false, late));
            }
            return List.copyOf(logs);
        }
        throw new IllegalStateException("No three logs link " + order);
    }

    /** Whether the pairs join all four places to each other. */
    private static boolean linked(List<int[]> pairs) {
        var group = new int[] {0, 1, 2, 3};
        for (var pair : pairs) {
            int from = group[pair[1]], to = group[pair[0]];
            for (int i = 0; i < group.length; i++) if (group[i] == from) group[i] = to;
        }
        return Arrays.stream(group).distinct().count() == 1;
    }

    /** A pour as one player has it: the valves they opened, in order, and the game tick of the first. The metal sets when the time is up. */
    public record Pour(List<Valve> opened, long since) {
        /** Twice what a walk in the longest order takes. */
        public static final int SECONDS = 90;
        private static final String SINCE = "since:";
        public static final Pour NONE = new Pour(List.of(), 0);

        public Pour {
            opened = List.copyOf(opened);
        }

        public boolean running() { return !opened.isEmpty() && !full(); }

        public boolean full() { return opened.size() == Valve.values().length; }

        /** Whole seconds until the metal sets, 0 when it has. */
        public int left(long now) { return (int) Math.max(0, Math.min(SECONDS, SECONDS - Math.floorDiv(now - since, 20L))); }

        public boolean set(long now) { return running() && left(now) == 0; }

        /** Opens a valve; one that is open already stays so. The first one starts the clock. */
        public Pour open(Valve valve, long now) {
            if (opened.contains(valve) || full()) return this;
            var next = new ArrayList<>(opened);
            next.add(valve);
            return new Pour(next, opened.isEmpty() ? now : since);
        }

        public boolean right(List<Valve> order) { return opened.equals(order); }

        /** As it is written into saves: "since:12345", "red", "gold". */
        public List<String> save() {
            var out = new ArrayList<String>();
            if (opened.isEmpty()) return out;
            out.add(SINCE + since);
            for (var valve : opened) out.add(valve.id());
            return out;
        }

        /** Leaves out what makes no sense. Without its clock, a pour counts as long over. */
        public static Pour load(List<String> saved) {
            long since = Long.MIN_VALUE / 2;
            var opened = new ArrayList<Valve>();
            for (var entry : saved) {
                if (entry.matches(SINCE + "\\d{1,18}")) since = Long.parseLong(entry.substring(SINCE.length()));
                else Valve.of(entry).filter(valve -> !opened.contains(valve)).ifPresent(opened::add);
            }
            return opened.isEmpty() ? NONE : new Pour(opened, since);
        }
    }
}
