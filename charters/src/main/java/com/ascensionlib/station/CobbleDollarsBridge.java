package com.ascensionlib.station;

import java.lang.reflect.Method;
import java.math.BigInteger;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.entity.player.Player;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Pays CobbleDollars when that mod is installed. CobbleDollars is all-rights-reserved, so the library neither compiles against it nor ships it: its
 * public {@code PlayerExtensionKt.earnCobbleDollars(Player, BigInteger, boolean)} is found by reflection once, by parameter types (the Player class is
 * whatever the running game calls it, so this works under any mappings). Missing mod or a changed signature: {@link #available()} is false, the Altar
 * offers no CobbleDollars prizes, and nothing fails.
 */
final class CobbleDollarsBridge {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/CobbleDollars");
    private static final String MOD = "cobbledollars";
    private static final String OWNER = "fr.harmex.cobbledollars.common.utils.extensions.PlayerExtensionKt";

    private static volatile boolean resolved;
    private static Method earn;

    private CobbleDollarsBridge() {}

    static boolean available() { return method() != null; }

    private static Method method() {
        if (resolved) return earn;
        synchronized (CobbleDollarsBridge.class) {
            if (resolved) return earn;
            try {
                if (FabricLoader.getInstance().isModLoaded(MOD)) {
                    earn = Class.forName(OWNER).getMethod("earnCobbleDollars", Player.class, BigInteger.class, boolean.class);
                    LOG.info("CobbleDollars found: the Wager Altar can pay CobbleDollars.");
                }
            } catch (ReflectiveOperationException | LinkageError missing) {
                earn = null;
                LOG.warn("CobbleDollars is installed but its earnCobbleDollars could not be found; the Wager Altar pays no CobbleDollars.", missing);
            }
            resolved = true;
            return earn;
        }
    }

    /** Adds {@code amount} to the player's CobbleDollars (no multiplier). False when it could not be paid now. */
    static boolean pay(Player player, long amount) {
        var m = method();
        if (m == null || amount <= 0) return false;
        try {
            Object ok = m.invoke(null, player, BigInteger.valueOf(amount), false);
            return !(ok instanceof Boolean b) || b;
        } catch (ReflectiveOperationException | RuntimeException failure) {
            LOG.error("Paying {} CobbleDollars to {} failed", amount, player.getGameProfile().getName(), failure);
            return false;
        }
    }
}
