package com.ascensionlib.arena;

import com.ascensionlib.signature.AceMoves;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

/** {@code /arena}: there and back. {@code /arena rebuild} is for staff and mends the island. */
public final class ArenaCommands {
    private ArenaCommands() {}

    /** Everything of The Arena. Call once. */
    public static void register() {
        ArenaWorld.register();
        ArenaFight.register();
        BattleStages.register();
        ArenaWeb.register();
        for (var gym : Gym.ALL) AceMoves.house(gym.move().name(), gym.move().spec(), gym.script());
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> dispatcher.register(Commands.literal("arena")
                .executes(ctx -> {
                    ArenaWorld.enter(ctx.getSource().getPlayerOrException());
                    return 1;
                })
                .then(Commands.literal("leave").executes(ctx -> {
                    ArenaWorld.leave(ctx.getSource().getPlayerOrException());
                    return 1;
                }))
                .then(Commands.literal("rebuild").requires(source -> source.hasPermission(2)).executes(ctx -> {
                    ArenaWorld.raise();
                    ctx.getSource().sendSuccess(() -> Component.literal("The island is being mended."), true);
                    return 1;
                }))));
    }
}
