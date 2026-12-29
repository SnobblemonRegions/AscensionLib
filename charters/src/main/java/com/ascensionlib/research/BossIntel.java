package com.ascensionlib.research;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * What the server has seen of each raid boss species, for the Boss Dossier (decision 11): the moves it fought with (and their types), its
 * ability, nature, held item and level, how many raids against it were won and when it was last seen. Saved with the world
 * ({@code data/ascensionlib_boss_intel.dat}). Recorded from the live boss when a raid is won ({@link #observe}), so it always matches what the
 * raid definitions really field, whatever CobbleRaids or a datapack sets; the latest win replaces the build, the win count adds up.
 */
public final class BossIntel extends SavedData {
    static final String NAME = "ascensionlib_boss_intel";
    /** More moves than this are cut: a raid boss fights with four, a patched one a few more. */
    static final int MAX_MOVES = 8;

    public record Move(String name, String type) {}

    /** One species' last seen build. {@code item} is "" when it held nothing. */
    public record Entry(List<Move> moves, String ability, String nature, String item, int level, int wins, long seen) {}

    private final Map<String, Entry> bySpecies = new LinkedHashMap<>();
    /** Encounters already counted since the server started (a replayed settlement must not count a second win); the oldest drop past 512. */
    private final java.util.Set<String> counted = java.util.Collections.newSetFromMap(new LinkedHashMap<>() {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) { return size() > 512; }
    });

    public BossIntel() {}

    public static BossIntel of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(BossIntel::new, BossIntel::load, null), NAME);
    }

    /** The build seen for a species (a normalised id, "garchomp"), or null when no raid against it has been won here. */
    public Entry get(String species) { return species == null ? null : bySpecies.get(species); }

    /**
     * Records the boss of a won raid. {@code encounterId} is CobbleRaids' {@code "raid:<boss UUID>"}; the boss entity is looked up in every
     * loaded dimension (the settlement runs before CobbleRaids ends the encounter, so it is still there). If the boss is already gone, the
     * build seen before is kept and the win still counts. An encounter counts once, however often its settlement is called. Never throws.
     */
    public static void observe(MinecraftServer server, String encounterId, String species, long now) {
        try {
            if (server == null || species == null || encounterId == null || !encounterId.startsWith("raid:")) return;
            UUID uuid;
            try {
                uuid = UUID.fromString(encounterId.substring("raid:".length()));
            } catch (IllegalArgumentException notAUuid) {
                return;
            }
            Pokemon boss = null;
            for (var level : server.getAllLevels()) {
                if (level.getEntity(uuid) instanceof PokemonEntity entity) {
                    boss = entity.getPokemon();
                    break;
                }
            }
            var intel = of(server);
            if (!intel.counted.add(encounterId)) return;
            intel.record(species, boss, now);
        } catch (RuntimeException failure) {
            org.slf4j.LoggerFactory.getLogger("AscensionLib/Research").warn("Could not record the Dossier for {}: {}", encounterId, failure.toString());
        }
    }

    void record(String species, Pokemon boss, long now) {
        var before = bySpecies.get(species);
        int wins = (before == null ? 0 : before.wins()) + 1;
        if (boss == null) {
            // the boss is already gone: keep the build seen before, count the win
            bySpecies.put(species, before == null ? new Entry(List.of(), "", "", "", 0, wins, now)
                    : new Entry(before.moves(), before.ability(), before.nature(), before.item(), before.level(), wins, now));
        } else {
            var moves = new ArrayList<Move>();
            for (var move : boss.getMoveSet().getMoves()) {
                if (move == null || moves.size() >= MAX_MOVES) continue;
                moves.add(new Move(CobblemonNames.move(move.getName()), move.getType().getName().toLowerCase(Locale.ROOT)));
            }
            var held = boss.heldItem();
            String item = held == null || held.isEmpty() ? "" : CobblemonNames.of(held.getItem().getDescriptionId());
            bySpecies.put(species, new Entry(List.copyOf(moves), CobblemonNames.ability(boss.getAbility().getName()),
                    CobblemonNames.of(boss.getNature().getDisplayName()), item, boss.getLevel(), wins, now));
        }
        setDirty();
    }

    /** For tests: sets a species' entry as if a raid recorded it. */
    void put(String species, Entry entry) {
        bySpecies.put(species, entry);
        setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        var list = new ListTag();
        bySpecies.forEach((species, e) -> {
            var entry = new CompoundTag();
            entry.putString("species", species);
            var moves = new ListTag();
            for (var m : e.moves()) moves.add(StringTag.valueOf(m.type() + "|" + m.name()));
            entry.put("moves", moves);
            entry.putString("ability", e.ability());
            entry.putString("nature", e.nature());
            entry.putString("item", e.item());
            entry.putInt("level", e.level());
            entry.putInt("wins", e.wins());
            entry.putLong("seen", e.seen());
            list.add(entry);
        });
        tag.put("bosses", list);
        return tag;
    }

    static BossIntel load(CompoundTag tag, HolderLookup.Provider registries) {
        var out = new BossIntel();
        var list = tag.getList("bosses", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            var entry = list.getCompound(i);
            String species = entry.getString("species");
            if (species.isBlank()) continue;
            var moves = new ArrayList<Move>();
            var raw = entry.getList("moves", Tag.TAG_STRING);
            for (int j = 0; j < raw.size() && moves.size() < MAX_MOVES; j++) {
                String s = raw.getString(j);
                int bar = s.indexOf('|');
                if (bar > 0) moves.add(new Move(s.substring(bar + 1), s.substring(0, bar)));
            }
            out.bySpecies.put(species, new Entry(List.copyOf(moves), entry.getString("ability"), entry.getString("nature"), entry.getString("item"),
                    entry.getInt("level"), Math.max(0, entry.getInt("wins")), entry.getLong("seen")));
        }
        return out;
    }
}
