package com.cobbleascend.domain.v1;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/** The Midnight Carnival (docs/EXPEDITIONS-DESIGN.md): a fair that only comes to life for whoever wins at it. Its goal, its steps and the Voltorb Flip board. */
public final class MidnightCarnival {
    private MidnightCarnival() {}

    public static final String STALLS = "stalls", BOARD = "board";

    public static final Expedition EXPEDITION = new Expedition("midnight_carnival", "The Midnight Carnival",
            "Win your way into the big top. Beat the three stall keepers, clear the Voltorb Flip board, and face the Ringmaster.",
            "Safari, Sport and Park Balls, Light Balls, Thunder Stones, Loaded Dice and the TMs of sparks and tricks",
            List.of(
                    new Expedition.Step(STALLS, "Win at the three stalls", Set.of(Keeper.BALL.post(), Keeper.DIGLETT.post(), Keeper.KARP.post()), Set.of(), "", List.of(
                            "The stalls line the way from the gate to the great board. Three of them have a keeper; walk up to one and battle.",
                            "Seen from the gate, Milo has the yellow stall and Trixie the blue one, both on the right. Roxy has the green one on the left.")),
                    new Expedition.Step(BOARD, "Clear the Voltorb Flip board", Set.of(Expedition.DONE), Set.of(STALLS), "", List.of(
                            "Stand on a plate to read its row and its column, and crouch to turn it over. Find every 2 and 3, and keep off the Voltorb.",
                            "Look for a row or a column with no Voltorb: all five of its plates are safe. Where points and Voltorb add up to 5, every plate is a 1 or a Voltorb, so leave it alone.",
                            "Every board can be solved without a guess. After a new number, read the rows and columns it is in once more. A Voltorb only costs you the board: a new one is dealt.")),
                    new Expedition.Step(Expedition.LEAD, "Face Ringmaster Barnaby", Set.of(Expedition.DONE), Set.of(BOARD), "", List.of(
                            "The big top is open. It is the red and white tent beside the board.",
                            "The way in faces the board, on the right as you come from the gate. Heal your team first.")),
                    new Expedition.Step(Expedition.VAULT, "Open the grand prize", Set.of(Expedition.DONE), Set.of(Expedition.LEAD), "", List.of(
                            "The grand prize stands in the big top, behind the Ringmaster.",
                            "Walk across the ring to the far side of the tent. The chest stands between two golden Poke Balls."))),
            Set.of("car", "carousel", "coaster"));

    /** The three who keep a stall. The post is also their mark in {@link #STALLS}, and written into saves: never rename. */
    public enum Keeper {
        BALL("ball", "Keeper Milo", "at the yellow stall, first on the right"),
        DIGLETT("diglett", "Keeper Roxy", "at the green stall, first on the left"),
        KARP("karp", "Keeper Trixie", "at the blue stall, second on the right");

        private final String post, title, where;

        Keeper(String post, String title, String where) {
            this.post = post;
            this.title = title;
            this.where = where;
        }

        public String post() { return post; }
        public String title() { return title; }
        /** Seen from the gate. */
        public String where() { return where; }

        /** Whoever a player has not beaten yet, in the order they are met. */
        public static List<Keeper> left(Set<String> beaten) {
            return Arrays.stream(values()).filter(keeper -> !beaten.contains(keeper.post)).toList();
        }
    }

    // ------------------------------------------------------------------ Voltorb Flip
    /** Five rows and five columns of plates. What is under a plate: a Voltorb (0) or a 1, 2 or 3. The numbers below make a board that takes a few minutes. */
    public static final int SIDE = 5, VOLTORB = 0, VOLTORBS = 6, TWOS = 3, THREES = 2;

    /** A plate. Columns run from A on the left, rows from 1 at the front, both seen from the gate. Its name is written into saves. */
    public record Plate(int column, int row) {
        public Plate {
            if (column < 0 || column >= SIDE || row < 0 || row >= SIDE) throw new IllegalArgumentException("No plate " + column + "," + row);
        }

        public String id() { return letter(column).toLowerCase(java.util.Locale.ROOT) + (row + 1); }
        public String title() { return letter(column) + (row + 1); }

        public static Optional<Plate> of(String id) {
            if (id.length() != 2) return Optional.empty();
            int column = id.charAt(0) - 'a', row = id.charAt(1) - '1';
            return column < 0 || column >= SIDE || row < 0 || row >= SIDE ? Optional.empty() : Optional.of(new Plate(column, row));
        }

        private int index() { return row * SIDE + column; }
    }

    public static String letter(int column) { return String.valueOf((char) ('A' + column)); }

    /** What is written beside a row or a column: the points under its plates, and how many of them hide a Voltorb. */
    public record Clue(int points, int voltorbs) {
        @Override public String toString() { return points + (points == 1 ? " point, " : " points, ") + voltorbs + " Voltorb"; }
    }

    public static final class Board {
        private final int[] under;

        private Board(int[] under) { this.under = under; }

        public int at(Plate plate) { return under[plate.index()]; }
        public Clue row(int row) { return clue(line(row, true)); }
        public Clue column(int column) { return clue(line(column, false)); }

        /** Every 2 and 3: the plates that have to be found. */
        public Set<Plate> prizes() {
            var out = new LinkedHashSet<Plate>();
            for (int i = 0; i < under.length; i++) if (under[i] > 1) out.add(new Plate(i % SIDE, i / SIDE));
            return Collections.unmodifiableSet(out);
        }

        public boolean cleared(Collection<Plate> open) { return open.containsAll(prizes()); }

        /** How many of the 2s and 3s are found. */
        public int found(Collection<Plate> open) { return (int) prizes().stream().filter(open::contains).count(); }

        private Clue clue(int[] line) {
            int points = 0, voltorbs = 0;
            for (int index : line) {
                points += under[index];
                if (under[index] == VOLTORB) voltorbs++;
            }
            return new Clue(points, voltorbs);
        }

        /**
         * The plates somebody can turn over who only ever thinks about one row or one column at a time and never takes a risk, in the order they find them; it
         * ends when nothing is certain any more, or every 2 and 3 is found.
         */
        public List<Plate> safely() {
            var can = new int[SIDE * SIDE];                              // what each plate may still be: one bit for each of 0 to 3
            Arrays.fill(can, 0b1111);
            var open = new ArrayList<Plate>();
            boolean further = true;
            while (further && !cleared(open)) {
                further = false;
                for (int i = 0; i < SIDE; i++) further |= narrow(can, line(i, true)) | narrow(can, line(i, false));
                for (int i = 0; i < can.length; i++) {
                    var plate = new Plate(i % SIDE, i / SIDE);
                    if ((can[i] & 1) != 0 || can[i] == 0b0010 || open.contains(plate)) continue;      // a sure 1 is not worth a step
                    open.add(plate);
                    can[i] = 1 << under[i];
                    further = true;
                }
            }
            return List.copyOf(open);
        }

        /** Keeps only what fits this line's clue. True if that ruled anything out. */
        private boolean narrow(int[] can, int[] line) {
            var clue = clue(line);
            var fits = new int[SIDE];
            var tried = new int[SIDE];
            fit(can, line, clue.points(), clue.voltorbs(), 0, tried, fits);
            boolean narrower = false;
            for (int i = 0; i < SIDE; i++) {
                narrower |= can[line[i]] != fits[i];
                can[line[i]] = fits[i];
            }
            return narrower;
        }

        private static void fit(int[] can, int[] line, int points, int voltorbs, int from, int[] tried, int[] fits) {
            if (points < 0 || voltorbs < 0) return;
            if (from == SIDE) {
                if (points == 0 && voltorbs == 0) for (int i = 0; i < SIDE; i++) fits[i] |= 1 << tried[i];
                return;
            }
            for (int value = 0; value <= 3; value++) {
                if ((can[line[from]] >> value & 1) == 0) continue;
                tried[from] = value;
                fit(can, line, points - value, voltorbs - (value == VOLTORB ? 1 : 0), from + 1, tried, fits);
            }
        }

        private static int[] line(int number, boolean row) {
            var out = new int[SIDE];
            for (int i = 0; i < SIDE; i++) out[i] = row ? number * SIDE + i : i * SIDE + number;
            return out;
        }
    }

    /** The board this player is dealt here; {@code number} goes up by one with every Voltorb. Every board can be solved without a guess. */
    public static Board deal(String site, UUID player, int number) {
        var seed = UUID.nameUUIDFromBytes(("midnight_carnival|" + site + "|" + player + "|" + number).getBytes(StandardCharsets.UTF_8));
        var random = new Random(seed.getMostSignificantBits() ^ seed.getLeastSignificantBits());
        var plates = new ArrayList<Integer>(Collections.nCopies(SIDE * SIDE, 1));
        for (int i = 0; i < VOLTORBS + TWOS + THREES; i++) plates.set(i, i < VOLTORBS ? VOLTORB : i < VOLTORBS + TWOS ? 2 : 3);
        while (true) {
            Collections.shuffle(plates, random);
            var board = new Board(plates.stream().mapToInt(Integer::intValue).toArray());
            if (board.cleared(board.safely())) return board;
        }
    }

    /** A player's game: which board they are on, and the plates they have turned over. */
    public record Game(int number, Set<Plate> open) {
        public static final Game NEW = new Game(0, Set.of());
        private static final String NUMBER = "deal:";

        public Game { open = Collections.unmodifiableSet(new LinkedHashSet<>(open)); }

        public Game turn(Plate plate) {
            var now = new LinkedHashSet<>(open);
            now.add(plate);
            return new Game(number, now);
        }

        public Game next() { return new Game(number + 1, Set.of()); }

        /** As it is written into saves. */
        public List<String> save() {
            var out = new ArrayList<String>();
            out.add(NUMBER + number);
            for (var plate : open) out.add(plate.id());
            return out;
        }

        /** Anything that makes no sense is left out. */
        public static Game load(List<String> saved) {
            int number = 0;
            var open = new LinkedHashSet<Plate>();
            for (var line : saved) {
                if (line.matches(NUMBER + "\\d{1,6}")) number = Integer.parseInt(line.substring(NUMBER.length()));
                else Plate.of(line).ifPresent(open::add);
            }
            return new Game(number, open);
        }
    }
}
