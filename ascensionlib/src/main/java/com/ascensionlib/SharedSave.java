package com.ascensionlib;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * One wait for the disk for everything small that many players do at the same time. What is asked for here is in the store already, written without a
 * wait, so a crash of the game loses none of it; only a power cut could, and at most the last second. Nothing is handed over before a save that is
 * due ({@link com.ascensionlib.wallet.HandOvers}). A stopping store saves by itself.
 */
public final class SharedSave {
    private static final Logger LOG = LoggerFactory.getLogger("ascensionlib");
    static final int SECOND = 20;

    /** When the next save is due. Any thread may ask. */
    static final class Due {
        private static final long NEVER = Long.MAX_VALUE;
        private long tick, at = NEVER;
        private boolean failed;

        synchronized void within(int ticks) { if (!failed) at = Math.min(at, tick + ticks); }

        /** The next tick has come: true when all that was asked for is saved, or need not be yet. */
        boolean tick(Runnable save) {
            synchronized (this) {
                tick++;
                if (tick < at) return !failed;
                at = NEVER;                                                           // before the save: what is asked for during it waits for the next
            }
            try {
                save.run();
                synchronized (this) { failed = false; }
                return true;
            } catch (RuntimeException failure) {
                synchronized (this) {
                    failed = true;
                    at = tick + SECOND;
                }
                if (SAID.now(System.nanoTime())) LOG.error("What was done last could not be saved; it is tried again every second (said once a minute)", failure);
                return false;
            }
        }

        synchronized void clear() {
            at = NEVER;
            failed = false;
        }
    }

    private static final Seldom SAID = new Seldom();
    private static final Due DUE = new Due();

    private SharedSave() {}

    /** Within a second: progress, such as a beaten wild Pokemon. */
    public static void soon() { DUE.within(SECOND); }

    /** At the end of this tick, with whatever else happened in it: a reward, or something that is over. */
    public static void now() { DUE.within(0); }

    /** Once a tick. False while something that is due could not be saved. */
    public static boolean tick() { return DUE.tick(() -> AscensionApi.store().ifPresent(com.cobbleascend.store.ProgressionStore::saveNow)); }

    public static void clear() { DUE.clear(); }
}
