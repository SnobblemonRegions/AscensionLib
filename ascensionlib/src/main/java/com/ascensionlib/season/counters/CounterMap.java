package com.ascensionlib.season.counters;

import com.cobbleascend.store.SeasonTick;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** What each counter that other code reports is worth: which challenges it moves and which Starlight it gives. No Minecraft in here. */
public final class CounterMap {
    private CounterMap() {}

    /** The challenges that open together in week 5. Nothing is counted for them before that. */
    static final Set<String> SECOND_WAVE = Set.of("moon_hatch", "moon_berries", "winter_ride", "winter_high_low", "fire_underdog", "fire_raids_25",
            "beacon_supplies", "hours_traits", "stars_make", "stars_crown");
    static final int SECOND_WAVE_WEEK = 5;

    /** Counters that arrive often: gathered for some seconds. Everything else is saved at once. */
    private static final Set<String> SMALL = Set.of("berries");

    static boolean small(String counter) { return SMALL.contains(counter); }

    /** The things to count for one report, or none for a counter nobody knows. */
    public static List<SeasonTick> map(UUID player, String counter, String mark, int amount) {
        if (player == null || counter == null || amount < 1) return List.of();
        String m = mark == null ? "" : mark;
        var out = new ArrayList<SeasonTick>();
        switch (counter) {
            case "tower_floor" -> { add(out, player, "fire_floors", m, amount); light(out, player, "floor", m); }
            case "tower_top" -> add(out, player, "fire_tower_tops", m, amount);
            case "shared_boss" -> { add(out, player, "beacon_shared", m, amount); light(out, player, "boss", m); }
            case "meteor_boss" -> add(out, player, "stars_crater", m, amount);
            case "raid" -> { add(out, player, "fire_raids_5", m, amount); add(out, player, "fire_raids_25", m, amount); light(out, player, "raid", m); }
            case "raid_together" -> add(out, player, "beacon_together", m, amount);
            case "torn_finish" -> { add(out, player, "stars_torn", m, amount); light(out, player, "charter", "torn:" + m); }
            case "prestige" -> add(out, player, "hours_prestige", m, amount);
            case "hub_mark" -> add(out, player, "winter_marks", m, amount);
            case "supply" -> add(out, player, "beacon_supplies", m, amount);
            case "berries" -> add(out, player, "moon_berries", "", amount);
            default -> { }
        }
        return out;
    }

    private static void add(List<SeasonTick> out, UUID player, String target, String mark, int amount) {
        out.add(new SeasonTick(player, target, mark, amount));
    }

    static void light(List<SeasonTick> out, UUID player, String source, String mark) { out.add(new SeasonTick(player, "light:" + source, mark, 1)); }

    /** The highest prestige rank as marks 1 to rank, so the count of marks is the highest rank reached. */
    static List<SeasonTick> prestigeRanks(UUID player, int rank) {
        var out = new ArrayList<SeasonTick>();
        for (int i = 1; i <= Math.min(rank, 1000); i++) add(out, player, "road_prestige", Integer.toString(i), 1);
        return out;
    }
}
