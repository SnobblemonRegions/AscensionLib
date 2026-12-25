package com.cobbleascend.domain.v1;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/** The Sleeping Colossus (docs/EXPEDITIONS-DESIGN.md): a stone giant that wakes when the picture at its feet is whole. Its goal, its steps and the sliding stones. */
public final class SleepingColossus {
    private SleepingColossus() {}

    public static final String STONES = "stones", PICTURE = "picture";

    public static final Expedition EXPEDITION = new Expedition("sleeping_colossus", "The Sleeping Colossus",
            "Wake the giant. Take the stolen stones back from the relic hunters, and slide the picture at its feet together.",
            "ancient Poke Balls, Protectors, Eviolites and the TMs of stone and earth",
            List.of(
                    new Expedition.Step(STONES, "Take back the picture's stones", Set.of(Finder.BRANNOC.post(), Finder.TAMSIN.post(), Finder.HEDDA.post()), Set.of(), "", List.of(
                            "Three relic hunters carry a stone of the picture each. Walk up to one and battle.",
                            "Brannoc camps in the giant's open hand. From there steps lead up its arm to Tamsin on the shoulder, and over the other shoulder to Hedda, on the hand that rests on its knee.")),
                    new Expedition.Step(PICTURE, "Slide the picture together", Set.of(Expedition.DONE), Set.of(STONES), "", List.of(
                            "The picture lies in the court between the giant's feet. The wall behind it shows it upright.",
                            "Stand on a stone beside the gap and crouch: it slides into the gap. The notes in the court show how the picture has to look.",
                            "Put the top row right first, then the left column. If you are stuck, ask Nesta in the court.")),
                    new Expedition.Step(Expedition.LEAD, "Face Regigigas", Set.of(Expedition.DONE), Set.of(PICTURE), "", List.of(
                            "The seal in the giant's chest is open. Take the stairs beside the court.",
                            "Regigigas guards the giant's heart, and it calls Regirock, Regice and Registeel to its side. Heal your team first.")),
                    new Expedition.Step(Expedition.VAULT, "Open the chest behind the heart", Set.of(Expedition.DONE), Set.of(Expedition.LEAD), "", List.of(
                            "The chest is inside the giant, behind its turning heart.",
                            "Walk round the heart, past where Regigigas stood."))),
            Set.of("eyes", "heel", "back"));

    /** The three who took a stone. The post is also their mark in {@link #STONES}, and written into saves: never rename. */
    public enum Finder {
        BRANNOC("brannoc", "Hunter Brannoc", "at the camp in the giant's open hand", 1),
        TAMSIN("tamsin", "Hunter Tamsin", "on the shoulder above the open hand", 3),
        HEDDA("hedda", "Hunter Hedda", "on the hand on the giant's knee", 5);

        private final String post, title, where;
        private final int stone;

        Finder(String post, String title, String where, int stone) {
            this.post = post;
            this.title = title;
            this.where = where;
            this.stone = stone;
        }

        public String post() { return post; }
        public String title() { return title; }
        public String where() { return where; }
        /** The stone they carry, which is missing from the picture until they are beaten. */
        public int stone() { return stone; }

        /** Whoever a player has not beaten yet, in the order they are met. */
        public static List<Finder> left(Set<String> beaten) { return Arrays.stream(values()).filter(finder -> !beaten.contains(finder.post)).toList(); }
    }

    // ------------------------------------------------------------------ the sliding stones
    /** The picture is {@code SIDE} by {@code SIDE} stones, one of them left out; each is {@code GRAIN} by {@code GRAIN} points. */
    public static final int SIDE = 3, GRAIN = 4, GAP = SIDE * SIDE - 1;
    /** How many moves the shortest way to the picture takes at the start: every player's is as hard. */
    public static final int FAR = 12;
    /** After this many moves Nesta shows the next one to whoever asks. */
    public static final int STUCK = 15;

    /** What a player puts together: '#' is cut deep, 'o' is inlaid, '.' is the bare stone. */
    public enum Picture {
        HELIX("the Helix",
                "...######...",
                ".##......##.",
                ".#..####..#.",
                "#..#....#..#",
                "#.#..oo..#.#",
                "#.#.o..#.#.#",
                "#.#..###.#.#",
                "#..#....#..#",
                ".#..####..##",
                ".##......#..",
                "...#####.##.",
                ".....o.o...o"),
        DOME("the Dome",
                "...######...",
                ".##......##.",
                "#..........#",
                "#..oo..oo..#",
                "#..oo..oo..#",
                "##........##",
                ".##########.",
                "..#..##..#..",
                ".#.#.##.#.#.",
                "#..#.##.#..#",
                "...#....#...",
                "..#..oo..#.."),
        WING("the Wing",
                "o....##....o",
                "##..#oo#..##",
                "#.#.####.#.#",
                "#..######..#",
                ".#..####..#.",
                ".##.#..#.##.",
                "..###oo###..",
                "...#.##.#...",
                "....####....",
                "...##..##...",
                "..#.#..#.#..",
                ".o..o..o..o."),
        GIANT("the Giant",
                "#...####...#",
                "##.######.##",
                "#.##....##.#",
                "..#.oo.oo#..",
                "..##....##..",
                ".##########.",
                "##.#.oo.#.##",
                "#..#o##o#..#",
                "#..#.oo.#..#",
                "#o.######.o#",
                "...##..##...",
                "..###..###..");

        private final String title;
        private final String[] rows;

        Picture(String title, String... rows) {
            this.title = title;
            this.rows = rows;
        }

        public String title() { return title; }

        /** The point this far from the left and from the top of a stone. */
        public char at(int stone, int x, int y) { return rows[stone / SIDE * GRAIN + y].charAt(stone % SIDE * GRAIN + x); }
    }

    /** Which stone lies in each place, from the top left on; {@link #GAP} is the gap. */
    public record Stones(List<Integer> places) {
        public static final Stones WHOLE = new Stones(List.of(0, 1, 2, 3, 4, 5, 6, 7, GAP));

        public Stones {
            places = List.copyOf(places);
            if (places.size() != SIDE * SIDE || Set.copyOf(places).size() != SIDE * SIDE || places.stream().anyMatch(stone -> stone < 0 || stone > GAP)) throw new IllegalArgumentException("Not a picture: " + places);
        }

        public int gap() { return places.indexOf(GAP); }

        public boolean whole() { return places.equals(WHOLE.places); }

        /** Whether the stone in this place lies beside the gap. */
        public boolean slides(int place) { return Math.abs(place / SIDE - gap() / SIDE) + Math.abs(place % SIDE - gap() % SIDE) == 1; }

        /** The stone in this place pushed into the gap. */
        public Stones slide(int place) {
            if (!slides(place)) throw new IllegalArgumentException("Nothing slides from " + place);
            var now = new ArrayList<>(places);
            now.set(gap(), places.get(place));
            now.set(place, GAP);
            return new Stones(now);
        }

        /** How many moves the shortest way to the whole picture takes. */
        public int far() { return Ways.FAR_FROM_WHOLE[Ways.index(places.stream().mapToInt(Integer::intValue).toArray())]; }

        /** The place whose stone brings the picture one move nearer, if it is not whole. */
        public Optional<Integer> next() {
            for (int place = 0; place < places.size(); place++) if (slides(place) && slide(place).far() < far()) return Optional.of(place);
            return Optional.empty();
        }
    }

    /** Which picture somebody is at, how it lies and how often they have pushed a stone. */
    public record Game(Stones stones, int moves) {
        private static final String LIES = "stones:", MOVES = "moves:";

        public Game slide(int place) { return new Game(stones.slide(place), moves + 1); }

        /** As it is written into saves. */
        public List<String> save() {
            var lies = new StringBuilder(LIES);
            stones.places().forEach(lies::append);
            return List.of(lies.toString(), MOVES + moves);
        }

        /** What was saved, or {@code start} if that makes no sense or could never be put right. */
        public static Game load(List<String> saved, Stones start) {
            var stones = start;
            int moves = 0;
            for (var line : saved) {
                if (line.startsWith(LIES)) {
                    try {
                        var read = new Stones(line.substring(LIES.length()).chars().mapToObj(c -> c - '0').toList());
                        if (read.far() >= 0) stones = read;
                    } catch (IllegalArgumentException nonsense) { /* as at the start */ }
                } else if (line.startsWith(MOVES) && line.length() < MOVES.length() + 8 && line.substring(MOVES.length()).matches("\\d+")) moves = Integer.parseInt(line.substring(MOVES.length()));
            }
            return new Game(stones, moves);
        }
    }

    /** How far every way the stones can lie is from the whole picture. Worked out once: there are 362,880, and half of them can never be put right. */
    private static final class Ways {
        private static final int[] FACTORIAL = {40320, 5040, 720, 120, 24, 6, 2, 1, 1};
        static final byte[] FAR_FROM_WHOLE = new byte[362880];
        /** Those that are exactly {@link #FAR} moves away. */
        static final List<Stones> STARTS = new ArrayList<>();

        static {
            Arrays.fill(FAR_FROM_WHOLE, (byte) -1);
            var ring = List.of(new int[] {0, 1, 2, 3, 4, 5, 6, 7, GAP});
            FAR_FROM_WHOLE[index(ring.getFirst())] = 0;
            for (byte far = 1; !ring.isEmpty(); far++) {
                var next = new ArrayList<int[]>();
                for (var lies : ring) {
                    int gap = 0;
                    while (lies[gap] != GAP) gap++;
                    for (int place = 0; place < lies.length; place++) {
                        if (Math.abs(place / SIDE - gap / SIDE) + Math.abs(place % SIDE - gap % SIDE) != 1) continue;
                        var moved = lies.clone();
                        moved[gap] = lies[place];
                        moved[place] = GAP;
                        int index = index(moved);
                        if (FAR_FROM_WHOLE[index] >= 0) continue;
                        FAR_FROM_WHOLE[index] = far;
                        next.add(moved);
                    }
                }
                if (far == FAR) for (var lies : next) STARTS.add(new Stones(Arrays.stream(lies).boxed().toList()));
                ring = next;
            }
        }

        static int index(int[] lies) {
            int index = 0;
            for (int i = 0; i < lies.length; i++) {
                int smaller = 0;
                for (int j = i + 1; j < lies.length; j++) if (lies[j] < lies[i]) smaller++;
                index += smaller * FACTORIAL[i];
            }
            return index;
        }
    }

    public static Picture picture(String site, UUID player) { return Picture.values()[random(site, player, "picture").nextInt(Picture.values().length)]; }

    /** How the hunters left this player's stones. */
    public static Stones start(String site, UUID player) { return Ways.STARTS.get(random(site, player, "start").nextInt(Ways.STARTS.size())); }

    /** The places to push from here, one after the other, until the picture is whole. */
    public static List<Integer> way(Stones from) {
        var out = new ArrayList<Integer>();
        for (var next = from.next(); next.isPresent(); next = from.next()) {
            out.add(next.get());
            from = from.slide(next.get());
        }
        return out;
    }

    private static Random random(String site, UUID player, String what) {
        var seed = UUID.nameUUIDFromBytes(("sleeping_colossus|" + site + "|" + player + "|" + what).getBytes(StandardCharsets.UTF_8));
        return new Random(seed.getMostSignificantBits() ^ seed.getLeastSignificantBits());
    }
}
