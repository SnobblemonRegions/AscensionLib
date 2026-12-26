package com.ascensionlib.arena;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** A building drawn in memory around (0, 0, 0) and then raised column by column. Only what differs is touched, air included, so raising it again mends it. */
final class Blueprint {
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private final Long2ObjectOpenHashMap<BlockState> blocks = new Long2ObjectOpenHashMap<>();
    final int radius, bottom, top;

    Blueprint(int radius, int bottom, int top) {
        this.radius = radius;
        this.bottom = bottom;
        this.top = top;
    }

    void put(int x, int y, int z, BlockState state) {
        if (Math.abs(x) <= radius && Math.abs(z) <= radius && y >= bottom && y <= top) blocks.put(BlockPos.asLong(x, y, z), state);
    }

    void put(int x, int y, int z, Block block) { put(x, y, z, block.defaultBlockState()); }

    void box(int x0, int y0, int z0, int x1, int y1, int z1, Block block) {
        for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) put(x, y, z, block);
    }

    BlockState at(int x, int y, int z) { return blocks.getOrDefault(BlockPos.asLong(x, y, z), AIR); }

    boolean empty(int x, int y, int z) { return at(x, y, z).isAir(); }

    int columns() { return (2 * radius + 1) * (2 * radius + 1); }

    /** Raises the columns from {@code from} to before {@code to} around {@code origin}. */
    void raise(ServerLevel level, BlockPos origin, int from, int to) {
        int side = 2 * radius + 1;
        var at = new BlockPos.MutableBlockPos();
        for (int column = from; column < Math.min(to, columns()); column++) {
            int x = column % side - radius, z = column / side - radius;
            for (int y = bottom; y <= top; y++) {
                at.set(origin.getX() + x, origin.getY() + y, origin.getZ() + z);
                var wanted = at(x, y, z);
                if (level.getBlockState(at) != wanted) level.setBlock(at, wanted, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
        }
    }
}
