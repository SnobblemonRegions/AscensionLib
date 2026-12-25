package com.ascensionlib.laboratory;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Who has beaten which guarded laboratory's Head of Security (docs/LABORATORY-DESIGN.md). A guarded lab is identified by its start chunk
 * ({@link Laboratories#labKey}); a player who has beaten that lab's head may search its vault lockers, and that head never challenges them again.
 * Kept in the world's saved data (not on the player), so it survives death, respawn and a player leaving and returning.
 */
public final class GarrisonRecords extends SavedData {
    static final String NAME = "ascensionlib_garrison";

    private final Map<String, Set<UUID>> beaten = new HashMap<>();

    public static GarrisonRecords get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(GarrisonRecords::new, GarrisonRecords::load, null), NAME);
    }

    public boolean hasBeaten(String lab, UUID player) {
        var players = beaten.get(lab);
        return players != null && players.contains(player);
    }

    /** Records the win; true if it was the player's first against this lab's head. */
    public boolean beat(String lab, UUID player) {
        boolean added = beaten.computeIfAbsent(lab, key -> new HashSet<>()).add(player);
        if (added) setDirty();
        return added;
    }

    /** For admin tools and tests: forgets the win. */
    public boolean forget(String lab, UUID player) {
        var players = beaten.get(lab);
        boolean removed = players != null && players.remove(player);
        if (removed) setDirty();
        return removed;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        var labs = new ListTag();
        for (var entry : beaten.entrySet()) {
            var lab = new CompoundTag();
            lab.putString("lab", entry.getKey());
            var players = new ListTag();
            for (var id : entry.getValue()) players.add(StringTag.valueOf(id.toString()));
            lab.put("players", players);
            labs.add(lab);
        }
        tag.put("labs", labs);
        return tag;
    }

    static GarrisonRecords load(CompoundTag tag, HolderLookup.Provider registries) {
        var records = new GarrisonRecords();
        for (Tag raw : tag.getList("labs", Tag.TAG_COMPOUND)) {
            var lab = (CompoundTag) raw;
            var players = new HashSet<UUID>();
            for (Tag id : lab.getList("players", Tag.TAG_STRING)) {
                try {
                    players.add(UUID.fromString(id.getAsString()));
                } catch (IllegalArgumentException ignored) {
                    // a damaged entry is dropped rather than failing the whole world's load
                }
            }
            records.beaten.put(lab.getString("lab"), players);
        }
        return records;
    }
}
