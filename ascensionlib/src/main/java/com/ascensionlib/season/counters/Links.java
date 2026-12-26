package com.ascensionlib.season.counters;

import java.lang.reflect.Method;
import java.util.List;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** The two other mods the counters talk to, found once by reflection. A missing mod means no party, no rental team and no hints. */
final class Links {
    private static final Logger LOG = LoggerFactory.getLogger("ascensionlib");

    private Links() {}

    private static final Link MEMBERS = new Link("com.cobbletowers.season.PartyLookup", "members", UUID.class);
    private static final Link RENTAL = new Link("com.cobbletowers.season.PartyLookup", "rental", UUID.class);
    private static final Link POST = new Link("net.snobblemon.server.season.SeasonFacts", "post", ServerPlayer.class, String.class, String.class);

    /** The player's party with the player in it, or empty. */
    static List<?> party(UUID player) { return MEMBERS.call(player) instanceof List<?> members ? members : List.of(); }

    static boolean rental(UUID player) { return Boolean.TRUE.equals(RENTAL.call(player)); }

    static boolean canPost() { return POST.found(); }

    static void post(ServerPlayer player, String fact, String json) { POST.call(player, fact, json); }

    private static final class Link {
        private final String owner, name;
        private final Class<?>[] parameters;
        private boolean looked, warned;
        private Method method;

        Link(String owner, String name, Class<?>... parameters) {
            this.owner = owner;
            this.name = name;
            this.parameters = parameters;
        }

        boolean found() {
            if (!looked) {
                looked = true;
                try {
                    method = Class.forName(owner).getMethod(name, parameters);
                } catch (ClassNotFoundException absent) {
                    // a server without that mod
                } catch (ReflectiveOperationException | LinkageError older) {
                    LOG.warn("{}.{} is not as expected, so that mod may be older than this one; the season goes on without it", owner, name, older);
                }
            }
            return method != null;
        }

        Object call(Object... arguments) {
            if (!found()) return null;
            try {
                return method.invoke(null, arguments);
            } catch (ReflectiveOperationException | RuntimeException failure) {
                if (!warned) LOG.warn("{}.{} failed; the season goes on without it", owner, name, failure);
                warned = true;
                return null;
            }
        }
    }
}
