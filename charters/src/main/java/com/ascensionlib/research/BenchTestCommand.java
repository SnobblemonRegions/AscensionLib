package com.ascensionlib.research;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * Test seam: {@code /ascendtestbench <player> <action> [json]} runs the Bench page's own handler for {@code ascension_bench_<action>} as if the
 * player's page had sent that JSON (a headless bot has no page). The handler's answer is logged by {@link BenchWeb} as {@code Bench note for ...}.
 * Exists only with {@code -Dascensionlib.testResearch=true}.
 */
public final class BenchTestCommand {
    private BenchTestCommand() {}

    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        if (!RaidResearchTestCommand.ENABLED) return null;
        return Commands.literal("ascendtestbench").requires(source -> source.hasPermission(2))
                .then(Commands.argument("player", EntityArgument.player())
                        .then(Commands.argument("action", StringArgumentType.word())
                                .executes(ctx -> run(ctx.getSource(), EntityArgument.getPlayer(ctx, "player"), StringArgumentType.getString(ctx, "action"), "{}"))
                                .then(Commands.argument("json", StringArgumentType.greedyString())
                                        .executes(ctx -> run(ctx.getSource(), EntityArgument.getPlayer(ctx, "player"),
                                                StringArgumentType.getString(ctx, "action"), StringArgumentType.getString(ctx, "json"))))));
    }

    private static int run(CommandSourceStack source, ServerPlayer player, String action, String json) {
        var handler = BenchWeb.HANDLERS.get("ascension_bench_" + action);
        if (handler == null) {
            source.sendFailure(Component.literal("No Bench action " + action));
            return 0;
        }
        JsonObject payload;
        try {
            payload = JsonParser.parseString(json).getAsJsonObject();
        } catch (RuntimeException bad) {
            source.sendFailure(Component.literal("Bad JSON"));
            return 0;
        }
        // a bot cannot read its party's UUIDs: "slot" (1-6) stands for the Pokemon in that party slot
        if (payload.has("slot")) {
            var pokemon = com.cobblemon.mod.common.Cobblemon.INSTANCE.getStorage().getParty(player).get(payload.get("slot").getAsInt() - 1);
            if (pokemon != null) payload.addProperty("pokemon", pokemon.getUuid().toString());
        }
        handler.handle(player, payload);
        return 1;
    }
}
