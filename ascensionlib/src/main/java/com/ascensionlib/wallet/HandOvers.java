package com.ascensionlib.wallet;

import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Hands rewards over after they are safely recorded: from the next server tick on, a few milliseconds a tick, player by player. Each hand-over saves the
 * player, so forty in one tick would be a visible stop. Nothing is lost when one never runs (a logout, a stop, a crash): what is owed waits in the
 * store and is handed over at the next login.
 */
public final class HandOvers {
    private static final Logger LOG = LoggerFactory.getLogger("ascensionlib");
    private static final long BUDGET = 5_000_000L;

    private record Task(UUID player, Runnable work) {}

    private static final ConcurrentLinkedQueue<Task> NEW = new ConcurrentLinkedQueue<>();
    private static final com.ascensionlib.Seldom FAILED = new com.ascensionlib.Seldom();
    private static final PacedTasks TASKS = new PacedTasks();

    private HandOvers() {}

    /** Runs {@code work} on the server thread in a later tick. Look the player up inside: they may have left. From any thread. */
    public static void soon(UUID player, Runnable work) { NEW.add(new Task(player, work)); }

    static boolean waits(UUID player) { return TASKS.waits(player); }

    static void tick(MinecraftServer server) {
        if (!com.ascensionlib.SharedSave.tick()) return;                       // first on the disk, then in anybody's hands
        for (Task task; (task = NEW.poll()) != null; ) TASKS.add(task.player(), task.work());
        TASKS.run(BUDGET, System::nanoTime, failure -> {
            if (FAILED.now(System.nanoTime())) LOG.error("A hand-over failed; what is owed stays recorded and is tried again (said once a minute)", failure);
        });
    }

    static void clear() {
        NEW.clear();
        com.ascensionlib.SharedSave.clear();
        TASKS.clear();
    }
}
