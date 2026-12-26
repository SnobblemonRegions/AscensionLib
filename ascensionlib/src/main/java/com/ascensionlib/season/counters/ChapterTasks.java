package com.ascensionlib.season.counters;

/** What moves the small task of a story chapter. No Minecraft in here. */
final class ChapterTasks {
    private ChapterTasks() {}

    /** Enough for any chapter's goal: "the other way" finishes the task in one go. */
    static final int ALL = 99;
    /** How near a party member must be for a friend's catch or win to count. */
    static final double NEAR = 48;

    enum What { CATCH, WIN, RAID, METEOR, FLOOR, CHARTER, PRESTIGE, LANTERN }

    /** {@code id} is the caught Pokemon, the battle, the raid and so on. {@code time} as in {@link PlayRules}; {@code cave} is under the ground. */
    record Deed(What what, String id, String species, int time, boolean cave) {
        static Deed other(What what, String id) { return new Deed(what, id, "", PlayRules.NO_TIME, false); }
    }

    /** {@code id} makes the operation id with the chapter and the player, so the same thing never counts twice. */
    record Task(String id, int amount) {}

    /** What this deed adds to that chapter's task, or null. */
    static Task of(String chapter, Deed deed) { return of(chapter, deed, true); }

    /** {@code lanterns} is false on a server that has none: then chapter 4 asks for the nights instead. */
    static Task of(String chapter, Deed deed, boolean lanterns) {
        boolean fight = deed.what() == What.CATCH || deed.what() == What.WIN;
        return switch (chapter) {
            case "chapter1" -> fight && (PlayRules.night(deed.time()) || deed.cave()) ? one(deed) : deed.what() == What.CHARTER ? all(deed) : null;
            case "chapter2" -> deed.what() == What.CATCH ? new Task("kind:" + deed.species(), 1) : deed.what() == What.METEOR ? all(deed) : null;
            case "chapter3" -> deed.what() == What.WIN ? one(deed) : deed.what() == What.METEOR || deed.what() == What.RAID ? all(deed) : null;
            case "chapter4" -> !lanterns && fight && (PlayRules.night(deed.time()) || deed.cave()) ? one(deed) : deed.what() == What.LANTERN ? one(deed) : deed.what() == What.FLOOR ? all(deed) : null;
            case "chapter5" -> deed.what() == What.CATCH && deed.time() >= 0 ? new Task(PlayRules.night(deed.time()) ? "night" : "day", 1)
                    : deed.what() == What.PRESTIGE ? all(deed) : null;
            default -> null;
        };
    }

    private static Task one(Deed deed) { return new Task(deed.what().name().toLowerCase(java.util.Locale.ROOT) + ":" + deed.id(), 1); }

    private static Task all(Deed deed) { return new Task(deed.what().name().toLowerCase(java.util.Locale.ROOT) + ":" + deed.id(), ALL); }
}
