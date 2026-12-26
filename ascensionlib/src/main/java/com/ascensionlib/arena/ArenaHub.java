package com.ascensionlib.arena;

import java.util.Random;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * The stadium island, the owner's choice of 2026-12-26 (docs/gym-league/pictures/1-look-A-stadium-island.png), as blocks. x runs to the right of that picture and
 * z toward whoever looks at it, so a player arrives in front with the gate of the Gym League on their left.
 */
final class ArenaHub {
    static final int RADIUS = 66;
    /** Where a player arrives, looking at the stadium. */
    static final int ARRIVE_Z = 52;
    static final int GATE_X = -28, GATE_Z = 41, SHOP_X = 30, SHOP_Z = 41, HALL_X = -48, HALL_Z = -8, TOWER_X = 49, TOWER_Z = -8;
    private static final Block[] CROWD = {Blocks.YELLOW_WOOL, Blocks.WHITE_WOOL, Blocks.LIME_WOOL, Blocks.ORANGE_WOOL, Blocks.PURPLE_WOOL, Blocks.BLACK_WOOL};
    private static final Block[] FLOWERS = {Blocks.DANDELION, Blocks.POPPY, Blocks.OXEYE_DAISY, Blocks.SHORT_GRASS, Blocks.PINK_TULIP};

    private ArenaHub() {}

    static Blueprint draw() {
        var out = new Blueprint(RADIUS, -20, 36);
        var random = new Random(4);
        ground(out, random);
        stadium(out, random);
        for (int x : new int[] {-42, 42}) for (int z : new int[] {-20, 14}) floodlight(out, x, z);
        gate(out);
        workshop(out);
        hall(out);
        tower(out);
        for (int turn = 0; turn < 360; turn += 9) {
            int far = 53 + random.nextInt(6) - 2;
            int x = (int) (far * Math.cos(Math.toRadians(turn))), z = (int) (far * Math.sin(Math.toRadians(turn))), height = 5 + random.nextInt(3);
            boolean inFront = Math.hypot(x - GATE_X, z - GATE_Z - 7) < 11 || Math.hypot(x - SHOP_X, z - SHOP_Z - 9) < 9;
            if (Math.abs(x) < 7 || inFront || !clear(out, x, z)) continue;
            ArenaPitch.tree(out, x, z, height, random);
        }
        for (int i = 0; i < 700; i++) {
            int x = random.nextInt(2 * RADIUS) - RADIUS, z = random.nextInt(2 * RADIUS) - RADIUS;
            if (out.at(x, 0, z).is(Blocks.GRASS_BLOCK) && out.empty(x, 1, z)) out.put(x, 1, z, FLOWERS[random.nextInt(FLOWERS.length)]);
        }
        return out;
    }

    private static boolean clear(Blueprint out, int x, int z) {
        if (!out.at(x, 0, z).is(Blocks.GRASS_BLOCK)) return false;
        for (int dx = -2; dx <= 2; dx += 2) for (int dz = -2; dz <= 2; dz += 2) if (!out.empty(x + dx, 2, z + dz)) return false;
        return true;
    }

    private static void ground(Blueprint out, Random random) {
        for (int x = -RADIUS; x <= RADIUS; x++) for (int z = -RADIUS; z <= RADIUS; z++) {
            double turn = Math.atan2(z, x), far = Math.hypot(x, z), edge = far + 2.2 * Math.sin(turn * 7) + 1.6 * Math.sin(turn * 13 + 1);
            if (edge >= 62) continue;
            boolean path = far >= 41 && far <= 46 || far > 40 && far < 58 && (Math.abs(x) < 4 || Math.abs(z) < 4);
            out.put(x, 0, z, path ? (x + z) % 5 == 0 ? Blocks.CUT_SANDSTONE : Blocks.SMOOTH_SANDSTONE : Blocks.GRASS_BLOCK);
            int depth = (int) Math.min(20, Math.pow(62 - edge, .72) * 1.25 + random.nextInt(3));
            for (int y = 1; y < Math.max(3, depth); y++)
                if (far > 40 || y < 3 || y == depth - 1) out.put(x, -y, z, y < 3 ? Blocks.DIRT : random.nextInt(10) < 7 ? Blocks.STONE : Blocks.ANDESITE);
        }
    }

    private static void stadium(Blueprint out, Random random) {
        for (int x = -42; x <= 42; x++) for (int z = -33; z <= 33; z++) {
            double r = Math.hypot(x / 1.28, z);
            if (r < 19) {
                boolean chalk = Math.abs(x) < 20 && Math.abs(z) < 13 && (Math.abs(x) == 19 || Math.abs(z) == 12) || x == 0 && Math.abs(z) < 13;
                double ball = Math.hypot(x, z);
                Block floor = chalk ? Blocks.WHITE_CONCRETE : Math.floorMod(x, 10) < 5 ? Blocks.LIME_CONCRETE : Blocks.LIME_WOOL;
                if (ball < 6.4) floor = ball > 5.2 || x == 0 ? Blocks.BLACK_CONCRETE : ball < 1.7 ? Blocks.WHITE_CONCRETE : x < 0 ? Blocks.RED_CONCRETE : Blocks.WHITE_CONCRETE;
                out.put(x, 0, z, floor);
            } else if (r < 31) {
                boolean way = Math.abs(x) < 4 && z > 0;
                if (way) {
                    out.put(x, 0, z, Blocks.SMOOTH_SANDSTONE);
                    continue;
                }
                if (r < 21) {
                    out.put(x, 1, z, Blocks.SMOOTH_QUARTZ);
                    continue;
                }
                // the stands rise away from the pitch, and stay low in front so the pitch can be seen from the gate
                double front = z / Math.max(r, 1);
                int step = (int) ((r - 21) / 1.7), top = (int) (2 + step * (front < .15 ? 2.3 : Math.max(0, 1.5 - front * 2)));
                for (int y = 1; y < top; y++) out.put(x, y, z, Blocks.SMOOTH_QUARTZ);
                out.put(x, top, z, step % 2 != 0 && (x + z) % 4 == 0 ? Blocks.SMOOTH_QUARTZ : x < 0 ? Blocks.RED_CONCRETE : Blocks.BLUE_CONCRETE);
                if (r > 29.4 && front < .15) for (int y = top; y < top + 3; y++) out.put(x, y, z, (x + z) % 6 == 0 ? Blocks.GOLD_BLOCK : Blocks.QUARTZ_BLOCK);
                else if (top > 2 && random.nextInt(100) < 16) out.put(x, top + 1, z, CROWD[random.nextInt(CROWD.length)]);
            }
        }
    }

    private static void floodlight(Blueprint out, int x, int z) {
        out.box(x, 1, z, x + 1, 26, z + 1, Blocks.GRAY_CONCRETE);
        for (int side = -3; side <= 4; side++) for (int y = 26; y <= 30; y++) out.put(x + side, y, z + 1, side % 4 == 0 || y == 28 ? Blocks.GRAY_CONCRETE : Blocks.SEA_LANTERN);
    }

    /** A tall ring over a white step; stepping in front of it opens the Gym League. */
    private static void gate(Blueprint out) {
        out.box(GATE_X - 9, 1, GATE_Z - 2, GATE_X + 9, 1, GATE_Z + 3, Blocks.SMOOTH_QUARTZ);
        out.box(GATE_X - 5, 1, GATE_Z + 4, GATE_X + 5, 1, GATE_Z + 4, Blocks.SMOOTH_QUARTZ_SLAB);
        for (int dx = -8; dx <= 8; dx++) for (int dy = -8; dy <= 8; dy++) {
            double far = Math.hypot(dx, dy);
            if (far < 7) out.put(GATE_X + dx, 10 + dy, GATE_Z, (dx * 3 + dy * 5) % 7 == 0 ? Blocks.MAGENTA_STAINED_GLASS : Blocks.PURPLE_STAINED_GLASS);
            else if (far < 8.6) for (int dz = 0; dz <= 1; dz++)
                out.put(GATE_X + dx, 10 + dy, GATE_Z + dz, Math.floorMod((int) Math.toDegrees(Math.atan2(dy, dx)), 45) < 22 ? Blocks.GOLD_BLOCK : Blocks.QUARTZ_BLOCK);
        }
        for (int dx : new int[] {-3, 3}) out.put(GATE_X + dx, 7, GATE_Z - 1, Blocks.SEA_LANTERN);
    }

    private static void workshop(Blueprint out) {
        int x = SHOP_X, z = SHOP_Z;
        out.box(x - 7, 1, z - 6, x + 7, 7, z + 6, Blocks.SPRUCE_PLANKS);
        for (int k = 0; k < 8; k++) out.box(x - 8, 8 + k, z - 8 + k, x + 8, 8 + k, z + 8 - k, k % 2 == 0 ? Blocks.BLUE_TERRACOTTA : Blocks.LAPIS_BLOCK);
        for (int dx : new int[] {-5, 2}) out.box(x + dx, 3, z + 6, x + dx + 3, 5, z + 6, Blocks.YELLOW_STAINED_GLASS);
        out.box(x - 1, 1, z + 6, x, 4, z + 6, Blocks.DARK_OAK_PLANKS);
        for (int dx = -4; dx <= 4; dx++) for (int dy = -4; dy <= 4; dy++)
            if (Math.abs(dx) + Math.abs(dy) < 6) out.put(x + dx, 13 + dy, z + 7, Math.abs(dx) + Math.abs(dy) > 3 ? Blocks.GOLD_BLOCK : Blocks.DIAMOND_BLOCK);
    }

    private static void hall(Blueprint out) {
        int x = HALL_X, z = HALL_Z;
        out.box(x - 6, 1, z - 9, x + 6, 2, z + 9, Blocks.SMOOTH_QUARTZ);
        out.box(x + 7, 1, z - 3, x + 7, 1, z + 3, Blocks.SMOOTH_QUARTZ);
        for (int dz = -8; dz <= 8; dz += 4) for (int dx : new int[] {-5, 5}) out.box(x + dx, 3, z + dz, x + dx, 11, z + dz, Blocks.QUARTZ_PILLAR);
        for (int dz : new int[] {-8, 8}) out.box(x, 3, z + dz, x, 11, z + dz, Blocks.QUARTZ_PILLAR);
        out.box(x - 6, 12, z - 9, x + 6, 12, z + 9, Blocks.GOLD_BLOCK);
        for (int k = 0; k < 6; k++) out.box(x - 6 + k, 13 + k, z - 9, x + 6 - k, 13 + k, z + 9, k % 2 == 0 ? Blocks.RED_TERRACOTTA : Blocks.BRICKS);
        out.box(x, 3, z, x, 4, z, Blocks.GOLD_BLOCK);
        out.put(x, 11, z, Blocks.SEA_LANTERN);
    }

    private static void tower(Blueprint out) {
        int x = TOWER_X, z = TOWER_Z;
        out.box(x - 5, 1, z - 5, x + 5, 3, z + 5, Blocks.STONE_BRICKS);
        for (int dx : new int[] {-4, 4}) for (int dz : new int[] {-4, 4}) out.box(x + dx, 4, z + dz, x + dx, 19, z + dz, Blocks.SPRUCE_LOG);
        out.box(x - 5, 14, z - 5, x + 5, 14, z + 5, Blocks.SPRUCE_PLANKS);
        for (int d = -5; d <= 5; d++) {
            for (int side : new int[] {-5, 5}) {
                out.put(x + d, 15, z + side, Blocks.SPRUCE_PLANKS);
                out.put(x + side, 15, z + d, Blocks.SPRUCE_PLANKS);
            }
        }
        for (int k = 0; k < 5; k++) out.box(x - 6 + k, 20 + k, z - 6 + k, x + 6 - k, 20 + k, z + 6 - k,
                k % 2 == 0 ? Blocks.GREEN_TERRACOTTA : Blocks.MOSS_BLOCK);
    }
}
