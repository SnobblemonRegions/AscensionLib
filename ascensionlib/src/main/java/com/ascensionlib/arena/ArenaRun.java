package com.ascensionlib.arena;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.random.RandomGenerator;

/**
 * One try at the Gym League: bring an Ace, settle its move, keep five lent Pokemon out of three packs, beat every gym before the hearts are gone. Only the rules are here, so they
 * can be tested without a server; it is saved as it stands after every step, so closing the page or losing the connection never deals a new pack.
 */
final class ArenaRun {
    enum Stage { ACE, MOVE, DRAFT, GYMS, WON, OVER }

    static final int PACK = 5;
    /** How many to keep from each pack. */
    static final List<Integer> KEEP = List.of(2, 2, 1);
    /** In a hundred cards, how many are of each rarity. */
    private static final int COMMON = 45, UNCOMMON = 25, RARE = 18, EPIC = 9;
    /** The team slot of the player's own Pokemon, among the species ids of the lent ones. */
    static final String ACE = "ace";
    private static final Gson GSON = new Gson();

    Stage stage = Stage.ACE;
    int hearts, mostHearts;
    /** The Ace: which Pokemon it is, and what it looked like when chosen. */
    String ace = "", aceSpecies = "", aceName = "", aceSprite = "";
    int pack;
    List<String> cards = new ArrayList<>(), marked = new ArrayList<>(), team = new ArrayList<>(), beaten = new ArrayList<>();
    /** Every species a pack has shown, so none comes twice. */
    List<String> seen = new ArrayList<>();
    /** Who goes out first: {@link #ACE} or a species of the team. */
    String lead = ACE;
    int fights;

    static ArenaRun start(int hearts) {
        var run = new ArenaRun();
        run.hearts = run.mostHearts = hearts;
        return run;
    }

    String save() { return GSON.toJson(this); }

    /** The saved run, or null when there is none or it no longer fits the lent Pokemon and gyms there are. */
    static ArenaRun load(String text) {
        if (text == null || text.isEmpty()) return null;
        try {
            var run = GSON.fromJson(text, ArenaRun.class);
            return run != null && run.sound() ? run : null;
        } catch (JsonParseException unreadable) {
            return null;
        }
    }

    private boolean sound() {
        if (stage == null || hearts < 0 || hearts > mostHearts || cards == null || marked == null || team == null || beaten == null || seen == null || lead == null) return false;
        for (var list : List.of(cards, team)) for (String species : list) if (LentPokemon.of(species) == null) return false;
        for (String gym : beaten) if (Gym.of(gym) == null) return false;
        return switch (stage) {
            case ACE, MOVE -> true;
            case DRAFT -> pack >= 0 && pack < KEEP.size() && cards.size() == PACK && team.size() == kept(pack) && cards.containsAll(marked);
            case GYMS -> team.size() == kept(KEEP.size()) && hearts > 0;
            case WON, OVER -> true;
        };
    }

    private static int kept(int packs) { return KEEP.stream().limit(packs).mapToInt(Integer::intValue).sum(); }

    boolean finished() { return stage == Stage.WON || stage == Stage.OVER; }

    /** Chooses the Ace. Later in the run it only replaces one that is gone. */
    void bring(String id, String species, String name, String sprite) {
        ace = id;
        aceSpecies = species;
        aceName = name;
        aceSprite = sprite;
        if (stage == Stage.ACE) stage = Stage.MOVE;
    }

    /** Back to choosing the Ace, while no card has been shown. */
    void anotherAce() { if (stage == Stage.MOVE) stage = Stage.ACE; }

    /** The Ace and its move are settled from here on. The first cards are only dealt now, so that nobody makes a move to go with them. */
    void draft(RandomGenerator random) {
        if (stage != Stage.MOVE) return;
        stage = Stage.DRAFT;
        deal(random);
    }

    /** Whether the Ace's move can still change. */
    boolean settled() { return stage == Stage.DRAFT || stage == Stage.GYMS; }

    private void deal(RandomGenerator random) {
        cards = new ArrayList<>();
        marked = new ArrayList<>();
        var taken = new HashSet<>(seen);
        taken.add(aceSpecies);
        while (cards.size() < PACK) {
            int roll = random.nextInt(100);
            String rarity = roll < COMMON ? "common" : roll < COMMON + UNCOMMON ? "uncommon" : roll < COMMON + UNCOMMON + RARE ? "rare"
                    : roll < COMMON + UNCOMMON + RARE + EPIC ? "epic" : "legendary";
            var able = LentPokemon.all().stream().filter(one -> one.rarity().equals(rarity) && !taken.contains(one.species())).toList();
            if (able.isEmpty()) continue;
            String species = able.get(random.nextInt(able.size())).species();
            taken.add(species);
            cards.add(species);
        }
        seen.addAll(cards);
    }

    int keeps() { return KEEP.get(Math.min(pack, KEEP.size() - 1)); }

    /** Marks a card or takes the mark off. One too many replaces the oldest mark. */
    void mark(String species) {
        if (stage != Stage.DRAFT || !cards.contains(species) || marked.remove(species)) return;
        marked.add(species);
        if (marked.size() > keeps()) marked.removeFirst();
    }

    /** Takes the marked cards into the team and deals the next pack. */
    boolean keep(RandomGenerator random) {
        if (stage != Stage.DRAFT || marked.size() != keeps()) return false;
        team.addAll(marked);
        if (++pack < KEEP.size()) deal(random);
        else {
            stage = Stage.GYMS;
            cards = new ArrayList<>();
            marked = new ArrayList<>();
        }
        return true;
    }

    void lead(String slot) { if (stage == Stage.GYMS && (slot.equals(ACE) || team.contains(slot))) lead = slot; }

    /** The six slots in the order they go out: the lead, then the others as they stand. */
    List<String> order() {
        var out = new ArrayList<String>();
        out.add(ACE);
        out.addAll(team);
        if (out.remove(lead)) out.addFirst(lead);
        return out;
    }

    boolean open(String gym) { return stage == Stage.GYMS && Gym.of(gym) != null && !beaten.contains(gym); }

    void won(String gym) {
        if (!open(gym)) return;
        fights++;
        beaten.add(gym);
        if (beaten.size() == Gym.ALL.size()) stage = Stage.WON;
    }

    void lost() {
        if (stage != Stage.GYMS) return;
        fights++;
        if (--hearts <= 0) stage = Stage.OVER;
    }
}
