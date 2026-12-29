package com.ascensionlib.station;

import com.cobbleascend.domain.v1.WagerAltar;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Every built Wishing Shrine's working parts, saved with the world ({@code data/ascensionlib_shrines.dat} in the overworld folder): the three offering
 * stones and the places the wish is shown. {@code /ascend admin build shrine} writes it from the template's list ({@link ShrineRite}).
 */
final class ShrineSites extends SavedData {
    private static final String NAME = "ascensionlib_shrines";

    record Stone(WagerAltar.Tier tier, BlockPos pos) {}

    /** {@code stage}: where the three tags hang; {@code comet}: where a great wish's comet starts; {@code lights}: the crystal tips, in lighting order. */
    record Shrine(ResourceKey<Level> dimension, float yaw, BlockPos stage, BlockPos comet, List<BlockPos> lights, List<Stone> stones) {
        String key() { return dimension.location() + "|" + stage.asLong(); }

        Stone stoneAt(BlockPos pos) {
            for (var stone : stones) if (stone.pos().equals(pos)) return stone;
            return null;
        }
    }

    private final List<Shrine> shrines = new ArrayList<>();

    static ShrineSites of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(ShrineSites::new, ShrineSites::load, null), NAME);
    }

    List<Shrine> all() { return List.copyOf(shrines); }

    void add(Shrine shrine) {
        shrines.add(shrine);
        setDirty();
    }

    void remove(Shrine shrine) {
        if (shrines.remove(shrine)) setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        var list = new ListTag();
        for (var shrine : shrines) {
            var entry = new CompoundTag();
            entry.putString("dimension", shrine.dimension().location().toString());
            entry.putFloat("yaw", shrine.yaw());
            entry.putLong("stage", shrine.stage().asLong());
            entry.putLong("comet", shrine.comet().asLong());
            entry.putLongArray("lights", shrine.lights().stream().mapToLong(BlockPos::asLong).toArray());
            var stones = new ListTag();
            for (var stone : shrine.stones()) {
                var s = new CompoundTag();
                s.putString("tier", stone.tier().name());
                s.putLong("pos", stone.pos().asLong());
                stones.add(s);
            }
            entry.put("stones", stones);
            list.add(entry);
        }
        tag.put("shrines", list);
        return tag;
    }

    private static ShrineSites load(CompoundTag tag, HolderLookup.Provider registries) {
        var out = new ShrineSites();
        var list = tag.getList("shrines", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            var entry = list.getCompound(i);
            var location = ResourceLocation.tryParse(entry.getString("dimension"));
            if (location == null) continue;                                       // a damaged entry: skip it rather than fail the world
            var stones = new ArrayList<Stone>();
            var saved = entry.getList("stones", Tag.TAG_COMPOUND);
            for (int k = 0; k < saved.size(); k++) {
                var s = saved.getCompound(k);
                for (var tier : WagerAltar.Tier.values())
                    if (tier.name().equals(s.getString("tier"))) stones.add(new Stone(tier, BlockPos.of(s.getLong("pos"))));
            }
            var lights = new ArrayList<BlockPos>();
            for (long at : entry.getLongArray("lights")) lights.add(BlockPos.of(at));
            out.shrines.add(new Shrine(ResourceKey.create(Registries.DIMENSION, location), entry.getFloat("yaw"), BlockPos.of(entry.getLong("stage")),
                    BlockPos.of(entry.getLong("comet")), List.copyOf(lights), List.copyOf(stones)));
        }
        return out;
    }
}
