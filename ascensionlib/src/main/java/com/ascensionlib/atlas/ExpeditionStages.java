package com.ascensionlib.atlas;

import com.ascensionlib.atlas.ExpeditionLayout.Bridge;
import com.ascensionlib.atlas.ExpeditionLayout.Cell;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Which bridges a map's own rule may hold shut, worked out so that nobody is ever locked out: a map in stages opens region by region from the camp,
 * and what opens each gate is always on ground already open. Pure.
 */
final class ExpeditionStages {
    /** Regions in the order they are first met from the camp, and the bridges that open with each after the first. */
    final List<Integer> order;
    private final ExpeditionLayout layout;

    ExpeditionStages(ExpeditionLayout layout) {
        this.layout = layout;
        var met = new LinkedHashSet<Integer>();
        met.add(region(new Cell(0, 0)));
        while (true) {
            var reach = reach(met);
            int next = -1, best = Integer.MAX_VALUE;
            var far = ExpeditionLayout.distances(new Cell(0, 0), layout.bridges());
            for (var link : layout.bridges())
                for (var side : List.of(link.from(), link.to())) {
                    var beyond = link.other(side);
                    if (reach.contains(side) && !met.contains(region(beyond)) && far.get(beyond) < best) {
                        best = far.get(beyond);
                        next = region(beyond);
                    }
                }
            if (next < 0) break;
            met.add(next);
        }
        this.order = List.copyOf(met);
    }

    private int region(Cell cell) { return layout.at(cell).region(); }

    /** How many gates there are: one before each region but the first. */
    int gates() { return order.size() - 1; }

    /** The bridges the {@code gate}th gate holds (0 is the first): those into its region from the regions before it. */
    List<Bridge> gate(int gate) {
        var before = new HashSet<>(order.subList(0, gate + 1));
        int here = order.get(gate + 1);
        return layout.bridges().stream().filter(b -> {
            int a = region(b.from()), c = region(b.to());
            return a == here && before.contains(c) || c == here && before.contains(a);
        }).toList();
    }

    /** The cells that can be walked to while {@code opened} gates are open. */
    Set<Cell> reach(int opened) { return reach(new HashSet<>(order.subList(0, Math.min(order.size(), opened + 1)))); }

    private Set<Cell> reach(Set<Integer> regions) {
        var links = layout.bridges().stream().filter(b -> regions.contains(region(b.from())) && regions.contains(region(b.to()))).toList();
        return new HashSet<>(ExpeditionLayout.distances(new Cell(0, 0), links).keySet());
    }

    /** Bridges enough to walk everywhere from the camp, chosen afresh each time; the rest may go without cutting anything off. */
    static Set<Bridge> tree(ExpeditionLayout layout, Random random) {
        var links = new ArrayList<>(layout.bridges());
        Collections.shuffle(links, random);
        var tree = new HashSet<Bridge>();
        var joined = new HashSet<Cell>(Set.of(new Cell(0, 0)));
        for (boolean grew = true; grew; ) {
            grew = false;
            for (var link : links)
                if (joined.contains(link.from()) != joined.contains(link.to())) {
                    joined.add(link.from());
                    joined.add(link.to());
                    tree.add(link);
                    grew = true;
                }
        }
        return tree;
    }

    /** The bridges that may be away: all but a tree, and of those a share. */
    static Set<Bridge> loose(ExpeditionLayout layout, double share, Random random) {
        var tree = tree(layout, random);
        var out = new HashSet<Bridge>();
        for (var link : layout.bridges()) if (!tree.contains(link) && random.nextDouble() < share) out.add(link);
        return out;
    }

    /** Bridges from one region to another. */
    static List<Bridge> crossings(ExpeditionLayout layout) {
        return layout.bridges().stream().filter(b -> layout.at(b.from()).region() != layout.at(b.to()).region()).toList();
    }
}
