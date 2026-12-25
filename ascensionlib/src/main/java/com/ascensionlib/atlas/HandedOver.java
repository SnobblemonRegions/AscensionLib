package com.ascensionlib.atlas;

import java.util.UUID;

/** When a legendary that was put with its player may be struck off as delivered. No Minecraft in here. */
final class HandedOver {
    private HandedOver() {}

    /**
     * As its player leaves. What is still with them is not known to be saved, so it stays due and their next login finds it there. It is only struck off
     * when they were seen to let go of it while they were here, or it now lies with somebody else. No place at all proves nothing.
     *
     * @param lies whose party or boxes the Pokemon says it is in, or null
     */
    static boolean settledOnLeaving(UUID owner, UUID lies, boolean letGo) { return lies == null ? letGo : !lies.equals(owner); }
}
