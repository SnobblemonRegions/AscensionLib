package com.ascensionlib.battle;

import com.cobblemon.mod.common.CobblemonEntities;
import com.cobblemon.mod.common.battles.BattleBuilder;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;

/** For operators: {@code /ascendtestboss <player> <boss> set} sets a constellation boss down ten blocks ahead, {@code fight} starts the battle with it. */
public final class BossFightCommand {
    private static final String TAG = "ascensionlib_testboss";

    private BossFightCommand() {}

    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        if (!com.ascensionlib.research.RaidResearchTestCommand.ENABLED) return null;
        return Commands.literal("ascendtestboss").requires(source -> source.hasPermission(2)).then(Commands.argument("player", EntityArgument.player())
                .then(Commands.literal("set").then(Commands.argument("boss", StringArgumentType.word()).suggests((ctx, builder) -> SharedSuggestionProvider.suggest(BossFights.names(), builder))
                        .executes(ctx -> {
                            var player = EntityArgument.getPlayer(ctx, "player");
                            var pokemon = BossFights.create(StringArgumentType.getString(ctx, "boss"));
                            if (pokemon == null) return say(ctx.getSource(), "No such boss, or its species is not installed");
                            var ahead = player.position().add(player.getLookAngle().multiply(1, 0, 1).normalize().scale(10));
                            var entity = new PokemonEntity(player.serverLevel(), pokemon, CobblemonEntities.POKEMON);
                            entity.moveTo(ahead.x, ahead.y, ahead.z, player.getYRot() + 180, 0);
                            entity.setInvulnerable(true);
                            entity.setNoAi(true);
                            entity.setPersistenceRequired();
                            entity.addTag(TAG);
                            return say(ctx.getSource(), player.serverLevel().addFreshEntity(entity) ? "Set down " + pokemon.getSpecies().getName() : "It could not be set down");
                        })))
                .then(Commands.literal("fight").executes(ctx -> {
                    var player = EntityArgument.getPlayer(ctx, "player");
                    var near = player.serverLevel().getEntitiesOfClass(PokemonEntity.class, player.getBoundingBox().inflate(48), entity -> entity.getTags().contains(TAG));
                    if (near.isEmpty()) return say(ctx.getSource(), "No test boss near");
                    return say(ctx.getSource(), BattleBuilder.INSTANCE.pve(player, near.get(0)).getClass().getSimpleName());
                })));
    }

    private static int say(CommandSourceStack source, String text) {
        source.sendSuccess(() -> Component.literal(text), false);
        return 1;
    }
}
