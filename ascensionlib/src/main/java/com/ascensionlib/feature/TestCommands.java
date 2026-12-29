package com.ascensionlib.feature;

/** Whether the commands that stand in for other mods and for waiting exist: only on a test server, with {@code -Dascensionlib.testResearch=true}. */
public final class TestCommands {
    public static final boolean ENABLED = Boolean.getBoolean("ascensionlib.testResearch");

    private TestCommands() {}
}
