package com.ascensionlib.research;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.events.pokemon.PokemonCapturedEvent;
import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.entity.pokeball.EmptyPokeBallEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.Arrays;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.LoggerFactory;

/**
 * Test seam: {@code /ascendtestserumcatch <player> <species> <iv>} creates a level 10 Pokemon of that species with every IV at {@code iv}, puts it
 * in the player's party or PC, and posts Cobblemon's own {@code POKEMON_CAPTURED} event for it, as a ball landing on a wild Pokemon would. Every
 * subscriber runs (profiles, serums), so a headless test can check that an armed serum raises the IVs once and marks the catch. The IVs are
 * reported on the next tasks, after the serum's write. Exists only with {@code -Dascensionlib.testResearch=true}.
 */
public final class SerumCaptureTestCommand {
    private SerumCaptureTestCommand() {}

    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        if (!RaidResearchTestCommand.ENABLED) return null;
        return Commands.literal("ascendtestserumcatch").requires(source -> source.hasPermission(2))
                .then(Commands.argument("player", EntityArgument.player())
                        .then(Commands.argument("species", ResourceLocationArgument.id())
                                .then(Commands.argument("iv", IntegerArgumentType.integer(0, 31))
                                        .executes(ctx -> run(ctx.getSource(), EntityArgument.getPlayer(ctx, "player"),
                                                ResourceLocationArgument.getId(ctx, "species").getPath(), IntegerArgumentType.getInteger(ctx, "iv"))))));
    }

    private static int run(CommandSourceStack source, ServerPlayer player, String species, int iv) {
        Pokemon pokemon = PokemonProperties.Companion.parse(species + " level=10").create();
        for (var stat : com.cobbleascend.domain.v1.Serums.Stat.values()) pokemon.setIV(ResearchSerums.cobblemon(stat), iv);
        var storage = Cobblemon.INSTANCE.getStorage();
        if (!storage.getParty(player).add(pokemon) && !storage.getPC(player).add(pokemon)) {
            source.sendFailure(Component.literal("No room in the party or PC."));
            return 0;
        }
        CobblemonEvents.POKEMON_CAPTURED.post(new PokemonCapturedEvent(pokemon, player, new EmptyPokeBallEntity(player.level())));
        var server = source.getServer();
        // two hops: the serum's own task was queued during the post, so this one runs after it
        server.execute(() -> server.execute(() -> {
            String line = "Test catch " + pokemon.getUuid() + " " + species + ": IVs " + Arrays.toString(ResearchSerums.ivsOf(pokemon))
                    + ", serum mark '" + pokemon.getPersistentData().getString(ResearchSerums.SERUM_KEY) + "'";
            LoggerFactory.getLogger("AscensionLib/Test").info(line);                         // the RCON reply has gone by now: the log is the report
            source.sendSuccess(() -> Component.literal(line), false);
        }));
        return 1;
    }
}
