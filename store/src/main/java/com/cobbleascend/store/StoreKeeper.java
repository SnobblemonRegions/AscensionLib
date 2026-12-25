package com.cobbleascend.store;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.util.Optional;
import java.util.Properties;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * The slow disk work of a running store, on one thread of its own with connections of its own: writing the log back into the database file once a minute
 * (otherwise some player's commit would do it), and the snapshots. Neither blocks a commit. If this thread ever stops, SQLite's own limit in
 * {@link ProgressionStore#open} takes over.
 */
public final class StoreKeeper implements AutoCloseable {
    private final ProgressionStore store;
    private final Consumer<String> problems;
    private final ScheduledExecutorService thread = Executors.newSingleThreadScheduledExecutor(task -> {
        var made = new Thread(task, "ascensionlib-store-keeper");
        made.setDaemon(true);
        made.setPriority(Thread.MIN_PRIORITY);
        return made;
    });
    private Connection connection;
    /** Touched on the thread only: whether the leftovers of an earlier run are gone. */
    private boolean tidied;

    public StoreKeeper(ProgressionStore store, Consumer<String> problems) {
        this.store = store;
        this.problems = problems;
    }

    public StoreKeeper start(long seconds) {
        thread.scheduleWithFixedDelay(this::writeBack, seconds, seconds, TimeUnit.SECONDS);
        return this;
    }

    /** Writes back what it can without making anybody wait. Returns the pages still only in the log, or -1 when it failed. */
    private int writeBack() {
        try {
            if (connection == null) connection = new org.sqlite.JDBC().connect("jdbc:sqlite:" + store.file().toAbsolutePath(), new Properties());
            try (var statement = connection.createStatement(); var rows = statement.executeQuery("PRAGMA wal_checkpoint(PASSIVE)")) {
                return rows.next() ? rows.getInt(2) - rows.getInt(3) : -1;
            }
        } catch (SQLException | RuntimeException failure) {
            problems.accept("Writing the progression log back failed; it is tried again: " + failure);
            return -1;
        }
    }

    CompletableFuture<Integer> writeBackNow() { return CompletableFuture.supplyAsync(this::writeBack, thread); }

    /** A snapshot now. */
    public CompletableFuture<Path> backup(Path dir, Clock clock) {
        return CompletableFuture.supplyAsync(() -> StoreBackups.backup(store, dir, clock), thread);
    }

    /** A snapshot if one is due. The first call also clears away what a killed server left half made. */
    public CompletableFuture<Optional<Path>> backupIfDue(Path dir, Clock clock) {
        return CompletableFuture.supplyAsync(() -> {
            if (!tidied) StoreBackups.tidy(dir);
            tidied = true;
            return StoreBackups.backupIfDue(store, dir, clock);
        }, thread);
    }

    /** Before the store closes. A snapshot under way gets a moment to finish; a cut one never bears a snapshot's name. */
    @Override public void close() {
        thread.shutdownNow();
        try {
            if (!thread.awaitTermination(15, TimeUnit.SECONDS)) problems.accept("A progression snapshot was still running at shutdown and is dropped");
            else if (connection != null) connection.close();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (SQLException ignored) {
            // it held nothing
        }
    }
}
