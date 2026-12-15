package com.ascensionlib.research;

import com.ascensionlib.AscensionApi;
import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.events.entity.SpawnEvent;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobbleascend.domain.v1.DailyGoal;
import com.cobbleascend.domain.v1.ResearchFamilies;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The Professor's daily goal at runtime (rules in {@link DailyGoal}, counts in the store): keeps today's state ready for the boards and commands, announces
 * a goal the moment it fills (once, however many collect at the same time), and gives wild Pokemon of the boosted family their extra shiny chance as they spawn.
 */
public final class ResearchGoal {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/Goal");
    private static final int REFRESH_TICKS = 200;
    private static final Random RANDOM = new Random();
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm 'UTC'", Locale.ROOT).withZone(ZoneOffset.UTC);

    /** The state as of the last refresh; read on every wild spawn, so it never touches the database. */
    private static volatile DailyGoal.State state;
    private static volatile List<String> candidates;
    private static int ticks;

    private ResearchGoal() {}

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (++ticks % REFRESH_TICKS != 0) return;
            try {
                refresh(server);
            } catch (RuntimeException failure) {
                LOG.error("Refreshing the daily goal failed", failure);
            }
        });
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            try {
                refresh(server);
            } catch (RuntimeException failure) {
                LOG.error("Reading the daily goal at start failed", failure);
            }
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> { state = null; candidates = null; });
        CobblemonEvents.POKEMON_ENTITY_SPAWN.subscribe((Consumer<SpawnEvent<PokemonEntity>>) event -> {
            try {
                boost(event.getEntity().getPokemon());
            } catch (RuntimeException failure) {
                LOG.warn("Could not apply the daily goal's shiny boost to a spawn", failure);
            }
        });
    }

    /** Today's goal as of the last refresh (null before the first one). */
    public static DailyGoal.State current() { return state; }

    /** Reads the store, remembers the state and announces a goal that just filled. Called every ten seconds and after each collected study. */
    public static void refresh(MinecraftServer server) {
        var store = AscensionApi.store().orElse(null);
        if (store == null) return;
        var fresh = store.researchGoal(spotlightCandidates());
        state = fresh;
        if (fresh.complete() && fresh.boostActive(System.currentTimeMillis()) && store.claimGoalAnnouncement(fresh.day())) announce(server, fresh);
    }

    private static List<String> spotlightCandidates() {
        var have = candidates;
        if (have != null && !have.isEmpty()) return have;
        var ids = new java.util.TreeSet<String>();
        try {
            for (var info : com.ascensionlib.station.ReclaimerWeb.pool()) ids.add(info.family());
        } catch (RuntimeException | LinkageError failure) {
            LOG.warn("Could not list the wild families for the spotlight; every family may be chosen", failure);
        }
        if (ids.isEmpty()) ids.addAll(ResearchCatalog.get().families().keySet());
        return candidates = List.copyOf(ids);
    }

    private static void announce(MinecraftServer server, DailyGoal.State goal) {
        String family = FieldResearchRuntime.display(goal.boostFamily());
        var line = Component.literal("[Research] ").withStyle(ChatFormatting.AQUA)
                .append(Component.literal("The Professor's daily goal is complete! Wild " + family + " are " + DailyGoal.BOOST_FACTOR + "x as likely to be shiny until "
                        + CLOCK.format(Instant.ofEpochMilli(goal.boostUntilMillis())) + ".").withStyle(ChatFormatting.GREEN));
        server.getPlayerList().broadcastSystemMessage(line, false);
        LOG.info("The daily goal for day {} filled: {} is boosted until {}", goal.day(), goal.boostFamily(), Instant.ofEpochMilli(goal.boostUntilMillis()));
    }

    // ---- the shiny boost ---------------------------------------------------------------------------------------------------------------

    /** The family a wild Pokemon belongs to for research, or "" when it has none. */
    static String familyOf(Pokemon pokemon) {
        return ResearchCatalog.get().familyOf(FieldResearchRuntime.speciesOf(pokemon)).map(ResearchFamilies.Family::id).orElse("");
    }

    private static void boost(Pokemon pokemon) {
        var goal = state;
        if (goal == null || !goal.boostActive(System.currentTimeMillis())) return;
        boost(pokemon, goal, Cobblemon.INSTANCE.getConfig().getShinyRate(), RANDOM.nextDouble());
    }

    /** Gives a wild, not yet shiny Pokemon of the boosted family its extra roll; true when it turned shiny. {@code roll} is a uniform [0,1) number. */
    static boolean boost(Pokemon pokemon, DailyGoal.State goal, double baseRate, double roll) {
        if (pokemon.getOwnerUUID() != null || pokemon.getShiny()) return false;
        if (!familyOf(pokemon).equals(goal.boostFamily())) return false;
        if (!DailyGoal.boostedShiny(roll, baseRate)) return false;
        pokemon.setShiny(true);
        LOG.info("The daily goal's boost made a wild {} shiny", pokemon.getSpecies().getName());
        return true;
    }

    // ---- the lines players read --------------------------------------------------------------------------------------------------------

    /** What the board and {@code /ascend research goal} say, as plain lines: progress, spotlight and boost. */
    public static List<String> lines(DailyGoal.State goal, long now) {
        var out = new java.util.ArrayList<String>();
        out.add("Today's goal: " + goal.progress() + " / " + goal.target() + " studies (" + goal.percent() + "%)");
        if (!goal.spotlight().isEmpty()) out.add("Spotlight: " + FieldResearchRuntime.display(goal.spotlight()) + " (counts double)");
        if (goal.boostActive(now)) out.add("Boost: wild " + FieldResearchRuntime.display(goal.boostFamily()) + " " + DailyGoal.BOOST_FACTOR + "x shiny till "
                + CLOCK.format(Instant.ofEpochMilli(goal.boostUntilMillis())));
        else out.add("Prize: " + DailyGoal.BOOST_FACTOR + "x shiny for the top family");
        return out;
    }
}
