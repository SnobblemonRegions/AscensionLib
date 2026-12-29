package com.ascensionlib.arena;

import com.cobblemon.mod.common.api.Priority;
import com.cobblemon.mod.common.api.abilities.Abilities;
import com.cobblemon.mod.common.api.moves.Moves;
import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.api.pokemon.stats.Stats;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * A Pokemon The Arena lends for a run: one ready-made set per species, all level {@value #LEVEL}. The 136 sets are the rental sets of CobbleTowers, copied so
 * that this mod works without it ({@code ascensionlib/arena/lent.json}).
 */
record LentPokemon(String species, String rarity, String role, List<String> types, String ability, String nature, List<Integer> evs, String item, List<String> moves) {
    static final int LEVEL = 50;
    private static final Stats[] ORDER = {Stats.HP, Stats.ATTACK, Stats.DEFENCE, Stats.SPECIAL_ATTACK, Stats.SPECIAL_DEFENCE, Stats.SPEED};
    private static final Map<String, LentPokemon> ALL = load();

    static LentPokemon of(String species) { return ALL.get(species); }

    static List<LentPokemon> all() { return List.copyOf(ALL.values()); }

    static <T> List<T> read(String file, TypeToken<List<T>> type) {
        try (var in = LentPokemon.class.getResourceAsStream("/ascensionlib/arena/" + file)) {
            return new Gson().fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), type);
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
    }

    private static Map<String, LentPokemon> load() {
        var out = new LinkedHashMap<String, LentPokemon>();
        for (var one : read("lent.json", new TypeToken<List<LentPokemon>>() {})) out.put(one.species, one);
        return out;
    }

    /** What it is good at, in two or three words for its card. */
    String word() {
        if (role.contains("hazard")) return "Sets traps";
        if (role.contains("heal") || role.contains("support") || role.contains("screen")) return "Helps the team";
        if (role.contains("wall") || role.contains("pivot") || role.contains("defensive")) return "Hard to beat";
        if (role.contains("sweeper")) return "Gets stronger";
        if (role.contains("fast") || role.contains("priority") || role.contains("revenge")) return "Very fast";
        if (role.contains("bulky")) return "Tough";
        return "Hits hard";
    }

    /** A fresh one. It belongs to nobody and is never put in a party or a PC. */
    Pokemon make() {
        var pokemon = PokemonProperties.Companion.parse(species + " level=" + LEVEL + " nature=" + nature + " shiny=no").create();
        for (var stat : ORDER) {
            pokemon.setIV(stat, 31);
            pokemon.setEV(stat, 0);
        }
        for (int i = 0; i < ORDER.length; i++) pokemon.setEV(ORDER[i], evs.get(i));
        var template = Abilities.INSTANCE.get(ability);
        if (template != null) pokemon.updateAbility(template.create(true, Priority.LOWEST));
        pokemon.getMoveSet().clear();
        for (String move : moves) {
            var known = Moves.getByName(move);
            if (known != null) pokemon.getMoveSet().add(known.create());
        }
        if (!item.isEmpty()) pokemon.swapHeldItem(new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(item))), false, false);
        pokemon.heal();
        return pokemon;
    }
}
