package com.ascensionlib.atlas;

import com.ascensionlib.atlas.IslePalettes.Palette;
import com.ascensionlib.atlas.IslePalettes.Tree;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.BarrierBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;

/**
 * Makes the wild isles of a map: ground nobody has seen before, from a kind of terrain, a type's {@link Palette} and a seed. Every isle has the
 * landings of the hand-made ones (a dock eighteen blocks out on each side) and passes the same walk check before it is used: each dock can be
 * reached from the others and back, and there are open places for wild Pokemon. One that fails is made again from the next seed.
 *
 * <p>Touches no world, so it runs off the server thread and can be tested by the thousand.
 */
final class IsleForge {
    /** Kinds of ground. */
    enum Kind {
        MEADOW, GROVE, POND, RIDGE, MESA, RAVINE, SPIRES, HOLLOW, ARCH, RUINS, BOULDERS, TERRACES, TWINS, SHARDS, CAVE, CIRCLE, CASCADE, OUTPOST,
        LOOKOUT, GARDEN, GIANT, MAZE
    }

    /** One block of an isle, from its centre. */
    record Piece(int x, int y, int z, BlockState state) {}

    record Isle(Kind kind, List<Piece> pieces, List<ExpeditionHunt.Spot> spots) {}

    static final int HALF = 32, LOW = -32, TALL = 96;
    private static final int DOCK = AtlasExpedition.DOCK, NONE = Integer.MIN_VALUE, SPOTS = 8, LEAST = 4, TRIES = 14;
    private static final int[][] DOCKS = {{0, -DOCK}, {DOCK, 0}, {0, DOCK}, {-DOCK, 0}};
    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    private final BlockState[] blocks = new BlockState[64 * 64 * TALL];
    private final int[] ground = new int[64 * 64];
    private final boolean[] road = new boolean[64 * 64];
    /** Steps from each column to the nearest road, up to thirteen. */
    private final int[] near = new int[64 * 64];
    private final Palette p;
    private final Random r;
    private final Kind kind;
    private final long seed;
    private double hub;

    private IsleForge(Kind kind, Palette palette, long seed) {
        this.kind = kind;
        this.p = palette;
        this.seed = seed;
        this.r = new Random(seed);
    }

    static Isle forge(Kind kind, Palette palette, long seed) {
        for (int i = 0; i < TRIES; i++) {
            var isle = new IsleForge(kind, palette, seed + i * 7919L).make(i);
            if (isle != null) return isle;
        }
        for (int i = 0; i < 200; i++) {                    // a flat meadow, which hardly ever fails (IsleForgeTest)
            var isle = new IsleForge(Kind.MEADOW, palette, seed + i).make(TRIES);
            if (isle != null) return isle;
        }
        return plain(palette);                             // so unlucky a seed has not been seen; a meadow known to work is still an isle
    }

    /** The same meadow for everyone, in these colours: every palette has one, which IsleForgeTest makes sure of. */
    static Isle plain(Palette palette) {
        for (long seed = 1; seed <= 500; seed++) {
            var isle = new IsleForge(Kind.MEADOW, palette, seed).make(TRIES);
            if (isle != null) return isle;
        }
        throw new IllegalStateException("No plain isle in these colours");
    }

    // ------------------------------------------------------------------------------------------------------------------------- the canvas

    private static int column(int x, int z) { return (z + HALF) * 64 + x + HALF; }

    private static boolean in(int x, int z) { return x >= -28 && x <= 28 && z >= -28 && z <= 28; }

    private BlockState get(int x, int y, int z) {
        return x < -HALF || x >= HALF || z < -HALF || z >= HALF || y < LOW || y >= LOW + TALL ? null : blocks[column(x, z) * TALL + y - LOW];
    }

    private void put(int x, int y, int z, BlockState state) {
        if (in(x, z) && y > -24 && y < LOW + TALL) blocks[column(x, z) * TALL + y - LOW] = state;
    }

    private void fill(int x, int y, int z, BlockState state) { if (get(x, y, z) == null) put(x, y, z, state); }

    private void clear(int x, int y, int z) { put(x, y, z, null); }

    private boolean land(int x, int z) { return in(x, z) && ground[column(x, z)] != NONE; }

    private int h(int x, int z) { return land(x, z) ? ground[column(x, z)] : NONE; }

    private boolean paved(int x, int z) { return in(x, z) && road[column(x, z)]; }

    private boolean roadside(int x, int z, int within) { return !in(x, z) || near[column(x, z)] <= within; }

    private static double hash(long a) {
        a = (a ^ a >>> 33) * 0xff51afd7ed558ccdL;
        a = (a ^ a >>> 33) * 0xc4ceb9fe1a85ec53L;
        return ((a ^ a >>> 33) >>> 11) / (double) (1L << 53);
    }

    /** Smooth noise from 0 to 1. */
    private double noise(double x, double z, int part, double step) {
        double u = x / step + 1000, v = z / step + 1000;
        int i = (int) Math.floor(u), j = (int) Math.floor(v);
        double fx = ease(u - i), fz = ease(v - j);
        long s = seed * 31 + part * 1009L;
        double a = hash(s + i * 73856093L + j * 19349663L), b = hash(s + (i + 1) * 73856093L + j * 19349663L);
        double c = hash(s + i * 73856093L + (j + 1) * 19349663L), d = hash(s + (i + 1) * 73856093L + (j + 1) * 19349663L);
        return (a * (1 - fx) + b * fx) * (1 - fz) + (c * (1 - fx) + d * fx) * fz;
    }

    private static double ease(double t) {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
    }

    // ------------------------------------------------------------------------------------------------------------------------- the making

    private Isle make(int attempt) {
        Arrays.fill(ground, NONE);
        int hubX = r.nextInt(7) - 3, hubZ = r.nextInt(7) - 3;
        hub = switch (kind) {
            case HOLLOW -> -4 - r.nextInt(3);
            case MESA, LOOKOUT -> 3 + r.nextInt(3);
            case TERRACES, RIDGE, CASCADE -> 2 + r.nextInt(3);
            case POND, GARDEN, MAZE, CAVE, SHARDS, RAVINE -> 0;
            default -> attempt >= TRIES ? 0 : r.nextInt(5) - 1;
        };
        roads(hubX, hubZ);
        raise(attempt);
        dress();
        pave();
        steady();
        walls();
        var spots = check();
        if (spots == null) return null;
        var out = new ArrayList<Piece>();
        for (int x = -HALF; x < HALF; x++)
            for (int z = -HALF; z < HALF; z++)
                for (int y = LOW; y < LOW + TALL; y++) {
                    var state = get(x, y, z);
                    if (state != null) out.add(new Piece(x, y, z, state));
                }
        return new Isle(kind, out, spots);
    }

    private void roads(int hubX, int hubZ) {
        boolean circle = kind == Kind.POND || kind == Kind.CIRCLE || kind == Kind.GIANT || kind == Kind.CASCADE;     // the middle is taken
        double round = 9.5 + r.nextInt(2);
        for (var dock : DOCKS) {
            double endX = circle ? dock[0] * round / DOCK : hubX, endZ = circle ? dock[1] * round / DOCK : hubZ;
            double bend = r.nextInt(9) - 4;
            double midX = (dock[0] + endX) / 2 + (dock[0] == 0 ? bend : 0), midZ = (dock[1] + endZ) / 2 + (dock[1] == 0 ? bend : 0);
            for (int s = 0; s <= 80; s++) {
                double t = s / 80.0, u = 1 - t;                                          // a bend, not a corner
                lay(u * u * dock[0] + 2 * u * t * midX + t * t * endX, u * u * dock[1] + 2 * u * t * midZ + t * t * endZ);
            }
        }
        if (circle) for (int a = 0; a < 360; a += 2) lay(round * Math.cos(Math.toRadians(a)), round * Math.sin(Math.toRadians(a)));
        Arrays.fill(near, 13);
        var edge = new ArrayDeque<int[]>();
        for (int x = -28; x <= 28; x++)
            for (int z = -28; z <= 28; z++) if (road[column(x, z)]) {
                near[column(x, z)] = 0;
                edge.add(new int[] {x, z});
            }
        while (!edge.isEmpty()) {
            var at = edge.remove();
            int next = near[column(at[0], at[1])] + 1;
            for (var side : SIDES) {
                int x = at[0] + side[0], z = at[1] + side[1];
                if (in(x, z) && near[column(x, z)] > next) {
                    near[column(x, z)] = next;
                    edge.add(new int[] {x, z});
                }
            }
        }
    }

    private void lay(double x, double z) {
        for (int dx = 0; dx <= 1; dx++)
            for (int dz = 0; dz <= 1; dz++) {
                int cx = (int) Math.floor(x + dx), cz = (int) Math.floor(z + dz);
                if (in(cx, cz)) road[column(cx, cz)] = true;
            }
    }

    /** The lie of the land: an outline, a rise or a dip to the middle that the roads follow, and the kind's own shape away from the roads. */
    private void raise(int attempt) {
        double size = 16.5 + r.nextDouble() * 3.5, turn = r.nextDouble() * Math.PI, squash = 1 + r.nextDouble() * 0.3;
        int lobes = 2 + r.nextInt(4);
        double lobed = r.nextInt(3) == 0 ? 0.16 : 0.05;
        double cliff = 6 + r.nextInt(5), lift = attempt >= TRIES ? 0.6 : 1, way = r.nextDouble() * Math.PI;
        for (int x = -24; x <= 24; x++)
            for (int z = -24; z <= 24; z++) {
                double angle = Math.atan2(z, x), out = Math.hypot(x, z);
                double along = x * Math.cos(turn) + z * Math.sin(turn), across = -x * Math.sin(turn) + z * Math.cos(turn);
                double edge = Math.hypot(along / squash, across * squash) / (size * (1 + lobed * Math.sin(lobes * angle + turn)))
                        + (noise(x, z, 1, 5) - 0.5) * 0.24;
                boolean dock = false;
                for (var d : DOCKS) dock |= Math.hypot(x - d[0], z - d[1]) <= 3.4;
                boolean here = edge <= 1;
                if (kind == Kind.TWINS) here &= Math.abs(across) > 3.5 || Math.abs(along) < 3;
                if (kind == Kind.SHARDS) here &= noise(x, z, 7, 6) > 0.52;
                int beside = near[column(x, z)];
                if (!here && !dock && beside > 1) continue;
                double rise = hub * ease(1 - out / 15.5), u = x * Math.cos(way) + z * Math.sin(way), v = z * Math.cos(way) - x * Math.sin(way);
                double wild = lift * switch (kind) {
                    case MEADOW -> noise(x, z, 2, 9) * 4 - 1;
                    case GROVE, GIANT, BOULDERS -> noise(x, z, 2, 7) * 3.5 - 0.5;
                    case RIDGE -> 15 * Math.pow(Math.max(0, 1 - Math.abs(u) / 7.5), 1.3) * (0.6 + 0.6 * noise(x, z, 3, 5));
                    case MESA -> noise(x, z, 3, 9) > 0.48 ? cliff : noise(x, z, 3, 9) > 0.36 ? cliff * 0.5 : 0;
                    case TERRACES -> Math.floor(Math.max(0, u / 4.5)) * 2.6;
                    case HOLLOW -> ease((out - 9) / 7) * 5;
                    case CAVE -> 13 * ease(1.25 - out / 11) * (0.8 + 0.4 * noise(x, z, 3, 5));
                    case CASCADE -> out < 8 ? 0 : noise(x, z, 2, 8) * 3;
                    case SPIRES, ARCH, RUINS -> noise(x, z, 2, 8) * 3 - 0.5;
                    default -> noise(x, z, 2, 9) * 2;
                };
                double hold = kind == Kind.CAVE || kind == Kind.MESA && beside > 3 ? 1 : Math.max(0, Math.min(1, (beside - 1.5) / 4));
                double level = dock ? 0 : rise + wild * hold * ease((21 - out) / 5);
                if (kind == Kind.RAVINE && !dock && out < 21) {
                    double cut = Math.abs(u + 2.5 * Math.sin(v / 5));
                    if (cut < 3.2) level = Math.min(level, -7 + cut * 0.8);
                }
                int top = (int) Math.round(level);
                ground[column(x, z)] = top;
                double thick = 1 - Math.min(1, edge * edge);
                int foot = Math.max(-23, Math.min(top - 2, Math.min(0, top) - 2 - (int) (13 * thick * (0.6 + 0.8 * noise(x, z, 4, 4)))));
                for (int y = foot; y <= top; y++)
                    put(x, y, z, y == top ? pick(p.top(), noise(x, z, 5, 4)) : y >= top - 2 ? p.soil() : pick(p.rocks(), noise(x + y, z - y, 6, 3)));
            }
    }

    private static BlockState pick(List<BlockState> from, double at) { return from.get(Math.max(0, Math.min(from.size() - 1, (int) (at * from.size())))); }

    private BlockState any(List<BlockState> from) { return from.get(r.nextInt(from.size())); }

    /** A free column at least {@code clear} from a road and {@code apart} from every one taken, or null. */
    private int[] site(int clear, double within, double apart, List<int[]> taken) {
        for (int i = 0; i < 60; i++) {
            int x = r.nextInt(41) - 20, z = r.nextInt(41) - 20;
            if (!land(x, z) || Math.hypot(x, z) > within || near[column(x, z)] <= clear) continue;
            boolean free = true;
            for (var d : DOCKS) free &= Math.hypot(x - d[0], z - d[1]) > 5.5;
            for (var t : taken) free &= Math.hypot(x - t[0], z - t[1]) >= apart;
            if (!free) continue;
            taken.add(new int[] {x, z});
            return new int[] {x, z};
        }
        return null;
    }

    private void dress() {
        var taken = new ArrayList<int[]>();
        int few = 2 + r.nextInt(3);
        switch (kind) {
            case MEADOW -> {
                trees(few, 3, taken);
                rocks(2, taken);
                lamps(2, taken);
            }
            case GROVE -> {
                trees(13 + r.nextInt(6), 1, taken);
                lamps(3, taken);
            }
            case POND -> {
                pool(6 + r.nextInt(2), 4);
                if (r.nextBoolean()) islet();
                trees(5, 2, taken);
                lamps(2, taken);
            }
            case RIDGE -> {
                rocks(5, taken);
                trees(few, 2, taken);
                lamps(2, taken);
            }
            case MESA -> {
                strata();
                trees(5, 2, taken);
                lamps(2, taken);
            }
            case RAVINE -> {
                for (int x = -24; x <= 24; x++)
                    for (int z = -24; z <= 24; z++)
                        if (land(x, z) && h(x, z) < -4 && noise(x, z, 9, 3) > 0.7) put(x, h(x, z), z, p.glow());
                trees(6, 2, taken);
                lamps(3, taken);
            }
            case SPIRES -> {
                int count = 7 + r.nextInt(5);
                for (int i = 0; i < count; i++) {
                    var at = site(3, 17, 5, taken);
                    if (at != null) spire(at[0], at[1], 7 + r.nextInt(13), 1.6 + r.nextDouble() * 1.4, p.spires());
                }
            }
            case HOLLOW -> {
                for (int i = 0; i < 6; i++) {
                    double a = Math.PI * 2 * i / 6 + r.nextDouble() * 0.4;
                    int x = (int) Math.round(15 * Math.cos(a)), z = (int) Math.round(15 * Math.sin(a));
                    if (land(x, z) && !roadside(x, z, 3)) spire(x, z, 5 + r.nextInt(4), 1.8, p.spires());
                }
                trees(5, 2, taken);
                lamps(3, taken);
            }
            case ARCH -> {
                arch();
                trees(few, 3, taken);
                rocks(3, taken);
            }
            case RUINS -> {
                ruins();
                trees(few, 2, taken);
            }
            case BOULDERS -> {
                rocks(11 + r.nextInt(5), taken);
                lamps(2, taken);
            }
            case TERRACES -> {
                beds(3);
                trees(4, 2, taken);
                lamps(3, taken);
            }
            case TWINS, SHARDS -> {
                trees(few + 2, 1, taken);
                rocks(3, taken);
                lamps(2, taken);
            }
            case CAVE -> {
                hall();
                trees(3, 3, taken);
            }
            case CIRCLE -> circle();
            case CASCADE -> {
                cascade();
                trees(4, 2, taken);
            }
            case OUTPOST -> {
                outpost(taken);
                trees(few, 2, taken);
            }
            case LOOKOUT -> {
                tower(taken);
                trees(few, 2, taken);
                rocks(2, taken);
            }
            case GARDEN -> {
                beds(2);
                lamps(5, taken);
                trees(3, 2, taken);
            }
            case GIANT -> {
                giant();
                lamps(3, taken);
            }
            case MAZE -> {
                maze();
                lamps(3, taken);
            }
        }
        plants(kind == Kind.GARDEN || kind == Kind.MEADOW ? 130 : 70);
    }

    // ------------------------------------------------------------------------------------------------------------------ things to put on it

    private void ball(int x, int y, int z, double rx, double ry, List<BlockState> of, double holes, boolean over) {
        for (int dx = (int) -rx - 1; dx <= rx + 1; dx++)
            for (int dy = (int) -ry - 1; dy <= ry + 1; dy++)
                for (int dz = (int) -rx - 1; dz <= rx + 1; dz++) {
                    if (dx * dx / (rx * rx) + dy * dy / (ry * ry) + dz * dz / (rx * rx) > 1 || r.nextDouble() < holes) continue;
                    if (over) put(x + dx, y + dy, z + dz, any(of));
                    else fill(x + dx, y + dy, z + dz, any(of));
                }
    }

    private void trees(int count, int clear, List<int[]> taken) {
        if (p.trees().isEmpty()) {
            for (int i = 0; i < count / 2 + 1; i++) {
                var at = site(clear + 1, 18, 5, taken);
                if (at != null) spire(at[0], at[1], 4 + r.nextInt(5), 1.4, p.spires());
            }
            return;
        }
        for (int i = 0; i < count; i++) {
            var at = site(clear, 18, 4, taken);
            if (at != null) tree(at[0], at[1], p.trees().get(r.nextInt(p.trees().size())));
        }
    }

    private void trunk(int x, int y, int z, int high, BlockState log) { for (int k = 1; k <= high; k++) put(x, y + k, z, log); }

    private void tree(int x, int z, Tree tree) {
        int y = h(x, z);
        var log = tree.log();
        var leaf = tree.leaf();
        switch (tree.form()) {
            case "tall" -> {
                int high = 9 + r.nextInt(6);
                trunk(x, y, z, high, log);
                for (int k = 3; k <= high + 1; k++) leafRing(x, y + k, z, Math.min(3.4, (high + 2 - k) * 0.42) * (k % 2 == 0 ? 0.65 : 1), leaf);
                fill(x, y + high + 1, z, leaf);
                fill(x, y + high + 2, z, leaf);
            }
            case "cap" -> {
                int high = 4 + r.nextInt(5), wide = 2 + r.nextInt(2);
                trunk(x, y, z, high, log);
                leafRing(x, y + high + 1, z, wide + 0.4, leaf);
                for (int dx = -wide - 1; dx <= wide + 1; dx++)
                    for (int dz = -wide - 1; dz <= wide + 1; dz++) {
                        double d = Math.hypot(dx, dz);
                        if (d > wide + 0.4 && d <= wide + 1.4) fill(x + dx, y + high, z + dz, leaf);
                    }
                if (r.nextInt(3) == 0) put(x, y + high, z, p.glow());
            }
            case "bare" -> {
                int high = 5 + r.nextInt(5);
                trunk(x, y, z, high, log);
                for (int b = 0; b < 3; b++) {
                    var side = SIDES[r.nextInt(4)];
                    int at = y + high - 1 - b, reach = 1 + r.nextInt(3);
                    for (int k = 1; k <= reach; k++)
                        fill(x + side[0] * k, at + k / 2, z + side[1] * k, turned(log, side[0] != 0 ? Direction.Axis.X : Direction.Axis.Z));
                }
            }
            case "palm" -> {
                int high = 6 + r.nextInt(4);
                trunk(x, y, z, high, log);
                for (var side : SIDES) for (int k = 0; k <= 3; k++) fill(x + side[0] * k, y + high + (k == 3 ? 0 : 1), z + side[1] * k, leaf);
                for (int dx : new int[] {-1, 1}) for (int dz : new int[] {-1, 1}) for (int k = 1; k <= 2; k++) fill(x + dx * k, y + high + 1, z + dz * k, leaf);
            }
            case "spike" -> spire(x, z, 5 + r.nextInt(6), 1.3, List.of(log, leaf));
            default -> {
                int high = 4 + r.nextInt(4);
                trunk(x, y, z, high, log);
                double wide = 2.2 + r.nextDouble() * 1.3;
                ball(x, y + high + 1, z, wide, wide * 0.8, List.of(leaf), 0.08, false);
            }
        }
    }

    private static BlockState turned(BlockState log, Direction.Axis axis) {
        return log.hasProperty(RotatedPillarBlock.AXIS) ? log.setValue(RotatedPillarBlock.AXIS, axis) : log;
    }

    private void leafRing(int x, int y, int z, double wide, BlockState leaf) {
        for (int dx = (int) -wide - 1; dx <= wide + 1; dx++)
            for (int dz = (int) -wide - 1; dz <= wide + 1; dz++) if (Math.hypot(dx, dz) <= wide) fill(x + dx, y, z + dz, leaf);
    }

    /** A needle of rock or crystal, leaning a little. */
    private void spire(int x, int z, int high, double wide, List<BlockState> of) {
        double lx = (r.nextDouble() - 0.5) * 0.3, lz = (r.nextDouble() - 0.5) * 0.3;
        int y = h(x, z);
        for (int k = -1; k <= high; k++) {
            double here = wide * (1 - (double) k / (high + 1)) + 0.35;
            int cx = (int) Math.round(x + lx * k), cz = (int) Math.round(z + lz * k);
            for (int dx = -3; dx <= 3; dx++)
                for (int dz = -3; dz <= 3; dz++)
                    if (Math.hypot(dx, dz) <= here && !roadside(cx + dx, cz + dz, k < 5 ? 1 : 0))
                        put(cx + dx, y + k, cz + dz, pick(of, noise(cx + dx + k, cz + dz - k, 11, 3)));
        }
    }

    private void rocks(int count, List<int[]> taken) {
        for (int i = 0; i < count; i++) {
            double size = 1.2 + r.nextDouble() * 2.2;
            var at = site((int) size + 2, 18, size * 2 + 1, taken);
            if (at != null) ball(at[0], h(at[0], at[1]) + (int) (size * 0.4), at[1], size, size * (0.7 + r.nextDouble() * 0.5), p.rocks(), 0.03, true);
        }
    }

    /** A post with a light on it, beside a road. */
    private void lamps(int count, List<int[]> taken) {
        for (int i = 0; i < 160 && count > 0; i++) {
            int x = r.nextInt(33) - 16, z = r.nextInt(33) - 16;
            if (!land(x, z) || near[column(x, z)] < 2 || near[column(x, z)] > 3 || get(x, h(x, z) + 1, z) != null) continue;
            boolean free = true;
            for (var t : taken) free &= Math.hypot(x - t[0], z - t[1]) >= 4;
            for (var d : DOCKS) free &= Math.hypot(x - d[0], z - d[1]) > 4;
            if (!free) continue;
            int y = h(x, z);
            for (int k = 1; k <= 2; k++) put(x, y + k, z, p.post());
            put(x, y + 3, z, p.light());
            taken.add(new int[] {x, z});
            count--;
        }
    }

    /** A pool in the middle, level with the lowest ground round it. */
    private void pool(int wide, int deep) {
        int level = 40;
        for (int x = -wide; x <= wide; x++)
            for (int z = -wide; z <= wide; z++) if (Math.hypot(x, z) <= wide && land(x, z)) level = Math.min(level, h(x, z));
        for (int x = -wide - 2; x <= wide + 2; x++)
            for (int z = -wide - 2; z <= wide + 2; z++) {
                double d = Math.hypot(x, z) + (noise(x, z, 12, 3) - 0.5) * 2.4;
                if (!land(x, z) || road[column(x, z)] || d > wide) continue;
                int down = Math.max(1, (int) Math.round(deep * (1 - d * d / ((wide + 1.0) * (wide + 1)))));
                for (int y = level + 1; y <= Math.max(level, h(x, z)) + 4; y++) clear(x, y, z);
                for (int k = 0; k < down; k++) put(x, level - k, z, p.liquid());
                put(x, level - down, z, p.bed());
                put(x, level - down - 1, z, p.soil());
                ground[column(x, z)] = level;
            }
    }

    private void islet() {
        if (!land(0, 0)) return;
        int level = h(0, 0) + 1;
        for (int x = -2; x <= 2; x++)
            for (int z = -2; z <= 2; z++)
                if (Math.hypot(x, z) <= 2.3) for (int y = level - 5; y <= level; y++) put(x, y, z, y == level ? p.top().get(0) : p.soil());
        ground[column(0, 0)] = level;
        if (!p.trees().isEmpty() && !p.trees().get(0).form().equals("spike")) tree(0, 0, p.trees().get(0));
        else put(0, level + 1, 0, p.glow());
    }

    /** Bands of colour down the cliffs. */
    private void strata() {
        for (int x = -24; x <= 24; x++)
            for (int z = -24; z <= 24; z++) {
                if (!land(x, z)) continue;
                for (int y = -6; y < h(x, z); y++)
                    if (get(x, y, z) != null) put(x, y, z, p.spires().get(Math.floorMod((y + (int) (noise(x, z, 13, 9) * 3)) / 2, p.spires().size())));
            }
    }

    private void arch() {
        boolean alongX = r.nextBoolean();
        int off = r.nextInt(5) - 2;
        double half = 8 + r.nextInt(4), high = 9 + r.nextInt(5);
        int foot = 0;
        for (int a = 0; a <= 180; a += 3) {
            double t = Math.toRadians(a), wide = 1.6 + 1.6 * Math.abs(Math.cos(t));
            int u = (int) Math.round(half * Math.cos(t)), y = foot + (int) Math.round(high * Math.sin(t));
            for (int du = -3; du <= 3; du++)
                for (int dv = -3; dv <= 3; dv++)
                    for (int dy = -2; dy <= 2; dy++) {
                        if (Math.sqrt(du * du + dv * dv + dy * dy) > wide) continue;
                        int x = alongX ? u + du : off + dv, z = alongX ? off + dv : u + du;
                        if (!land(x, z) || y + dy <= h(x, z) || roadside(x, z, 1) && y + dy < h(x, z) + 6) continue;
                        put(x, y + dy, z, pick(p.spires(), noise(x + y, z + dy, 14, 3)));
                    }
        }
        put(alongX ? 0 : off, (int) high - 2, alongX ? off : 0, p.glow());
    }

    /** What is left of a hall: a floor, broken walls, and a row of pillars. */
    private void ruins() {
        int west = -9 - r.nextInt(3), east = 8 + r.nextInt(3), north = -9 - r.nextInt(3), south = 8 + r.nextInt(3);
        for (int x = west; x <= east; x++)
            for (int z = north; z <= south; z++) {
                if (!land(x, z)) continue;
                int y = h(x, z);
                if (noise(x, z, 15, 4) > 0.4 && !road[column(x, z)]) put(x, y, z, any(p.walls()));
                boolean wall = x == west || x == east || z == north || z == south;
                if (wall && !roadside(x, z, 2)) {
                    int high = (int) (noise(x, z, 16, 4) * 8) - 1;
                    for (int k = 1; k <= high; k++) put(x, y + k, z, any(p.walls()));
                } else if (Math.floorMod(x - west, 5) == 2 && Math.floorMod(z - north, 5) == 2 && !roadside(x, z, 2)) {
                    int high = 2 + r.nextInt(6);
                    trunk(x, y, z, high, p.pillar());
                    if (high > 5) put(x, y + high + 1, z, p.light());
                }
            }
    }

    /** Standing stones, evenly set, and something bright in the middle of them. */
    private void circle() {
        int stones = 7 + r.nextInt(4);
        for (int i = 0; i < stones; i++) {
            double a = Math.PI * 2 * i / stones;
            int x = (int) Math.round(6.4 * Math.cos(a)), z = (int) Math.round(6.4 * Math.sin(a));
            if (!land(x, z) || road[column(x, z)]) continue;
            int high = 3 + r.nextInt(4), y = h(x, z);
            for (int k = 1; k <= high; k++) put(x, y + k, z, any(p.walls()));
            if (i % 2 == 0) put(x, y + high + 1, z, p.accent());
        }
        if (land(0, 0)) {
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) if (land(x, z)) put(x, h(x, z), z, p.accent());
            put(0, h(0, 0) + 1, 0, p.pillar());
            put(0, h(0, 0) + 2, 0, p.glow());
        }
        for (int i = 0; i < 5; i++) {
            double a = r.nextDouble() * Math.PI * 2;
            int x = (int) Math.round(15 * Math.cos(a)), z = (int) Math.round(15 * Math.sin(a));
            if (land(x, z) && !roadside(x, z, 3)) spire(x, z, 3 + r.nextInt(4), 1.2, p.spires());
        }
    }

    /** Pools one above another in a stone basin, each held in by its own rim. */
    private void cascade() {
        int base = 40;
        for (int x = -7; x <= 7; x++) for (int z = -7; z <= 7; z++) if (Math.hypot(x, z) <= 7.3 && land(x, z)) base = Math.min(base, h(x, z));
        if (base == 40) return;
        for (int step = 0; step < 3; step++) {
            double wide = 7.3 - step * 2;
            int level = base + 2 + step * 2;
            for (int x = -7; x <= 7; x++)
                for (int z = -7; z <= 7; z++) {
                    double d = Math.hypot(x, z);
                    if (d > wide || !land(x, z) || road[column(x, z)]) continue;
                    for (int y = level - 1; y <= level; y++) put(x, y, z, pick(p.rocks(), noise(x + y, z, 17, 3)));
                    for (int y = base; y < level - 1; y++) fill(x, y, z, p.rocks().get(0));
                    put(x, level, z, d > wide - 1.4 ? any(p.walls()) : p.liquid());
                    if (d <= wide - 1.4) put(x, level - 1, z, p.bed());
                }
        }
        put(0, base + 6, 0, p.pillar());
        put(0, base + 7, 0, p.pillar());
        put(0, base + 8, 0, p.glow());
    }

    private void outpost(List<int[]> taken) {
        for (int i = 0; i < 3; i++) {
            var at = site(4, 15, 9, taken);
            if (at == null) continue;
            int x0 = at[0], z0 = at[1], y = h(x0, z0);
            boolean alongX = r.nextBoolean();
            var cloth = any(p.cloth());
            for (int u = -2; u <= 2; u++)
                for (int v = -2; v <= 2; v++) {
                    int x = alongX ? x0 + u : x0 + v, z = alongX ? z0 + v : z0 + u;
                    if (!land(x, z)) continue;
                    for (int f = h(x, z) + 1; f <= y; f++) put(x, f, z, p.soil());
                    if (h(x, z) != y) put(x, y, z, p.top().get(0));
                    for (int k = 1; k <= 4; k++) clear(x, y + k, z);
                    put(x, y + 3 - Math.abs(v), z, cloth);
                }
        }
        for (int i = 0; i < 6; i++) {
            var at = site(2, 14, 2, taken);
            if (at != null) trunk(at[0], h(at[0], at[1]), at[1], 1 + r.nextInt(2), p.accent());
        }
        lamps(3, taken);
    }

    /** A square tower, lit at the top. */
    private void tower(List<int[]> taken) {
        var at = site(5, 12, 7, taken);
        if (at == null) return;
        int x0 = at[0], z0 = at[1], y = h(x0, z0), high = 11 + r.nextInt(6);
        for (int x = x0 - 2; x <= x0 + 2; x++)
            for (int z = z0 - 2; z <= z0 + 2; z++) {
                for (int f = land(x, z) ? Math.min(h(x, z), y) - 1 : y - 3; f <= y; f++) put(x, f, z, any(p.walls()));
                boolean edge = Math.abs(x - x0) == 2 || Math.abs(z - z0) == 2, corner = Math.abs(x - x0) == 2 && Math.abs(z - z0) == 2;
                for (int k = 1; k <= high; k++) {
                    if (edge && (corner || Math.floorMod(k, 5) < 3)) put(x, y + k, z, any(p.walls()));
                    else clear(x, y + k, z);
                }
                put(x, y + high + 1, z, any(p.walls()));
                if (edge && (corner || (x + z & 1) == 0)) put(x, y + high + 2, z, corner ? p.pillar() : any(p.walls()));
                if (corner) put(x, y + high + 3, z, p.light());
            }
        put(x0, y + high + 2, z0, p.glow());
    }

    /** Rows of planting between the roads. */
    private void beds(int gap) {
        for (int x = -16; x <= 16; x++)
            for (int z = -16; z <= 16; z++) {
                if (!land(x, z) || roadside(x, z, 2) || Math.hypot(x, z) > 16) continue;
                int row = Math.floorMod(x, gap + 3), y = h(x, z);
                if (row > gap || Math.floorMod(z, 9) == 0) continue;
                if (row == 0 || row == gap) {
                    if ((z & 3) == 0) put(x, y + 1, z, p.post());
                } else if (!p.plants().isEmpty()) fill(x, y + 1, z, p.plants().get(Math.floorMod(x / 3 + z / 4, p.plants().size())));
            }
    }

    /** One great tree, mushroom or crystal, whichever the type grows. */
    private void giant() {
        if (!land(0, 0)) return;
        int high = 20 + r.nextInt(9), y = h(0, 0);
        if (p.trees().isEmpty() || p.trees().get(0).form().equals("spike")) {
            for (int k = -2; k <= high; k++) {
                double wide = 4.2 * (1 - (double) k / (high + 2)) + 0.4;
                for (int x = -5; x <= 5; x++)
                    for (int z = -5; z <= 5; z++) if (Math.hypot(x, z) <= wide) put(x, y + k, z, pick(p.spires(), noise(x + k, z - k, 18, 4)));
            }
            return;
        }
        var tree = p.trees().get(0);
        for (int k = -2; k <= high; k++) {
            double wide = 2.9 - k * 0.05;
            for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) if (Math.hypot(x, z) <= wide) put(x, y + k, z, tree.log());
        }
        for (int a = 0; a < 360; a += 52) {
            double t = Math.toRadians(a);
            for (int k = 2; k <= 6; k++) put((int) Math.round(k * Math.cos(t)), y + Math.max(1, 4 - k), (int) Math.round(k * Math.sin(t)), tree.log());
        }
        if (tree.form().equals("bare")) {
            for (int a = 0; a < 360; a += 50) {
                double t = Math.toRadians(a + r.nextInt(20));
                for (int k = 1; k <= 9; k++) put((int) Math.round(k * Math.cos(t)), y + high - 7 + k, (int) Math.round(k * Math.sin(t)), tree.log());
            }
        } else if (tree.form().equals("cap")) {
            for (int k = 0; k < 4; k++) leafRing(0, y + high + k, 0, 11 - k * k * 0.9, tree.leaf());
        } else {
            for (int i = 0; i < 5; i++) {
                double t = Math.PI * 2 * i / 5;
                for (int k = 1; k <= 7; k++) put((int) Math.round(k * Math.cos(t)), y + high - 6 + k / 2, (int) Math.round(k * Math.sin(t)), tree.log());
                ball((int) Math.round(7 * Math.cos(t)), y + high - 1, (int) Math.round(7 * Math.sin(t)), 5.5, 3.5, List.of(tree.leaf()), 0.1, false);
            }
            ball(0, y + high + 3, 0, 7.5, 4.5, List.of(tree.leaf()), 0.08, false);
        }
        for (int i = 0; i < 4; i++) {
            double t = Math.PI * 2 * i / 4 + 0.4;
            put((int) Math.round(3 * Math.cos(t)), y + 5 + i * 3, (int) Math.round(3 * Math.sin(t)), p.glow());
        }
    }

    /** Low walls with gaps in them: ways through everywhere, no way straight. */
    private void maze() {
        var wall = p.trees().isEmpty() || !(p.trees().get(0).leaf().getBlock() instanceof LeavesBlock) ? p.walls().get(0) : p.trees().get(0).leaf();
        for (int x = -16; x <= 16; x++)
            for (int z = -16; z <= 16; z++) {
                if (!land(x, z) || roadside(x, z, 1) || Math.hypot(x, z) > 16.5) continue;
                boolean lineX = Math.floorMod(x, 5) == 0, lineZ = Math.floorMod(z, 5) == 0;
                if (!lineX && !lineZ) continue;
                if (!(lineX && lineZ) && hash(seed + (lineX ? x * 131L + Math.floorDiv(z, 5) : z * 137L + Math.floorDiv(x, 5) + 9999)) < 0.45) continue;
                int y = h(x, z);
                for (int k = 1; k <= 3; k++) fill(x, y + k, z, wall);
                if (lineX && lineZ && (x + z) % 2 == 0) fill(x, y + 4, z, p.light());
            }
    }

    /** The inside of the hill: the roads run through it, meet in a hall, and lights are set in the roof. */
    private void hall() {
        for (int x = -24; x <= 24; x++)
            for (int z = -24; z <= 24; z++) {
                if (!land(x, z)) continue;
                double d = Math.hypot(x, z);
                int high = road[column(x, z)] ? 4 : near[column(x, z)] <= 1 ? 3 : 0, top = h(x, z);
                if (d < 7) high = Math.max(high, (int) (3 + 4 * Math.sqrt(1 - d * d / 49)));
                if (high == 0 || top <= 0) continue;
                for (int y = 1; y <= high; y++) clear(x, y, z);
                put(x, 0, z, p.top().get(0));
                if (top <= high + 1) for (int y = high + 1; y <= top; y++) clear(x, y, z);
                else if (Math.floorMod(x * 7 + z * 13, 23) == 0) put(x, high + 1, z, p.glow());
                ground[column(x, z)] = 0;
            }
    }

    private void plants(int count) {
        if (p.plants().isEmpty()) return;
        for (int i = 0; i < count * 6 && count > 0; i++) {
            int x = r.nextInt(39) - 19, z = r.nextInt(39) - 19;
            if (!land(x, z) || road[column(x, z)]) continue;
            int y = h(x, z);
            if (!p.top().contains(get(x, y, z)) || get(x, y + 1, z) != null) continue;
            put(x, y + 1, z, any(p.plants()));
            count--;
        }
    }

    // --------------------------------------------------------------------------------------------------------------------------- finishing

    /** The roads, laid last so that nothing stands in them; planks over water or a drop. */
    private void pave() {
        for (int x = -24; x <= 24; x++)
            for (int z = -24; z <= 24; z++) {
                if (!road[column(x, z)] || !land(x, z)) continue;
                int y = h(x, z);
                boolean over = kind == Kind.RAVINE && y < 0;
                if (over) ground[column(x, z)] = y = 0;                                  // carried over the cut
                boolean wet = get(x, y, z) != null && get(x, y, z).getBlock() instanceof LiquidBlock;
                put(x, y, z, over || wet ? p.planks() : p.path());
                for (int k = 1; k <= 4; k++) clear(x, y + k, z);
            }
        for (var d : DOCKS)
            for (int x = d[0] - 3; x <= d[0] + 3; x++)
                for (int z = d[1] - 3; z <= d[1] + 3; z++) if (Math.hypot(x - d[0], z - d[1]) <= 3.3) for (int k = 1; k <= 5; k++) clear(x, k, z);
    }

    /** Nothing that pours out once the world has it: liquid is held in on every side, and a plant stands on ground that is still there. */
    private void steady() {
        for (int x = -28; x <= 28; x++)
            for (int z = -28; z <= 28; z++)
                for (int y = -23; y < LOW + TALL - 1; y++) {
                    var here = get(x, y, z);
                    if (here == null) continue;
                    if (here.getBlock() instanceof LiquidBlock) {
                        if (loose(get(x, y - 1, z))) put(x, y - 1, z, p.bed());
                        for (var side : SIDES) if (loose(get(x + side[0], y, z + side[1]))) put(x + side[0], y, z + side[1], p.rocks().get(0));
                    } else if (p.plants().contains(here) && !p.top().contains(get(x, y - 1, z))) clear(x, y, z);
                }
    }

    private boolean loose(BlockState state) { return state == null || p.plants().contains(state); }

    /** The unseen fence round the isle; a bridge opens it where it lands. */
    private void walls() {
        var fence = Blocks.BARRIER.defaultBlockState();
        for (int x = -27; x <= 27; x++)
            for (int z = -27; z <= 27; z++) {
                if (land(x, z)) continue;
                int most = NONE;
                for (var side : SIDES) most = Math.max(most, h(x + side[0], z + side[1]));
                if (most == NONE) continue;
                for (int y = Math.max(-22, Math.min(0, most) - 6); y <= Math.max(most, 0) + 5; y++) fill(x, y, z, fence);
            }
    }

    // ---------------------------------------------------------------------------------------------------------------------------- the walk

    /** The places for wild Pokemon, or null when the isle cannot be walked. Heights are counted in half blocks. */
    private List<ExpeditionHunt.Spot> check() {
        var floors = new int[64 * 64][];
        var found = new int[24];
        for (int x = -28; x <= 28; x++)
            for (int z = -28; z <= 28; z++) {
                int count = 0;
                for (int y = -22; y < LOW + TALL - 4 && count < found.length; y++) {
                    var state = get(x, y, z);
                    if (state == null || !stands(state) || blocks(get(x, y + 1, z)) || blocks(get(x, y + 2, z))) continue;
                    found[count++] = state.getBlock() instanceof SlabBlock && state.getValue(SlabBlock.TYPE) == SlabType.BOTTOM ? y * 2 + 1 : y * 2 + 2;
                }
                floors[column(x, z)] = Arrays.copyOf(found, count);
            }
        var there = walk(floors, false);
        var home = walk(floors, true);
        for (var dock : DOCKS) if (!there.contains(key(dock[0], 2, dock[1])) || !home.contains(key(dock[0], 2, dock[1]))) return null;
        there.retainAll(home);
        return spots(there);
    }

    private static long key(int x, int h, int z) { return (long) (x + 64) << 40 | (long) (z + 64) << 20 | h + 256; }

    /** Ground as wide as its block and about as high: a path and mud are, a fence or a lantern is not. */
    private static boolean stands(BlockState state) {
        if (state.getBlock() instanceof BarrierBlock) return false;
        if (state.getBlock() instanceof SlabBlock) return true;
        var shape = state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        return !shape.isEmpty() && shape.max(Direction.Axis.Y) >= 0.85 && shape.max(Direction.Axis.Y) <= 1 && shape.min(Direction.Axis.X) <= 0
                && shape.max(Direction.Axis.X) >= 1 && shape.min(Direction.Axis.Z) <= 0 && shape.max(Direction.Axis.Z) >= 1;
    }

    private static boolean blocks(BlockState state) { return state != null && (state.blocksMotion() || state.getBlock() instanceof BarrierBlock); }

    private static Set<Long> walk(int[][] floors, boolean back) {
        var seen = new HashSet<Long>(4096);
        var edge = new ArrayDeque<int[]>();
        seen.add(key(DOCKS[0][0], 2, DOCKS[0][1]));
        edge.add(new int[] {DOCKS[0][0], 2, DOCKS[0][1]});
        while (!edge.isEmpty()) {
            var at = edge.remove();
            for (var side : SIDES) {
                int x = at[0] + side[0], z = at[2] + side[1];
                if (!in(x, z)) continue;
                for (int h : floors[column(x, z)]) {
                    int rise = back ? at[1] - h : h - at[1];
                    if (rise >= -6 && rise <= 2 && seen.add(key(x, h, z))) edge.add(new int[] {x, h, z});
                }
            }
        }
        return seen;
    }

    /** Open level ground, walked to and back, clear of the docks and spread well apart. */
    private List<ExpeditionHunt.Spot> spots(Set<Long> reach) {
        var free = new ArrayList<ExpeditionHunt.Spot>();
        for (long at : reach) {
            int x = (int) (at >> 40) - 64, z = (int) (at >> 20 & 0xFFFFF) - 64, h = (int) (at & 0xFFFFF) - 256, y = h >> 1;
            boolean open = (h & 1) == 0;
            for (var d : DOCKS) open &= Math.hypot(x - d[0], z - d[1]) >= 7;
            for (int dx = -1; dx <= 1 && open; dx++)
                for (int dz = -1; dz <= 1 && open; dz++) open = reach.contains(key(x + dx, h, z + dz)) || reach.contains(key(x + dx, h + 1, z + dz))
                        || reach.contains(key(x + dx, h - 1, z + dz));
            if (!open) continue;
            for (int k = 0; k < 3; k++) {
                var state = get(x, y + k, z);
                open &= !blocks(state) && !(state != null && state.getBlock() instanceof LiquidBlock);
            }
            var floor = get(x, y - 1, z);
            if (open && !(floor.getBlock() instanceof LeavesBlock) && !floor.is(Blocks.MAGMA_BLOCK)) free.add(new ExpeditionHunt.Spot(x, y, z));
        }
        if (free.isEmpty()) return null;
        free.sort(Comparator.comparingInt(ExpeditionHunt.Spot::x).thenComparingInt(ExpeditionHunt.Spot::z).thenComparingInt(ExpeditionHunt.Spot::y));
        var chosen = new ArrayList<ExpeditionHunt.Spot>();
        var gap = new double[free.size()];
        Arrays.fill(gap, 1e9);
        int next = new Random(seed).nextInt(free.size());
        while (chosen.size() < SPOTS && gap[next] >= 4) {
            var spot = free.get(next);
            chosen.add(spot);
            int best = 0;
            for (int i = 0; i < gap.length; i++) {
                var other = free.get(i);
                double dx = other.x() - spot.x(), dy = other.y() - spot.y(), dz = other.z() - spot.z();
                gap[i] = Math.min(gap[i], Math.sqrt(dx * dx + dy * dy + dz * dz));
                if (gap[i] > gap[best]) best = i;
            }
            next = best;
        }
        return chosen.size() < LEAST ? null : List.copyOf(chosen);
    }
}
