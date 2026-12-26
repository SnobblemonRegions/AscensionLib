package com.ascensionlib.atlas;

import com.ascensionlib.AscensionApi;
import com.ascensionlib.research.RaidResearchTestCommand;
import com.cobbleascend.domain.v1.LegendRules.Legend;
import com.cobbleascend.store.ProgressionStore;
import com.cobblemon.mod.common.battles.BattleBuilder;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.Arrays;
import java.util.UUID;
import java.util.function.BiFunction;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * Test seam, only with {@code -Dascensionlib.testResearch=true}: {@code /ascendtestlegend <player> <step> [legend]}. {@code light} lights a tier III
 * star, {@code track}, {@code mark}, {@code win}, {@code star} and {@code golden} are the store's own steps, {@code go}, {@code call} and {@code callgolden} set out,
 * {@code near} walks up to the boss, {@code fight} sends the team at it, {@code free} takes a free Charter, and {@code state} says where things are.
 */
public final class LegendTestCommand {
    private LegendTestCommand() {}

    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        if (!RaidResearchTestCommand.ENABLED) return null;
        var player = Commands.argument("player", EntityArgument.player());
        step(player, "light", (who, legend) -> { store().chartAtlasStar(UUID.randomUUID(), who.getUUID(), "c1", "fire"); return "lit"; });
        step(player, "track", (who, legend) -> store().trackLegend(UUID.randomUUID(), who.getUUID(), legend).kind().name());
        step(player, "mark", (who, legend) -> { LegendRuns.trail(who.getServer(), store(), UUID.randomUUID(), who.getUUID(), "normal", 3).run(); return "marked"; });
        step(player, "win", (who, legend) -> {
            var battle = UUID.randomUUID();
            store().openLegendTry(battle, who.getUUID(), legend);
            return store().endLegendBattle(battle, true).toString();
        });
        step(player, "star", (who, legend) -> store().makeCallingStar(UUID.randomUUID(), who.getUUID(), legend, false).kind().name());
        step(player, "golden", (who, legend) -> store().makeCallingStar(UUID.randomUUID(), who.getUUID(), legend, true).kind().name());
        step(player, "go", (who, legend) -> String.valueOf(LegendRuns.go(who, legend, LegendRuns.Kind.SUPER)));
        step(player, "call", (who, legend) -> String.valueOf(LegendRuns.go(who, legend, LegendRuns.Kind.CALLING)));
        step(player, "callgolden", (who, legend) -> String.valueOf(LegendRuns.go(who, legend, LegendRuns.Kind.GOLDEN)));
        step(player, "free", (who, legend) -> { store().takeFreeCharter(UUID.randomUUID(), who.getUUID()); AtlasPortals.handOver(who, store()); return "taken"; });
        step(player, "near", (who, legend) -> String.valueOf(LegendRuns.approach(who)));
        step(player, "fight", (who, legend) -> { var body = LegendRuns.body(who); return body == null ? "nothing there" : BattleBuilder.INSTANCE.pve(who, body).getClass().getSimpleName(); });
        step(player, "state", (who, legend) -> LegendRuns.state(who.getUUID()) + "; " + store().legends(who.getUUID()).progress().get(legend) + "; undelivered " + store().undeliveredLegends(who.getUUID()).size());
        return Commands.literal("ascendtestlegend").requires(source -> source.hasPermission(2)).then(player);
    }

    private static ProgressionStore store() { return AscensionApi.store().orElseThrow(); }

    private static void step(com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, ?> player, String name, BiFunction<ServerPlayer, Legend, String> does) {
        player.then(Commands.literal(name).executes(ctx -> say(ctx.getSource(), EntityArgument.getPlayer(ctx, "player"), Legend.ORROWL, does))
                .then(Commands.argument("legend", StringArgumentType.word()).suggests((ctx, builder) -> SharedSuggestionProvider.suggest(Arrays.stream(Legend.values()).map(Legend::id), builder))
                        .executes(ctx -> say(ctx.getSource(), EntityArgument.getPlayer(ctx, "player"), Legend.of(StringArgumentType.getString(ctx, "legend")), does))));
    }

    private static int say(CommandSourceStack source, ServerPlayer player, Legend legend, BiFunction<ServerPlayer, Legend, String> does) {
        String said;
        try {
            said = legend == null ? "no such legend" : does.apply(player, legend);
        } catch (RuntimeException refused) {
            said = refused.toString();
        }
        String text = said;
        source.sendSuccess(() -> Component.literal(text), false);
        return 1;
    }
}
