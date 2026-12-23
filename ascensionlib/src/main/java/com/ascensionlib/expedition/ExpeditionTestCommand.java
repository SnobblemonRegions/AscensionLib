package com.ascensionlib.expedition;

import com.ascensionlib.research.RaidResearchTestCommand;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.function.Function;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * Test seam, only under {@code -Dascensionlib.testResearch=true}: {@code /ascendtestexpedition show|forget <player>} prints or clears a player's progress at
 * the expedition they stand in; {@code things <player>} lists its working blocks; {@code idle <player> <ticks>} runs their hint clock ahead. A trainer's defeat is {@code /ascendtestgarrison win}.
 */
public final class ExpeditionTestCommand {
    private ExpeditionTestCommand() {}

    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        if (!RaidResearchTestCommand.ENABLED) return null;
        return Commands.literal("ascendtestexpedition").requires(source -> source.hasPermission(2))
                .then(on("show", ExpeditionRuntime::describe))
                .then(on("things", ExpeditionRuntime::things))
                .then(on("forget", player -> "forgot: " + ExpeditionRuntime.forget(player)))
                .then(Commands.literal("idle").then(Commands.argument("player", EntityArgument.player()).then(Commands.argument("ticks", IntegerArgumentType.integer(0, 1_000_000)).executes(ctx -> {
                    boolean done = ExpeditionRuntime.idle(EntityArgument.getPlayer(ctx, "player"), IntegerArgumentType.getInteger(ctx, "ticks"));
                    ctx.getSource().sendSuccess(() -> Component.literal("idle: " + done), false);
                    return done ? 1 : 0;
                }))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> on(String name, Function<ServerPlayer, String> action) {
        return Commands.literal(name).then(Commands.argument("player", EntityArgument.player()).executes(ctx -> {
            var text = action.apply(EntityArgument.getPlayer(ctx, "player"));
            ctx.getSource().sendSuccess(() -> Component.literal(text), false);
            return 1;
        }));
    }
}
