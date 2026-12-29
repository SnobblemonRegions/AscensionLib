package com.ascensionlib.wallet;

import com.ascensionlib.mixin.PlayerListAccessor;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;

/**
 * Writes one player to the disk now, and says so when it did not happen: the game itself only logs a failed save and goes on. Whatever is recorded as
 * handed over after a save must not be recorded without one.
 */
public final class PlayerSave {
    private PlayerSave() {}

    /** @throws IllegalStateException when the player's file was not written */
    public static void now(ServerPlayer player) {
        var file = player.server.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(player.getStringUUID() + ".dat");
        proven(file, () -> ((PlayerListAccessor) player.server.getPlayerList()).ascensionlib$save(player));
    }

    /** What tells one written file from the one before. A save is a new file put in the old one's place, so its key differs where the clock is coarse. */
    private record Mark(FileTime written, long size, Object key) {
        static Mark of(Path file) {
            try {
                var is = Files.readAttributes(file, BasicFileAttributes.class);
                return new Mark(is.lastModifiedTime(), is.size(), is.fileKey());
            } catch (IOException none) {
                return null;
            }
        }
    }

    static void proven(Path file, Runnable save) {
        var before = Mark.of(file);
        save.run();
        var after = Mark.of(file);
        if (after == null || after.equals(before)) throw new IllegalStateException("The player's file " + file.getFileName() + " was not written");
    }
}
