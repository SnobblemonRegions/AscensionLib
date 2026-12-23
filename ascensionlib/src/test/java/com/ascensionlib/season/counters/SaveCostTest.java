package com.ascensionlib.season.counters;

import com.cobbleascend.domain.v1.RankedRules;
import com.cobbleascend.domain.v1.SeasonDates;
import com.cobbleascend.domain.v1.SeasonRules;
import com.cobbleascend.store.ProgressionStore;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/** A measurement, not a check: what saving costs one server tick. Runs only with SEASON_COST set, in the working folder's own drive. */
@EnabledIfEnvironmentVariable(named = "SEASON_COST", matches = ".+")
class SaveCostTest {
    private static final SeasonDates DATES = SeasonDates.of(LocalDate.of(2027, 1, 4));

    @Test void measure() throws Exception {
        long began = System.nanoTime();
        for (boolean sync : new boolean[] {false, true}) for (int piece : new int[] {25, 100, 250}) {
            if (System.nanoTime() - began > 80e9) return;                       // a slow disk must not hold the build
            run(sync, "heavy", piece, 100, 100, 4);
            run(sync, "realistic", piece, 12, 25, 6);
        }
    }

    private static void run(boolean sync, String name, int piece, int catches, int wins, int rounds) throws Exception {
        var dir = Files.createTempDirectory(Path.of("build").toAbsolutePath(), "season-cost");
        try (var store = ProgressionStore.open(dir.resolve("p.db"), RankedRules.defaults(), new UUID(5, 5))) {
            if (!sync) {                                                        // what the same save costs without waiting for the disk
                var field = ProgressionStore.class.getDeclaredField("db");
                field.setAccessible(true);
                var db = (java.sql.Connection) field.get(store);
                db.rollback();
                db.setAutoCommit(true);
                try (var statement = db.createStatement()) { statement.execute("PRAGMA synchronous=NORMAL"); }
                db.setAutoCommit(false);
            }
            store.seasonClock(() -> DATES.at(DATES.start().plusDays(1).toInstant(), SeasonRules.SHARE));
            var random = new Random(3);
            var gatherer = new Gatherer(store::seasonRecord);
            var empty = new ArrayList<Long>();
            var saves = new ArrayList<Long>();
            int rows = 0;
            for (int round = 0; round < rounds; round++) {
                for (int i = 0; i < catches; i++) gatherer.add(PlayRules.caught(new PlayRules.Catch(new UUID(8, random.nextInt(100)), new UUID(random.nextLong(), 0),
                        "k" + random.nextInt(300), List.of("t" + random.nextInt(18)), "b" + random.nextInt(40), false, 64, random.nextInt(24000))));
                for (int i = 0; i < wins; i++) gatherer.add(PlayRules.won(new PlayRules.Win(new UUID(8, random.nextInt(100)), List.of("k" + random.nextInt(6)), 50,
                        List.of(50), false)));
                rows += gatherer.size();
                while (!gatherer.empty()) {
                    long start = System.nanoTime();
                    gatherer.flush(piece);
                    saves.add(System.nanoTime() - start);
                    Thread.sleep(2);
                }
                long start = System.nanoTime();
                store.seasonRecord(UUID.randomUUID(), List.of());            // one small row and the disk sync
                empty.add(System.nanoTime() - start);
            }
            Collections.sort(empty);
            var warm = new ArrayList<>(saves.subList(saves.size() / 4, saves.size()));
            Collections.sort(warm);
            System.out.printf("COST %s %-9s piece %3d: %4d rows per 15 s, %2d saves; one save middle %.1f, 95%% %.1f, most %.1f ms; empty save middle %.1f, 95%% %.1f, most %.1f ms%n",
                    sync ? "FULL  " : "NORMAL", name, piece, rows / rounds, saves.size() / rounds, at(warm, 50), at(warm, 95), at(warm, 100), at(empty, 50), at(empty, 95), at(empty, 100));
        }
        try (var files = Files.walk(dir)) { for (var file : files.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(file); }
    }

    private static double at(List<Long> sorted, int percent) { return sorted.get((sorted.size() - 1) * percent / 100) / 1e6; }
}
