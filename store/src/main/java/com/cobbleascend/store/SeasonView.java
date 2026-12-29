package com.cobbleascend.store;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** What the store holds of a season for one player and for everyone, read in one go. */
public record SeasonView(Map<String, Integer> counts, Set<String> done, int lightToday, long lightTotal, List<Gift> gifts, Map<String, ChapterRow> chapters,
                         String chapter, int joinedWeek, World world) {

    /** {@code pool} is the light no lit lamp has used yet: the oldest dark lamp's. {@code ending} is "" until it is written. */
    public record World(Map<Integer, LampRow> lamps, long pool, Set<String> openChapters, String ending) {
        public boolean lit(int lamp) { return lamps.containsKey(lamp) && lamps.get(lamp).litAt() > 0; }
        public long goal(int lamp) { return lamps.containsKey(lamp) ? lamps.get(lamp).goal() : 0; }
        public int lampsLit() { return (int) lamps.values().stream().filter(lamp -> lamp.litAt() > 0).count(); }
        /** The oldest dark lamp, or 7 when all are lit. */
        public int next() {
            int lamp = 1;
            while (lamp <= 6 && lit(lamp)) lamp++;
            return lamp;
        }
    }

    /** {@code goal} 0: not made yet. {@code basis} is what it was made from. {@code litAt} 0: dark. */
    public record LampRow(int lamp, long goal, long basis, long litAt) {}

    /** {@code gift} is {@code step:10} for a reward of the board (then {@code item} is empty), else something with an item to hand over. */
    public record Gift(String gift, String item, int amount, boolean claimed, boolean handed) {}

    public record ChapterRow(int count, boolean done, boolean paid) {}
}
