package com.cobbleascend.domain.v1;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.random.RandomGenerator;

/**
 * The names a signature move can have: one word from each list. The game client shows a move's name by looking up a translation key made from its id, so every
 * possible name has to be in the server's resource pack beforehand; two lists give thousands of names, none of them rude, without a client update.
 * Adding words is safe. Never remove or respell one: moves already named with it would show a raw key.
 */
public final class SignatureNames {
    private SignatureNames() {}

    public static final List<String> FIRST = List.of(("Abyssal Amber Ancient Arcane Ashen Astral Azure Blazing Blighted Boundless Bramble Bright Broken Burning Celestial Cinder Clockwork Cobalt "
            + "Crimson Crystal Cursed Dawn Dire Dread Dusk Echoing Ember Emerald Endless Eternal Falling Feral Final Flicker Forgotten Frozen Gilded Glacial Gloom Golden Grave Hallowed Haunted "
            + "Hollow Howling Infernal Iron Ivory Jade Lost Lucky Lunar Midnight Mirage Molten Moonlit Mystic Nebula Night Noble Obsidian Ocean Onyx Pale Phantom Prism Quick Radiant Raging Razing "
            + "Restless Rising Roaring Royal Ruby Runic Sacred Sapphire Savage Scarlet Secret Shattered Silent Silver Solar Solemn Spectral Stellar Storm Sunken Tidal Titan Twilight Umbral Venom "
            + "Verdant Violet Wandering Wicked Wild Winter Zenith").split(" "));
    public static final List<String> SECOND = List.of(("Anthem Arc Ascent Barrage Bastion Beacon Bite Blitz Bloom Breaker Breath Burst Cage Call Cascade Chime Claw Comet Coil Collapse Crash Crescent "
            + "Crown Current Cutter Cyclone Descent Dirge Dive Drive Echo Eclipse Edge Embrace Eruption Fang Fist Flare Flurry Force Fury Gale Garden Gaze Guard Hammer Harvest Hymn Impact Judgment "
            + "Kick Lance Lash Lullaby Maelstrom Mantle Meteor Mirror Needle Nova Oath Omen Orbit Parade Piercer Pillar Pulse Quake Rain Rebellion Reckoning Requiem Riot Ritual Roar Rush Scythe "
            + "Serenade Shard Shot Shroud Sigil Slam Song Spear Spike Spiral Sting Strike Surge Tempest Thorn Tide Tomb Trick Vortex Wail Waltz Ward Wave Whirl Wing Wrath").split(" "));

    /** Pairs that are official moves (Cobblemon 1.8.2's own list was checked). */
    private static final Set<String> OFFICIAL = Set.of("Astral Barrage", "Dire Claw", "Glacial Lance", "Infernal Parade", "Noble Roar", "Phantom Force", "Quick Guard", "Raging Fury");

    /** Moves of The Arena's gym leaders. Their words are in neither list, so no player's move can have one of these names. */
    public static final List<String> HOUSE = List.of("Jungle Encore", "Whiteout Stampede", "Caldera Comet");

    /** Two different pairs, or a pair and an official move, may never share an id; built once and checked by the tests. */
    private static final Map<String, String> BY_ID = byId();

    private static Map<String, String> byId() {
        var out = new HashMap<String, String>();
        for (var a : FIRST) for (var b : SECOND) if (!a.equals(b) && !OFFICIAL.contains(a + " " + b)) out.putIfAbsent(id(a + " " + b), a + " " + b);
        return Map.copyOf(out);
    }

    /** The move id of a name: letters only, lower case, as the simulator and the client both make it. */
    public static String id(String name) { return name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", ""); }

    public static boolean valid(String name) { return name != null && (name.equals(BY_ID.get(id(name))) || HOUSE.contains(name)); }

    /** The proper spelling of what a player typed ("ember  NOVA"), or null when it is not one of the names. */
    public static String find(String typed) { return typed == null ? null : BY_ID.get(id(typed)); }

    /** Every id and its name, for the resource pack. */
    public static Map<String, String> all() {
        var out = new HashMap<>(BY_ID);
        for (var name : HOUSE) out.put(id(name), name);
        return out;
    }

    /** Up to {@code most} free names for what has been typed so far: names starting with it, then names containing its words. Empty text suggests a mix. */
    public static List<String> suggest(String typed, int most, Predicate<String> free, RandomGenerator random) {
        String q = typed == null ? "" : typed.strip().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
        var out = new ArrayList<String>();
        if (!q.isEmpty()) {
            String[] w = q.split(" ");
            for (int pass = 0; pass < 2; pass++)
                for (var a : FIRST) for (var b : SECOND) {
                    if (out.size() >= most) return out;
                    String name = a + " " + b, low = name.toLowerCase(Locale.ROOT);
                    boolean hit = pass == 0 ? low.startsWith(q) : java.util.Arrays.stream(w).allMatch(low::contains);
                    if (hit && valid(name) && !out.contains(name) && free.test(name)) out.add(name);
                }
            return out;
        }
        for (int tries = 0; tries < 200 && out.size() < most; tries++) {
            String name = FIRST.get(random.nextInt(FIRST.size())) + " " + SECOND.get(random.nextInt(SECOND.size()));
            if (valid(name) && !out.contains(name) && free.test(name)) out.add(name);
        }
        return out;
    }
}
