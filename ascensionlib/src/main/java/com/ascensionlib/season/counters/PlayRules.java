package com.ascensionlib.season.counters;

import com.cobbleascend.store.SeasonTick;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** What a catch, a win, an evolution, a level or a badge counts for. Plain facts in, counts out: no Minecraft in here. */
final class PlayRules {
    private PlayRules() {}

    /** The world's clock in a dimension that has none. */
    static final int NO_TIME = -1;
    static final int DEEP_BELOW = 0, HIGH_ABOVE = 120, UNDERDOG_LEVELS = 5, RAISE_LEVELS = 15, HUNDRED_LEVELS = 30;

    static boolean night(int time) { return time >= 13000 && time < 23000; }

    /** Day by the game's own light: the part of the day that is not {@link #night}. */
    static boolean day(int time) { return time >= 0 && !night(time); }

    /** Dawn, day, dusk or night, each at least two real minutes long; "" in a dimension without a day. */
    static String partOfDay(int time) {
        if (time < 0) return "";
        if (time >= 22000 || time < 1000) return "dawn";
        if (time < 11500) return "day";
        return time < 14000 ? "dusk" : "night";
    }

    /** One wild Pokemon caught, and where the player stood. {@code time} is 0 to 23999 or {@link #NO_TIME}. */
    record Catch(UUID player, UUID pokemon, String species, Collection<String> types, String biome, boolean snowy, int y, int time) {}

    static List<SeasonTick> caught(Catch c) {
        var out = new ArrayList<SeasonTick>();
        String id = c.pokemon().toString();
        if (night(c.time())) add(out, c.player(), "moon_night_catch", id);
        for (var type : c.types()) add(out, c.player(), "moon_all_types", type);
        add(out, c.player(), "moon_species_50", c.species());
        add(out, c.player(), "moon_species_150", c.species());
        if (c.snowy()) add(out, c.player(), "winter_snow", id);
        if (!c.biome().isEmpty()) add(out, c.player(), "winter_biomes", c.biome());
        if (c.y() < DEEP_BELOW) add(out, c.player(), "winter_high_low", "low");
        if (c.y() > HIGH_ABOVE) add(out, c.player(), "winter_high_low", "high");
        String part = partOfDay(c.time());
        if (!part.isEmpty()) add(out, c.player(), "hours_day", part);
        light(out, c.player(), "catch");
        return out;
    }

    static List<SeasonTick> evolved(UUID player, UUID pokemon, String species, String form) {
        var out = new ArrayList<SeasonTick>();
        add(out, player, "moon_evolve", pokemon + "/" + species + "/" + form);
        light(out, player, "grow");
        return out;
    }

    static List<SeasonTick> hatched(UUID player, UUID pokemon) {
        var out = new ArrayList<SeasonTick>();
        add(out, player, "moon_hatch", pokemon.toString());
        light(out, player, "grow");
        return out;
    }

    /**
     * A battle won against wild Pokemon or trainers; one against players counts for nothing and never gets here ({@link #countsAsWin}).
     * {@code fought} are the kinds that knocked something out, {@code rental} says the team was borrowed.
     */
    record Win(UUID player, Collection<String> fought, int bestLevel, Collection<Integer> beatenLevels, boolean rental) {}

    /** CobbleRaids leaves this note on the opponent of a story fight. */
    static final String STORY = "cobbleraids_story";

    /** A story fight is told to one player, not won by strength: it counts for nothing at all. */
    static boolean countsAsWin(boolean caught, boolean playerAmongLosers, boolean storyAmongLosers) { return !caught && !playerAmongLosers && !storyAmongLosers; }

    static List<SeasonTick> won(Win w) {
        var out = new ArrayList<SeasonTick>();
        out.add(new SeasonTick(w.player(), "fire_wins", "", 1));
        for (var species : w.fought()) add(out, w.player(), "fire_team", species);
        int above = 0;
        if (!w.rental() && w.bestLevel() > 0) for (int level : w.beatenLevels()) if (level >= w.bestLevel() + UNDERDOG_LEVELS) above++;
        if (above > 0) out.add(new SeasonTick(w.player(), "fire_underdog", "", above));
        light(out, w.player(), "battle");
        return out;
    }

    /** The levels one Pokemon gained with one owner. It starts again whenever somebody else has raised it in between. */
    record Growth(String owner, int gained) {
        Growth levelled(String by, int from, int to) {
            int up = Math.max(0, to - from);
            return by.equals(owner) ? new Growth(owner, Math.min(1_000_000, gained + up)) : new Growth(by, up);
        }
    }

    static List<SeasonTick> raised(UUID player, UUID pokemon, Growth growth, int level) {
        var out = new ArrayList<SeasonTick>();
        if (growth.gained() >= RAISE_LEVELS) add(out, player, "hours_raise", pokemon.toString());
        if (level >= 100 && growth.gained() >= HUNDRED_LEVELS) add(out, player, "hours_hundred", pokemon.toString());
        return out;
    }

    /** Ladder steps: 1 to 8 are badges, 9 is the Elite Four, 10 the Champion. */
    static final int ELITE = 9, CHAMPION = 10;

    /** Every step the player stands on, lowest first. A later title does not hide a missing badge. */
    static List<Integer> ladder(int gym, boolean elite, boolean champion) {
        var out = new ArrayList<Integer>();
        for (int i = 1; i <= Math.min(8, gym); i++) out.add(i);
        if (elite) out.add(ELITE);
        if (champion) out.add(CHAMPION);
        return out;
    }

    static String ladderId(int step) { return step == ELITE ? "e4" : step == CHAMPION ? "champ" : Integer.toString(step); }

    static List<SeasonTick> climbed(UUID player, int step) {
        var out = new ArrayList<SeasonTick>();
        if (step < ELITE) add(out, player, "winter_badges", Integer.toString(step));
        if (step == ELITE) add(out, player, "winter_elite", "e4");
        CounterMap.light(out, player, "badge", ladderId(step));
        return out;
    }

    /**
     * Who gets a raid counted, and who also gets it as a raid won together: a quarter of an even part, the pay's own rule, for the player and for at
     * least one other. The World Boss is not a raid.
     */
    static Map<UUID, Boolean> raid(String tier, Map<UUID, Double> shares) {
        var out = new java.util.LinkedHashMap<UUID, Boolean>();
        if ("world_boss".equals(tier)) return out;
        int n = shares.size();
        shares.forEach((player, share) -> {
            if (!com.cobbleascend.domain.v1.RaidRewardBands.tooSmall(share == null ? -1 : share, n)) out.put(player, false);
        });
        if (out.size() > 1) out.replaceAll((player, together) -> true);
        return out;
    }

    private static void add(List<SeasonTick> out, UUID player, String target, String mark) { out.add(new SeasonTick(player, target, mark, 1)); }

    private static void light(List<SeasonTick> out, UUID player, String source) { CounterMap.light(out, player, source, ""); }
}
