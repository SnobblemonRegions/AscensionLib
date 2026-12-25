package com.ascensionlib;

import com.cobbleascend.store.StoreBackups;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Keeps dated snapshots of the progression store in {@code <world>/cobbleascend/backups/}: one when the server has started, then one whenever the newest is more
 * than a day old (checked every ten minutes), and one on demand ({@code /ascend admin backup}). Only the newest {@link StoreBackups#KEEP} are kept. The copy is
 * made by SQLite on the store keeper's thread, so neither the server nor a payment waits for it, and fails closed: a failure is logged and nothing else
 * changes.
 */
public final class BackupJob {
    private static final Logger LOG = LoggerFactory.getLogger(AscensionLib.MOD_ID);
    private static final int CHECK_TICKS = 20 * 60 * 10;

    private BackupJob() {}

    static Path dir(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve(AscensionRuntime.DATA_DIRECTORY).resolve("backups");
    }

    /** Called every server tick; looks at the clock only every ten minutes. */
    public static void tick(MinecraftServer server) {
        if (server.getTickCount() % CHECK_TICKS != 0) return;
        backupIfDue(server);
    }

    /** At server start: the first snapshot of the day is taken now rather than ten minutes in. */
    public static void started(MinecraftServer server) { backupIfDue(server); }

    private static void backupIfDue(MinecraftServer server) {
        var keeper = AscensionApi.keeper().orElse(null);
        if (keeper == null) return;
        keeper.backupIfDue(dir(server), Clock.systemUTC()).whenComplete((path, failure) -> {
            if (failure != null) LOG.warn("Progression store backup failed: {}", failure.toString());
            else path.ifPresent(made -> LOG.info("Progression store backed up to {}", made));
        });
    }

    /** Takes a snapshot now, in the background. Empty when progression is disabled; a failure is logged and handed on. */
    public static Optional<CompletableFuture<Path>> now(MinecraftServer server) {
        return AscensionApi.keeper().map(keeper -> keeper.backup(dir(server), Clock.systemUTC()).whenComplete((path, failure) -> {
            if (failure != null) LOG.warn("Progression store backup failed: {}", failure.toString());
        }));
    }
}
