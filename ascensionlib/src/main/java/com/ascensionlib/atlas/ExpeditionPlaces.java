package com.ascensionlib.atlas;

import com.ascensionlib.atlas.ExpeditionHunt.Spot;
import com.ascensionlib.atlas.ExpeditionLayout.Cell;
import com.ascensionlib.atlas.ExpeditionLayout.Placed;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/**
 * Who stands where on one expedition. Every place to stand is given out once, so a wild is never set down on a shrine, and the things to find are
 * kept an isle apart for as long as there are isles. Pure: positions only.
 */
final class ExpeditionPlaces {
    record Place(Placed isle, Spot spot) {
        Vec3 at(BlockPos camp) { return new Vec3(camp.getX() + spot.x() + 0.5, camp.getY() + spot.y(), camp.getZ() + spot.z() + 0.5); }

        String name() { return isle.name(); }
    }

    final ExpeditionLayout layout;
    private final Random random;
    private final Map<Cell, List<Spot>> every = new LinkedHashMap<>(), free = new LinkedHashMap<>();
    private final Map<Cell, Placed> isles = new HashMap<>();
    /** Isles that already have something to find on them. */
    private final Set<Cell> used = new HashSet<>();
    private final Map<Cell, Integer> far;

    ExpeditionPlaces(ExpeditionLayout layout, Map<String, List<Spot>> spots, Random random) {
        this.layout = layout;
        this.random = random;
        this.far = ExpeditionLayout.distances(new Cell(0, 0), layout.bridges());
        for (var placed : layout.islands()) {
            var here = ExpeditionHunt.placedSpots(placed, spots);
            isles.put(placed.cell(), placed);
            every.put(placed.cell(), List.copyOf(here));
            free.put(placed.cell(), new ArrayList<>(here));
        }
    }

    /** How many bridges from the camp; isles behind a secret bridge count as very far. */
    int far(Placed isle) { return far.getOrDefault(isle.cell(), 99); }

    /** The isles something can be put on: not the camp, not behind a secret bridge. */
    List<Placed> open() { return layout.islands().stream().filter(p -> !p.camp() && !layout.secret(p.cell()) && !free.get(p.cell()).isEmpty()).toList(); }

    /** An isle's place nearest its middle, which is then taken. Null when all of them are. */
    Place middle(Placed isle) {
        var here = free.get(isle.cell());
        int mx = isle.cell().x() * AtlasExpedition.SPACING, mz = isle.cell().z() * AtlasExpedition.SPACING;
        var spot = here.stream().min(Comparator.comparingInt(s -> (s.x() - mx) * (s.x() - mx) + (s.z() - mz) * (s.z() - mz))).orElse(null);
        return take(isle, spot);
    }

    /** How many places on an isle are free. */
    int room(Placed isle) { return free.get(isle.cell()).size(); }

    /** Any free place on an isle, which is then taken. Null when all of them are. */
    Place any(Placed isle) {
        var here = free.get(isle.cell());
        return here.isEmpty() ? null : take(isle, here.get(random.nextInt(here.size())));
    }

    /** Somewhere on an isle for a wild that moves there: a free place if there is one, else one already in use. It stays free. */
    Place stop(Placed isle) {
        var here = free.get(isle.cell()).isEmpty() ? every.get(isle.cell()) : free.get(isle.cell());
        return here.isEmpty() ? null : new Place(isle, here.get(random.nextInt(here.size())));
    }

    private Place take(Placed isle, Spot spot) {
        if (spot == null) return null;
        free.get(isle.cell()).remove(spot);
        return new Place(isle, spot);
    }

    /**
     * Up to {@code count} things to find, one to an isle, at the middle of each: on isles with nothing on them yet while there are any, and landmarks
     * before wild isles when {@code landmarks}.
     */
    List<Place> spread(int count, boolean landmarks, Predicate<Placed> where) {
        var open = new ArrayList<>(open().stream().filter(where).toList());
        Collections.shuffle(open, random);
        open.sort(Comparator.comparingInt((Placed p) -> used.contains(p.cell()) ? 1 : 0).thenComparingInt(p -> landmarks && p.wild() ? 1 : 0));
        var out = new ArrayList<Place>();
        for (var isle : open) {
            if (out.size() == count) break;
            var place = middle(isle);
            used.add(isle.cell());
            out.add(place);
        }
        return out;
    }

    Place one(boolean landmark, Predicate<Placed> where) {
        var found = spread(1, landmark, where);
        return found.isEmpty() ? null : found.get(0);
    }

    /** Places for a crowd: each isle has one before any has two. {@code weight} says how crowded a region is, 1 being usual. */
    List<Place> crowd(int count, double[] weight) {
        var queues = new ArrayList<List<Place>>();
        for (var entry : free.entrySet()) {
            var isle = isles.get(entry.getKey());
            if (layout.secret(isle.cell()) || entry.getValue().isEmpty()) continue;
            var here = new ArrayList<Place>();
            for (var spot : entry.getValue()) here.add(new Place(isle, spot));
            Collections.shuffle(here, random);
            queues.add(here);
        }
        var out = new ArrayList<Place>();
        for (int round = 0; out.size() < count && round < 40; round++) {
            Collections.shuffle(queues, random);
            for (var queue : queues) {
                if (queue.isEmpty() || out.size() == count) continue;
                double crowded = weight[queue.get(0).isle().region()];
                if (random.nextDouble() >= crowded) continue;                          // below 1 an isle is passed over now and then
                for (int i = 0; i < Math.max(1, (int) crowded) && !queue.isEmpty() && out.size() < count; i++) {
                    var place = queue.remove(queue.size() - 1);
                    free.get(place.isle().cell()).remove(place.spot());
                    out.add(place);
                }
            }
        }
        return out;
    }

    /** An isle's neighbours over standing or fallen bridges, never one behind a secret bridge. */
    List<Placed> beside(Placed isle) {
        return layout.bridges().stream().filter(b -> b.touches(isle.cell())).map(b -> isles.get(b.other(isle.cell())))
                .filter(p -> !p.camp() && !layout.secret(p.cell()) && !every.get(p.cell()).isEmpty()).toList();
    }

    Placed isle(Cell cell) { return isles.get(cell); }

    /** The isle whose ground this is, by position relative to the camp, or null between isles. */
    Placed under(double x, double z) {
        var cell = new Cell((int) Math.round(x / AtlasExpedition.SPACING), (int) Math.round(z / AtlasExpedition.SPACING));
        var isle = isles.get(cell);
        double dx = x - cell.x() * AtlasExpedition.SPACING, dz = z - cell.z() * AtlasExpedition.SPACING;
        return isle != null && dx * dx + dz * dz <= 26 * 26 ? isle : null;
    }
}
