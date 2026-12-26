package com.ascensionlib.atlas;

import com.ascensionlib.atlas.AtlasDirector.Plan;
import com.ascensionlib.atlas.AtlasMap.Mechanic;
import com.ascensionlib.atlas.AtlasMap.Twist;
import com.ascensionlib.atlas.IslePalettes.Palette;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * One bridge as blocks: where each lies relative to the camp, for bridges that climb as well as flat ones. Building opens the unseen fence of the
 * two isles; taking a bridge away closes it again, so nobody walks off a dock where a bridge used to be.
 */
final class ExpeditionBridge {
    /** The ramp between two landings, in blocks from the first isle's centre. */
    private static final int FOOT = AtlasExpedition.DOCK + 2, HEAD = AtlasExpedition.SPACING - FOOT;
    private static final int HEADROOM = 8;

    /** What a bridge is made of. */
    record Look(List<BlockState> deck, BlockState stair, BlockState edge, BlockState rail, BlockState light, boolean ribs) {}

    record Part(BlockPos at, BlockState state) {}

    final ExpeditionLayout.Bridge link;
    private final BlockPos from;
    private final int dx, dz, low, high;
    private final Look look;
    /** Whether it stands now. */
    boolean up;

    ExpeditionBridge(ExpeditionLayout layout, ExpeditionLayout.Bridge link, Look look) {
        this.link = link;
        this.look = look;
        var a = layout.at(link.from());
        var b = layout.at(link.to());
        this.low = a.height();
        this.high = b.height();
        this.from = new BlockPos(a.cell().x() * AtlasExpedition.SPACING, 0, a.cell().z() * AtlasExpedition.SPACING);
        this.dx = b.cell().x() - a.cell().x();
        this.dz = b.cell().z() - a.cell().z();
        if (Math.abs(high - low) > ExpeditionLayout.CLIMB) throw new IllegalArgumentException("Too steep a bridge: " + low + " to " + high);
    }

    /** The bridge a plan's {@code link} is, in the look of the map or of the region it starts from. */
    static ExpeditionBridge of(Plan plan, ExpeditionLayout.Bridge link) {
        return new ExpeditionBridge(plan.layout(), link, look(plan, IslePalettes.of(plan.map(), plan.layout().at(link.from()).region())));
    }

    private static BlockState b(Block block) { return block.defaultBlockState(); }

    private static Look look(Plan plan, Palette p) {
        var rail = p.post().getBlock() instanceof FenceBlock ? p.post() : b(Blocks.IRON_BARS);
        var stair = stair(p.planks());
        if (plan.has(Twist.GLASS_BRIDGES))
            return new Look(List.of(b(Blocks.GLASS)), b(Blocks.QUARTZ_STAIRS), b(Blocks.WHITE_STAINED_GLASS), b(Blocks.GLASS_PANE), p.light(), false);
        return switch (plan.map().mechanic()) {
            case PLATES -> new Look(List.of(b(Blocks.ORANGE_STAINED_GLASS), b(Blocks.YELLOW_STAINED_GLASS)), b(Blocks.RED_NETHER_BRICK_STAIRS), b(Blocks.ORANGE_STAINED_GLASS),
                    b(Blocks.NETHER_BRICK_FENCE), p.light(), false);
            case VINES -> new Look(List.of(b(Blocks.MOSS_BLOCK)), b(Blocks.MOSSY_COBBLESTONE_STAIRS), leaf(Blocks.AZALEA_LEAVES), b(Blocks.OAK_FENCE), p.light(), false);
            case TIDE -> new Look(List.of(b(Blocks.SMOOTH_SANDSTONE), b(Blocks.CUT_SANDSTONE)), b(Blocks.SMOOTH_SANDSTONE_STAIRS), b(Blocks.PRISMARINE), b(Blocks.BIRCH_FENCE), p.light(), false);
            case LANTERN_PATHS -> new Look(List.of(b(Blocks.PURPLE_STAINED_GLASS), b(Blocks.TINTED_GLASS)), b(Blocks.PURPUR_STAIRS), b(Blocks.DARK_OAK_PLANKS), b(Blocks.DARK_OAK_FENCE),
                    b(Blocks.SOUL_LANTERN), false);
            case SILK -> new Look(List.of(b(Blocks.WHITE_WOOL)), b(Blocks.QUARTZ_STAIRS), b(Blocks.WHITE_WOOL), b(Blocks.BIRCH_FENCE), p.light(), false);
            case RIBS -> new Look(List.of(b(Blocks.BONE_BLOCK)), b(Blocks.SMOOTH_QUARTZ_STAIRS), b(Blocks.BONE_BLOCK), b(Blocks.POLISHED_BLACKSTONE_WALL), p.light(), true);
            case RAINBOW_STAIRS -> new Look(List.of(b(Blocks.PINK_CONCRETE), b(Blocks.ORANGE_CONCRETE), b(Blocks.YELLOW_CONCRETE), b(Blocks.LIME_CONCRETE), b(Blocks.LIGHT_BLUE_CONCRETE),
                    b(Blocks.PURPLE_CONCRETE)), b(Blocks.QUARTZ_STAIRS), b(Blocks.WHITE_CONCRETE), b(Blocks.CHERRY_FENCE), p.light(), false);
            case SLIDES -> new Look(List.of(b(Blocks.BLUE_ICE)), b(Blocks.PRISMARINE_BRICK_STAIRS), b(Blocks.PACKED_ICE), rail, p.light(), false);
            case CONVEYORS -> new Look(List.of(b(Blocks.GRAY_CONCRETE), b(Blocks.YELLOW_CONCRETE)), b(Blocks.POLISHED_ANDESITE_STAIRS), b(Blocks.IRON_BLOCK), b(Blocks.IRON_BARS), p.light(), false);
            case CURRENTS -> new Look(List.of(b(Blocks.LIGHT_BLUE_STAINED_GLASS), b(Blocks.BLUE_STAINED_GLASS)), b(Blocks.PRISMARINE_STAIRS), b(Blocks.PRISMARINE_BRICKS), rail, p.light(), false);
            case WIND_LANES -> new Look(List.of(b(Blocks.WHITE_STAINED_GLASS), b(Blocks.LIGHT_BLUE_STAINED_GLASS)), b(Blocks.QUARTZ_STAIRS), b(Blocks.WHITE_WOOL), rail, p.light(), false);
            case null, default -> new Look(List.of(p.planks()), stair, p.planks(), rail, p.light(), false);
        };
    }

    private static BlockState leaf(Block leaves) { return leaves.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true); }

    /** The stair that goes with a plank. */
    private static BlockState stair(BlockState planks) {
        var id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(planks.getBlock());
        var name = id.getPath().replace("_planks", "").replace("polished_blackstone", "polished_blackstone").replace("purpur_block", "purpur");
        var found = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getOptional(id.withPath(name + "_stairs")).orElse(Blocks.STONE_BRICK_STAIRS);
        return found.defaultBlockState();
    }

    /** The ground's height {@code k} blocks from the first isle's centre. */
    private int level(int k) { return low + (int) Math.round((high - low) * Math.max(0, Math.min(1, (k - FOOT) / (double) (HEAD - FOOT)))); }

    private BlockPos at(int k, int t, int y) { return from.offset(dx * k + Math.abs(dz) * t, y, dz * k + Math.abs(dx) * t); }

    /** Everything that is set, air included, to make it stand. */
    List<Part> build() {
        var out = new ArrayList<Part>();
        var along = dx != 0 ? Direction.Axis.X : Direction.Axis.Z;
        var ahead = Direction.fromDelta(dx, 0, dz);
        for (int k = AtlasExpedition.DOCK; k <= AtlasExpedition.SPACING - AtlasExpedition.DOCK; k++) {
            int y = level(k), before = level(k - 1), after = level(k + 1);
            for (int t = -2; t <= 2; t++) {
                boolean edge = Math.abs(t) == 2;
                if (edge) {
                    out.add(new Part(at(k, t, y), look.edge()));
                    out.add(new Part(at(k, t, y - 1), look.edge()));
                    out.add(new Part(at(k, t, y + 1), fence(look.rail(), along, before == y, after == y)));
                    if ((k - AtlasExpedition.DOCK) % 8 == 0) out.add(new Part(at(k, t, y + 2), look.light()));
                    continue;
                }
                BlockState deck = look.deck().get(look.deck().size() > 2 ? Math.floorMod(k, look.deck().size()) : Math.floorMod(k + (t == 0 ? 0 : 1), look.deck().size()));
                if (before < y || after < y) {
                    deck = look.stair().setValue(StairBlock.FACING, before < y ? ahead : ahead.getOpposite());
                    out.add(new Part(at(k, t, y - 1), look.edge()));
                }
                out.add(new Part(at(k, t, y), deck));
                for (int up = 1; up <= HEADROOM; up++) out.add(new Part(at(k, t, y + up), Blocks.AIR.defaultBlockState()));
            }
            if (look.ribs() && k % 4 == 0 && k > FOOT && k < HEAD)
                for (int a = 0; a <= 180; a += 10) {
                    int t = (int) Math.round(4.5 * Math.cos(Math.toRadians(a))), up = (int) Math.round(7.5 * Math.sin(Math.toRadians(a)));
                    if (Math.abs(t) > 2 || up > 5) out.add(new Part(at(k, t, y + up), look.edge()));
                }
        }
        return out;
    }

    private static BlockState fence(BlockState rail, Direction.Axis along, boolean back, boolean on) {
        if (!(rail.getBlock() instanceof CrossCollisionBlock)) return rail;
        return along == Direction.Axis.X ? rail.setValue(CrossCollisionBlock.WEST, back).setValue(CrossCollisionBlock.EAST, on)
                : rail.setValue(CrossCollisionBlock.NORTH, back).setValue(CrossCollisionBlock.SOUTH, on);
    }

    /** Everything that is set to take it away: the span between the two landings goes, and the fence closes behind it. */
    List<Part> remove() {
        var out = new ArrayList<Part>();
        var fence = Blocks.BARRIER.defaultBlockState();
        int first = AtlasExpedition.DOCK + 4, last = AtlasExpedition.SPACING - first;
        for (int k = first; k <= last; k++) {
            int y = level(k);
            for (int t = -5; t <= 5; t++) {
                boolean span = Math.abs(t) <= 2;
                for (int up = -1; up <= HEADROOM; up++) {
                    if (!span && !(look.ribs() && k % 4 == 0)) continue;
                    boolean shut = span && (k == first || k == last) && up > 0 && up <= 5;
                    out.add(new Part(at(k, t, y + up), shut ? fence : Blocks.AIR.defaultBlockState()));
                }
            }
        }
        return out;
    }

    /** Whether a place, relative to the camp, is on the span: the part that goes when the bridge does, and a block either side. */
    boolean holds(double x, double y, double z) {
        double k = (x - from.getX()) * dx + (z - from.getZ()) * dz, t = (x - from.getX()) * Math.abs(dz) + (z - from.getZ()) * Math.abs(dx);
        return k >= AtlasExpedition.DOCK + 2.5 && k <= AtlasExpedition.SPACING - AtlasExpedition.DOCK - 1.5 && Math.abs(t - 0.5) <= 4
                && y > Math.min(low, high) - 3 && y < Math.max(low, high) + 10;
    }

    /** Where someone stands to step onto it, at the end on {@code cell}, relative to the camp. */
    BlockPos landing(ExpeditionLayout.Cell cell) {
        return cell.equals(link.from()) ? at(AtlasExpedition.DOCK, 0, low + 1) : at(AtlasExpedition.SPACING - AtlasExpedition.DOCK, 0, high + 1);
    }

    /** A pad's place on an isle, two steps before its end of the bridge. */
    BlockPos before(ExpeditionLayout.Cell cell) {
        return cell.equals(link.from()) ? at(AtlasExpedition.DOCK - 2, 0, low + 1) : at(AtlasExpedition.SPACING - AtlasExpedition.DOCK + 2, 0, high + 1);
    }

    /** The middle of the span, relative to the camp. */
    BlockPos middle() { return at(AtlasExpedition.SPACING / 2, 0, level(AtlasExpedition.SPACING / 2) + 1); }

    /** One step of the way across from the first isle to the second. */
    Direction way() { return Direction.fromDelta(dx, 0, dz); }

    int climb() { return high - low; }
}
