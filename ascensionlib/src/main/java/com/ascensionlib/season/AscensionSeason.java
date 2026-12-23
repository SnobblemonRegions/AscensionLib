package com.ascensionlib.season;

import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * What the other mods may ask and tell the season. They find it by reflection, so every parameter and result is a {@code java.*} type and no method
 * ever throws. With the season off (the default) every question has a quiet answer and nothing is counted; {@link #levelCap} always works.
 */
public final class AscensionSeason {
    private AscensionSeason() {}

    public static boolean enabled() { return false; }
    public static String view(UUID player) { return "{}"; }
    public static String calendar() { return "{}"; }
    public static boolean isFinaleDay() { return false; }
    public static boolean meteorsStopped() { return false; }
    public static int levelCap(UUID player) { return LevelCaps.of(player); }
    public static void count(String operationId, UUID player, String counter, String mark, int amount) {}
    /** The chapter this player is in now, from memory; "" when none. */
    public static String currentChapter(UUID player) { return ""; }
    public static boolean openChapter(UUID player, String chapter) { return false; }
    public static boolean chapterTask(String operationId, UUID player, String chapter, int amount) { return false; }
    public static String finishChapter(UUID player, String chapter) { return "{\"first\":false,\"paid\":[]}"; }
    public static String claim(UUID player, int step) { return "{\"ok\":false,\"why\":\"off\"}"; }
    public static boolean pickKeeper(UUID player, String keeper) { return false; }
    public static String choice(UUID player, String key, String value) { return ""; }
    public static void listen(BiConsumer<String, String> listener) {}
}
