package com.cobbleascend.domain.v1;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/**
 * Finds the parts of trees (and giant mushrooms) that no longer stand on anything: a building that is placed among trees takes their trunks away
 * and leaves the crowns hanging. Pure: the caller says what each block of a box is and removes what comes back.
 */
public final class LooseTrees {
    public enum Part {
        /** Nothing a tree could stand on: air, water, plants. */
        NOTHING,
        /** Anything solid that is not part of a tree. */
        GROUND,
        TRUNK,
        CROWN
    }

    @FunctionalInterface
    public interface Blocks {
        Part at(int x, int y, int z);
    }

    /** The part of the box that has to be free of trees. */
    @FunctionalInterface
    public interface Path {
        boolean covers(int x, int y, int z);
    }

    public record Cell(int x, int y, int z) {}

    private LooseTrees() {}

    /**
     * Every trunk and crown block of the box {@code [0, sizeX) x [0, sizeY) x [0, sizeZ)} that belongs to a group without a footing. Blocks belong together
     * when they touch, also at an edge or a corner. A group stays when one of its trunk blocks rests on {@link Part#GROUND}, or when it reaches a side
     * of the box or its bottom, because then the rest of the tree lies outside and nothing can be said about it.
     */
    public static List<Cell> find(int sizeX, int sizeY, int sizeZ, Blocks blocks) {
        return find(sizeX, sizeY, sizeZ, blocks, (x, y, z) -> false);
    }

    /**
     * As {@link #find(int, int, int, Blocks)}, but first fells every tree with a trunk block on {@code path}: all the trunk that hangs together with it
     * comes back too, and then whatever of its crown is left without a footing. A crown that has grown into a standing neighbour's stays.
     */
    public static List<Cell> find(int sizeX, int sizeY, int sizeZ, Blocks blocks, Path path) {
        var parts = new Part[sizeX * sizeY * sizeZ];
        for (int x = 0; x < sizeX; x++) {
            for (int y = 0; y < sizeY; y++) {
                for (int z = 0; z < sizeZ; z++) parts[(x * sizeY + y) * sizeZ + z] = blocks.at(x, y, z);
            }
        }
        var seen = new BitSet(parts.length);
        var loose = new ArrayList<Cell>();
        fell(sizeX, sizeY, sizeZ, parts, path, loose);
        for (int start = 0; start < parts.length; start++) {
            if (seen.get(start) || !isTree(parts[start])) continue;
            var group = new ArrayList<Cell>();
            var todo = new ArrayDeque<Integer>();
            todo.add(start);
            seen.set(start);
            boolean stays = false;
            while (!todo.isEmpty()) {
                int index = todo.poll();
                int z = index % sizeZ, y = index / sizeZ % sizeY, x = index / sizeZ / sizeY;
                group.add(new Cell(x, y, z));
                if (x == 0 || z == 0 || y == 0 || x == sizeX - 1 || z == sizeZ - 1) stays = true;
                else if (parts[index] == Part.TRUNK && parts[index - sizeZ] == Part.GROUND) stays = true;
                for (int nx = Math.max(0, x - 1); nx <= Math.min(sizeX - 1, x + 1); nx++) {
                    for (int ny = Math.max(0, y - 1); ny <= Math.min(sizeY - 1, y + 1); ny++) {
                        for (int nz = Math.max(0, z - 1); nz <= Math.min(sizeZ - 1, z + 1); nz++) {
                            int next = (nx * sizeY + ny) * sizeZ + nz;
                            if (seen.get(next) || !isTree(parts[next])) continue;
                            seen.set(next);
                            todo.add(next);
                        }
                    }
                }
            }
            if (!stays) loose.addAll(group);
        }
        return loose;
    }

    /** Takes the trunks on the path out of {@code parts} and adds them to {@code felled}. */
    private static void fell(int sizeX, int sizeY, int sizeZ, Part[] parts, Path path, List<Cell> felled) {
        var todo = new ArrayDeque<Integer>();
        for (int index = 0; index < parts.length; index++) {
            if (parts[index] == Part.TRUNK && path.covers(index / sizeZ / sizeY, index / sizeZ % sizeY, index % sizeZ)) todo.add(index);
        }
        while (!todo.isEmpty()) {
            int index = todo.poll();
            if (parts[index] != Part.TRUNK) continue;
            parts[index] = Part.NOTHING;
            int z = index % sizeZ, y = index / sizeZ % sizeY, x = index / sizeZ / sizeY;
            felled.add(new Cell(x, y, z));
            for (int nx = Math.max(0, x - 1); nx <= Math.min(sizeX - 1, x + 1); nx++) {
                for (int ny = Math.max(0, y - 1); ny <= Math.min(sizeY - 1, y + 1); ny++) {
                    for (int nz = Math.max(0, z - 1); nz <= Math.min(sizeZ - 1, z + 1); nz++) todo.add((nx * sizeY + ny) * sizeZ + nz);
                }
            }
        }
    }

    private static boolean isTree(Part part) { return part == Part.TRUNK || part == Part.CROWN; }
}
