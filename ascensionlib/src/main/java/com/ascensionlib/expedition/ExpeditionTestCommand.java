package com.ascensionlib.expedition;

import com.ascensionlib.research.RaidResearchTestCommand;
import com.ascensionlib.worldgen.OpenGround;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.ArrayList;
import java.util.TreeMap;
import java.util.function.Function;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.Structure;

/**
 * Test seam, only under {@code -Dascensionlib.testResearch=true}: {@code /ascendtestplace show|forget <player>} prints or clears a player's progress at
 * the expedition they stand in; {@code things <player>} lists its working blocks; {@code idle <player> <ticks>} runs their hint clock ahead; {@code ready <player>} does every step before the boss. {@code land <place> <x> <z>} asks
 * {@link OpenGround} about 100 chunks round there, 32 apart, and says what was wrong with the refused ones. A trainer's defeat is {@code /ascendtestgarrison win}.
 */
public final class ExpeditionTestCommand {
    private ExpeditionTestCommand() {}

    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        if (!RaidResearchTestCommand.ENABLED) return null;
        return Commands.literal("ascendtestplace").requires(source -> source.hasPermission(2))
                .then(on("show", ExpeditionRuntime::describe))
                .then(on("things", ExpeditionRuntime::things))
                .then(on("forget", player -> "forgot: " + ExpeditionRuntime.forget(player)))
                .then(on("ready", player -> "ready for the boss: " + ExpeditionRuntime.ready(player)))
                .then(Commands.literal("idle").then(Commands.argument("player", EntityArgument.player()).then(Commands.argument("ticks", IntegerArgumentType.integer(0, 1_000_000)).executes(ctx -> {
                    boolean done = ExpeditionRuntime.idle(EntityArgument.getPlayer(ctx, "player"), IntegerArgumentType.getInteger(ctx, "ticks"));
                    ctx.getSource().sendSuccess(() -> Component.literal("idle: " + done), false);
                    return done ? 1 : 0;
                }))))
                .then(Commands.literal("land").then(Commands.argument("place", StringArgumentType.word()).then(Commands.argument("x", IntegerArgumentType.integer()).then(Commands.argument("z", IntegerArgumentType.integer()).executes(ctx -> {
                    var text = land(ctx.getSource().getServer().overworld(), StringArgumentType.getString(ctx, "place"), IntegerArgumentType.getInteger(ctx, "x") >> 4, IntegerArgumentType.getInteger(ctx, "z") >> 4);
                    ctx.getSource().sendSuccess(() -> Component.literal(text), false);
                    return 1;
                })))));
    }

    private static String land(ServerLevel level, String place, int x, int z) {
        var structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE).get(ResourceLocation.fromNamespaceAndPath("ascensionlib", place));
        if (structure == null) return "no such place";
        var first = new TreeMap<String, Integer>();
        var nowhere = new TreeMap<String, Integer>();
        var found = new ArrayList<String>();
        var middles = new TreeMap<Integer, Integer>();
        long start = System.nanoTime();
        for (int i = 0; i < 100; i++) {
            var source = level.getChunkSource();
            var search = new OpenGround.Search(new Structure.GenerationContext(level.registryAccess(), source.getGenerator(), source.getGenerator().getBiomeSource(), source.randomState(), level.getStructureManager(),
                    level.getSeed(), new ChunkPos(x + i % 10 * 32, z + i / 10 * 32), level, structure.biomes()::contains), place);
            var spot = search.nearest();
            search.middles.stream().limit(1).forEach(middle -> middles.merge(middle, 1, Integer::sum));
            first.merge(search.faults.isEmpty() ? "FINE" : search.faults.getFirst().name(), 1, Integer::sum);
            if (spot.isPresent()) found.add(spot.get().toShortString());
            else nowhere.merge(search.faults.stream().max(java.util.Comparator.naturalOrder()).orElseThrow().name(), 1, Integer::sum);
        }
        return found.size() + " of 100 found, " + (System.nanoTime() - start) / 100_000_000 + " ms each | the chunk itself " + first + " | none near, the best was " + nowhere + " | middle heights " + middles + " | " + found;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> on(String name, Function<ServerPlayer, String> action) {
        return Commands.literal(name).then(Commands.argument("player", EntityArgument.player()).executes(ctx -> {
            var text = action.apply(EntityArgument.getPlayer(ctx, "player"));
            ctx.getSource().sendSuccess(() -> Component.literal(text), false);
            return 1;
        }));
    }
}
