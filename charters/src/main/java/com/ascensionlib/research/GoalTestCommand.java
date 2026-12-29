package com.ascensionlib.research;

import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;

/**
 * Test seam for the daily goal, only under {@code -Dascensionlib.testResearch=true}:
 * <ul>
 *   <li>{@code /ascendtestgoal state} prints today's goal as the board shows it.</li>
 *   <li>{@code /ascendtestgoal roll <species> <count> <baseRate>} makes {@code count} wild Pokemon of that species (never added to the world) and gives each the boost's extra
 *       roll against the current boost, with Cobblemon's shiny rate replaced by {@code baseRate} so a small test shows the effect. It reports how many turned shiny.</li>
 * </ul>
 */
public final class GoalTestCommand {
    private GoalTestCommand() {}

    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        if (!RaidResearchTestCommand.ENABLED) return null;
        return Commands.literal("ascendtestgoal").requires(source -> source.hasPermission(2))
                .then(Commands.literal("state").executes(ctx -> state(ctx.getSource())))
                .then(Commands.literal("roll").then(Commands.argument("species", ResourceLocationArgument.id())
                        .then(Commands.argument("count", IntegerArgumentType.integer(1, 5000))
                                .then(Commands.argument("baseRate", DoubleArgumentType.doubleArg(1.0, 100000.0))
                                        .executes(ctx -> roll(ctx.getSource(), ResourceLocationArgument.getId(ctx, "species").getPath(),
                                                IntegerArgumentType.getInteger(ctx, "count"), DoubleArgumentType.getDouble(ctx, "baseRate")))))));
    }

    private static int state(CommandSourceStack source) {
        var goal = ResearchGoal.current();
        if (goal == null) {
            source.sendFailure(Component.literal("No goal yet."));
            return 0;
        }
        String line = "Goal day " + goal.day() + " target " + goal.target() + " progress " + goal.progress() + " spotlight " + goal.spotlight() + " complete " + goal.complete()
                + " boost " + (goal.boostActive(System.currentTimeMillis()) ? goal.boostFamily() : "none");
        source.sendSuccess(() -> Component.literal(line), false);
        return 1;
    }

    private static int roll(CommandSourceStack source, String species, int count, double baseRate) {
        var goal = ResearchGoal.current();
        if (goal == null) {
            source.sendFailure(Component.literal("No goal yet."));
            return 0;
        }
        int shiny = 0;
        var random = new java.util.Random(11);
        for (int i = 0; i < count; i++) {
            var pokemon = PokemonProperties.Companion.parse(species + " level=10").create();
            pokemon.setShiny(false);
            if (ResearchGoal.boost(pokemon, goal, baseRate, random.nextDouble())) shiny++;
        }
        int hits = shiny;
        String line = "Rolled " + count + " wild " + species + " (family " + ResearchGoal.familyOf(PokemonProperties.Companion.parse(species + " level=10").create())
                + ") against boost " + (goal.boostActive(System.currentTimeMillis()) ? goal.boostFamily() : "none") + ": " + hits + " shiny";
        source.sendSuccess(() -> Component.literal(line), false);
        return hits;
    }
}
