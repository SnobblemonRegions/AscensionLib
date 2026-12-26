package com.ascensionlib.battle;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import org.junit.jupiter.api.Test;

/** Stars another mod lent a wild Pokemon: read from its own note, and nothing at all for a Pokemon without one. */
class LentStarsTest {
    @Test void theNoteIsReadAsBattleEffects() {
        var stars = new ListTag();
        for (var id : List.of("on_grudge", "set_rain")) stars.add(StringTag.valueOf(id));
        var data = new CompoundTag();
        data.put("ascensionlib_lent_stars", stars);
        assertEquals(List.of("star_on_grudge", "star_set_rain"), AscensionBattles.lentStars(data).stream().map(e -> e.affixId()).toList());
    }

    @Test void anOrdinaryPokemonHasNone() {
        assertTrue(AscensionBattles.lentStars(new CompoundTag()).isEmpty());
        var other = new CompoundTag();
        other.putString("ascensionlib_lent_stars", "on_grudge");
        assertTrue(AscensionBattles.lentStars(other).isEmpty());
    }
}
