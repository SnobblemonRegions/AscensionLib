package com.ascensionlib.arena;

import com.google.gson.annotations.SerializedName;
import java.util.EnumMap;
import java.util.Map;
import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;

/** Where a gym is fought: a floating pitch with a Poke Ball in the middle, walled in by barriers nobody sees, dressed for its place. */
final class ArenaPitch {
    enum Place {
        @SerializedName("blossom") BLOSSOM("Blossom"),
        @SerializedName("glacier") GLACIER("Glacier"),
        @SerializedName("volcano") VOLCANO("Volcano");

        final String word;

        Place(String word) { this.word = word; }
    }

    static final int RADIUS = 27, FIELD = 15;
    /** How far from the middle the two sides stand. */
    static final double STAND = 10;
    private static final Map<Place, Blueprint> DRAWN = new EnumMap<>(Place.class);

    private ArenaPitch() {}

    static void raise(ServerLevel level, BlockPos origin, Place place) {
        var drawn = DRAWN.computeIfAbsent(place, ArenaPitch::draw);
        drawn.raise(level, origin, 0, drawn.columns());
    }

    static Blueprint draw(Place place) {
        var out = new Blueprint(RADIUS, -9, 14);
        var random = new Random(place.ordinal() * 71L + 5);
        Block a, b, line, rim, ground, below;
        switch (place) {
            case GLACIER -> { a = Blocks.SNOW_BLOCK; b = Blocks.WHITE_CONCRETE; line = Blocks.LIGHT_BLUE_CONCRETE; rim = Blocks.PACKED_ICE; ground = Blocks.SNOW_BLOCK; below = Blocks.PACKED_ICE; }
            case VOLCANO -> { a = Blocks.GRAY_TERRACOTTA; b = Blocks.BROWN_TERRACOTTA; line = Blocks.ORANGE_CONCRETE; rim = Blocks.POLISHED_BLACKSTONE; ground = Blocks.BLACKSTONE; below = Blocks.BASALT; }
            default -> { a = Blocks.LIME_CONCRETE; b = Blocks.LIME_WOOL; line = Blocks.WHITE_CONCRETE; rim = Blocks.SMOOTH_QUARTZ; ground = Blocks.GRASS_BLOCK; below = Blocks.DIRT; }
        }
        for (int x = -RADIUS; x <= RADIUS; x++) for (int z = -RADIUS; z <= RADIUS; z++) {
            double far = Math.hypot(x, z), edge = far + 1.6 * Math.sin(Math.atan2(z, x) * 5) + random.nextDouble();
            if (far < FIELD + .5) {
                double ball = Math.hypot(x, z);
                Block floor = Math.floorMod(z, 6) < 3 ? a : b;
                if (Math.abs(far - FIELD) < .6 || z == 0) floor = line;
                if (ball < 4.6) floor = ball > 3.6 || ball < 1.2 || z == 0 ? Blocks.BLACK_CONCRETE : z < 0 ? Blocks.RED_CONCRETE : Blocks.WHITE_CONCRETE;
                if (ball < .8) floor = Blocks.WHITE_CONCRETE;
                out.put(x, 0, z, floor);
            } else if (far < FIELD + 2) {
                out.put(x, 0, z, rim);
                out.put(x, 1, z, rim);
                for (int y = 2; y <= 9; y++) out.put(x, y, z, Blocks.BARRIER);
            } else if (edge < RADIUS - 2) out.put(x, 0, z, ground);
            else continue;
            int depth = 2 + (int) Math.min(6, (RADIUS - far) * .35) + random.nextInt(2);
            for (int y = 1; y <= depth; y++) out.put(x, -y, z, y < 3 ? below : random.nextInt(4) == 0 ? Blocks.ANDESITE : place == Place.BLOSSOM ? Blocks.STONE : below);
        }
        for (int[] lamp : new int[][] {{-12, -12}, {12, -12}, {-12, 12}, {12, 12}}) {
            out.box(lamp[0], 2, lamp[1], lamp[0], 5, lamp[1], place == Place.VOLCANO ? Blocks.POLISHED_BASALT : place == Place.GLACIER ? Blocks.STRIPPED_SPRUCE_LOG : Blocks.CHERRY_LOG);
            out.put(lamp[0], 6, lamp[1], place == Place.VOLCANO ? Blocks.SHROOMLIGHT : Blocks.SEA_LANTERN);
        }
        for (int i = 0; i < 14; i++) {
            double turn = i * Math.PI * 2 / 14 + .2, far = 20.5 + random.nextInt(3);
            int x = (int) Math.round(far * Math.cos(turn)), z = (int) Math.round(far * Math.sin(turn));
            if (out.empty(x, 0, z) || Math.abs(x) == 12 && Math.abs(z) == 12) continue;
            switch (place) {
                case BLOSSOM -> tree(out, x, z, 4 + random.nextInt(2), random);
                case GLACIER -> spike(out, x, z, 5 + random.nextInt(6), Blocks.PACKED_ICE, Blocks.BLUE_ICE);
                case VOLCANO -> {
                    if (i % 2 == 0) spike(out, x, z, 5 + random.nextInt(5), Blocks.BASALT, Blocks.MAGMA_BLOCK);
                    else for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) if (!out.empty(x + dx, 0, z + dz)) out.put(x + dx, 0, z + dz, Blocks.MAGMA_BLOCK);
                }
            }
        }
        return out;
    }

    static void tree(Blueprint out, int x, int z, int height, Random random) {
        var leaves = Blocks.CHERRY_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
        for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) for (int dy = -2; dy <= 2; dy++)
            if (dx * dx + dz * dz + dy * dy * 1.6 < 9.5 + random.nextDouble() * 2 && out.empty(x + dx, height + 1 + dy, z + dz)) out.put(x + dx, height + 1 + dy, z + dz, leaves);
        out.box(x, 1, z, x, height, z, Blocks.CHERRY_LOG);
    }

    private static void spike(Blueprint out, int x, int z, int height, Block body, Block core) {
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
            int tall = height - (int) (Math.hypot(dx, dz) * 2.6);
            for (int y = 1; y <= tall; y++) out.put(x + dx, y, z + dz, dx == 0 && dz == 0 || (y + dx + dz) % 5 == 0 ? core : body);
        }
    }
}
