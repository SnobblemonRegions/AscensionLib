package com.ascensionlib.atlas;

/**
 * How often in a row a piece of an island may be tried without moving before the island counts as stuck. A tick in which it was not its turn is no try:
 * with many islands in line that is most of them. No Minecraft in here.
 */
final class Patience {
    static final int TRIES = 2400;
    private int tries;

    void moved() { tries = 0; }

    /** A piece was tried and has to wait, for the disk or the forge. */
    void stuck(String what) {
        if (++tries > TRIES) throw new IllegalStateException("Nothing has moved in " + TRIES + " tries: " + what);
    }
}
