package com.ascensionlib.arena;

import com.google.gson.annotations.SerializedName;
import com.google.gson.reflect.TypeToken;
import java.util.List;

/**
 * One gym of the League ({@code ascensionlib/arena/gyms.json}): who leads it and how well, where it is fought, its badge, and the six lent Pokemon its leader uses,
 * the last of them the leader's Ace.
 */
record Gym(String id, String name, String leader, String skin, Leads leads, String type, String badge, ArenaPitch.Place place, List<String> team) {
    /** How the leader thinks ({@link LeaderMind}). */
    enum Leads {
        @SerializedName("easy") EASY("Easy", "Never swaps out"),
        @SerializedName("medium") MEDIUM("Medium", "Swaps and plans ahead"),
        @SerializedName("hard") HARD("Hard", "Knows your whole team");

        final String word, line;

        Leads(String word, String line) {
            this.word = word;
            this.line = line;
        }
    }

    static final List<Gym> ALL = List.copyOf(LentPokemon.read("gyms.json", new TypeToken<List<Gym>>() {}));

    static Gym of(String id) { return ALL.stream().filter(gym -> gym.id.equals(id)).findFirst().orElse(null); }

    String ace() { return team.getLast(); }
}
