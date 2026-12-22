package com.ascensionlib.atlas;

import com.ascensionlib.atlas.AtlasMap.Habitat;
import com.cobbleascend.store.ProgressionStore.PlanSeat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The party plan of the Atlas page: six places, each with a type and a habitat the player wants, and which maps have both. A map's regions are the
 * same on every copy of it, so this says nothing about a Charter that its name does not.
 */
final class PartyPlan {
    private PartyPlan() {}

    /** A place before the player has touched it: what it is for, and the habitat that suits it. */
    record Role(String name, Habitat habitat) {}

    static final List<Role> ROLES = List.of(new Role("Lead", Habitat.SWIFT), new Role("Wall", Habitat.BULWARK), new Role("Hitter", Habitat.STRIKER),
            new Role("Caster", Habitat.SAGE), new Role("Wildcard", Habitat.HYBRID), new Role("Ace", Habitat.ELDER));

    /**
     * One place as the page shows it. {@code map} and {@code region} are where to look (a map the player carries first), or empty while no type is
     * chosen or no map of that type has the habitat; {@code carried} says whether they carry a Charter there. {@code maps} are all the maps that
     * have it, and {@code habitats} those the type has anywhere (all of them while no type is chosen).
     */
    record Seat(int seat, String role, String type, String habitat, String habitatName, String map, String region, boolean carried, List<String> maps,
                List<String> habitats) {}

    private static String key(Habitat habitat) { return habitat.name().toLowerCase(Locale.ROOT); }

    private static Habitat habitat(String key) {
        for (var habitat : Habitat.values()) if (key(habitat).equals(key)) return habitat;
        return null;
    }

    /** Whether a request names a real place, type and habitat. An empty type clears the place. */
    static boolean valid(int seat, String type, String habitat) {
        return seat >= 0 && seat < ROLES.size() && habitat(habitat) != null && (type.isEmpty() || !AtlasMaps.of(type).isEmpty());
    }

    /** The maps of a type that have a region of this habitat. */
    static List<AtlasMap> maps(String type, Habitat habitat) {
        return type.isEmpty() ? List.of() : AtlasMaps.of(type).stream().filter(map -> map.regions().stream().anyMatch(r -> r.habitat() == habitat)).toList();
    }

    static List<Seat> seats(Map<Integer, PlanSeat> saved, Collection<String> carriedMaps) {
        var out = new ArrayList<Seat>();
        for (int i = 0; i < ROLES.size(); i++) {
            var role = ROLES.get(i);
            var mine = saved.get(i);
            var habitat = mine == null || habitat(mine.habitat()) == null ? role.habitat() : habitat(mine.habitat());
            String type = mine == null ? "" : mine.type();
            var maps = maps(type, habitat);
            var carried = maps.stream().filter(map -> carriedMaps.contains(map.name())).findFirst().orElse(null);
            var shown = carried != null ? carried : maps.isEmpty() ? null : maps.get(0);
            String region = shown == null ? "" : shown.regions().stream().filter(r -> r.habitat() == habitat).findFirst().orElseThrow().name();
            var offered = Arrays.stream(Habitat.values()).filter(h -> type.isEmpty() || !maps(type, h).isEmpty()).map(PartyPlan::key).toList();
            out.add(new Seat(i, role.name(), type, key(habitat), habitat.label, shown == null ? "" : shown.name(), region, carried != null,
                    maps.stream().map(AtlasMap::name).toList(), offered));
        }
        return out;
    }
}
