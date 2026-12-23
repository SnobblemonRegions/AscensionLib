package com.ascensionlib.expedition;

import com.cobbleascend.domain.v1.Expedition.Progress;
import com.cobbleascend.domain.v1.MeridianGate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Every player's progress at every expedition, and where each expedition's working blocks stand so a destroyed one can be put back. Kept in the world's
 * saved data ({@code ascensionlib_expeditions}: never rename), so it survives death and relogging.
 */
public final class ExpeditionRecords extends SavedData {
    static final String NAME = "ascensionlib_expeditions";

    /** One player at one site. {@code beaten}: the trainers they have beaten there, by post. {@code dials}: how they left the gate console. */
    static final class Visit {
        Progress progress = Progress.NONE;
        final Set<String> beaten = new HashSet<>();
        final Set<Long> opened = new HashSet<>();        // the chests already filled for them, by place: an emptied one stays empty
        List<MeridianGate.Symbol> dials = new ArrayList<>(java.util.Collections.nCopies(MeridianGate.DIALS, MeridianGate.Symbol.POKE));
        boolean welcomed;
    }

    /** A working block: its place, its block state (as saved by the game) and its marker table. */
    record Fixture(BlockPos pos, CompoundTag state, String table) {}

    private final Map<String, Map<UUID, Visit>> visits = new HashMap<>();
    private final Map<String, Map<Long, Fixture>> fixtures = new HashMap<>();
    private final Map<String, Map<String, BlockPos>> posts = new HashMap<>();       // where each named trainer stands

    public static ExpeditionRecords get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(ExpeditionRecords::new, ExpeditionRecords::load, null), NAME);
    }

    /** The player's visit; a new one is only kept once something is changed through {@link #setDirty()}. */
    Visit visit(String site, UUID player) {
        return visits.computeIfAbsent(site, key -> new HashMap<>()).computeIfAbsent(player, key -> new Visit());
    }

    void forget(String site, UUID player) {
        var players = visits.get(site);
        if (players != null && players.remove(player) != null) setDirty();
    }

    Map<Long, Fixture> fixtures(String site) {
        return fixtures.computeIfAbsent(site, key -> new HashMap<>());
    }

    public void rememberPost(String site, String post, BlockPos pos) {
        if (!pos.equals(posts.computeIfAbsent(site, key -> new HashMap<>()).put(post, pos.immutable()))) setDirty();
    }

    public java.util.Optional<BlockPos> post(String site, String post) {
        return java.util.Optional.ofNullable(posts.getOrDefault(site, Map.of()).get(post));
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        var sites = new ListTag();
        var keys = new HashSet<>(visits.keySet());
        keys.addAll(fixtures.keySet());
        keys.addAll(posts.keySet());
        for (var key : keys) {
            var site = new CompoundTag();
            site.putString("site", key);
            var players = new ListTag();
            visits.getOrDefault(key, Map.of()).forEach((id, visit) -> {
                var entry = new CompoundTag();
                entry.putUUID("player", id);
                entry.putBoolean("welcomed", visit.welcomed);
                var marks = new CompoundTag();
                visit.progress.marks().forEach((step, found) -> marks.put(step, strings(found)));
                entry.put("marks", marks);
                entry.put("secrets", strings(visit.progress.secrets()));
                entry.put("beaten", strings(visit.beaten));
                entry.putLongArray("opened", visit.opened.stream().toList());
                entry.put("dials", strings(visit.dials.stream().map(Enum::name).toList()));
                players.add(entry);
            });
            site.put("players", players);
            var blocks = new ListTag();
            for (var fixture : fixtures.getOrDefault(key, Map.of()).values()) {
                var entry = new CompoundTag();
                entry.putLong("pos", fixture.pos().asLong());
                entry.put("state", fixture.state());
                entry.putString("table", fixture.table());
                blocks.add(entry);
            }
            site.put("fixtures", blocks);
            var homes = new CompoundTag();
            posts.getOrDefault(key, Map.of()).forEach((post, pos) -> homes.putLong(post, pos.asLong()));
            site.put("posts", homes);
            sites.add(site);
        }
        tag.put("sites", sites);
        return tag;
    }

    /** A damaged entry is dropped rather than failing the whole world's load. */
    static ExpeditionRecords load(CompoundTag tag, HolderLookup.Provider registries) {
        var records = new ExpeditionRecords();
        for (Tag rawSite : tag.getList("sites", Tag.TAG_COMPOUND)) {
            var site = (CompoundTag) rawSite;
            var key = site.getString("site");
            for (Tag raw : site.getList("players", Tag.TAG_COMPOUND)) {
                var entry = (CompoundTag) raw;
                if (!entry.hasUUID("player")) continue;
                var visit = records.visit(key, entry.getUUID("player"));
                visit.welcomed = entry.getBoolean("welcomed");
                var marks = new HashMap<String, Set<String>>();
                var saved = entry.getCompound("marks");
                for (var step : saved.getAllKeys()) marks.put(step, new HashSet<>(strings(saved, step)));
                visit.progress = new Progress(marks, new HashSet<>(strings(entry, "secrets")));
                visit.beaten.addAll(strings(entry, "beaten"));
                for (long chest : entry.getLongArray("opened")) visit.opened.add(chest);
                try {
                    var dials = strings(entry, "dials").stream().map(MeridianGate.Symbol::valueOf).toList();
                    if (dials.size() == MeridianGate.DIALS) visit.dials = new ArrayList<>(dials);
                } catch (IllegalArgumentException unknown) {
                    // the dials go back to their first symbols
                }
            }
            var homes = site.getCompound("posts");
            for (var post : homes.getAllKeys()) records.posts.computeIfAbsent(key, k -> new HashMap<>()).put(post, BlockPos.of(homes.getLong(post)));
            for (Tag raw : site.getList("fixtures", Tag.TAG_COMPOUND)) {
                var entry = (CompoundTag) raw;
                records.fixtures(key).put(entry.getLong("pos"), new Fixture(BlockPos.of(entry.getLong("pos")), entry.getCompound("state"), entry.getString("table")));
            }
        }
        return records;
    }

    private static ListTag strings(Iterable<String> values) {
        var list = new ListTag();
        for (var value : values) list.add(StringTag.valueOf(value));
        return list;
    }

    private static List<String> strings(CompoundTag from, String key) {
        var values = new ArrayList<String>();
        for (Tag value : from.getList(key, Tag.TAG_STRING)) values.add(value.getAsString());
        return values;
    }
}
