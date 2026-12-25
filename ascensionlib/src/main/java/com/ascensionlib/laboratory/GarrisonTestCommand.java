package com.ascensionlib.laboratory;

import com.ascensionlib.research.RaidResearchTestCommand;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;

/**
 * Test seam for the Security Annex's trainers, only under {@code -Dascensionlib.testResearch=true}:
 * <ul>
 *   <li>{@code /ascendtestgarrison list} prints what every loaded trainer is doing.</li>
 *   <li>{@code /ascendtestgarrison scan} scans the chunk the caller stands in for trainer markers, as if it had just loaded.</li>
 *   <li>{@code /ascendtestgarrison beat <player>} records that the player beat the Head of Security of the laboratory the caller stands in.</li>
 *   <li>{@code /ascendtestgarrison win <player> <rank>} runs the after-battle handling as if the player had beaten the nearest trainer of that rank.</li>
 *   <li>{@code /ascendtestgarrison forget <player>} undoes it; {@code /ascendtestgarrison beaten <player>} says whether it is recorded.</li>
 * </ul>
 */
public final class GarrisonTestCommand {
    private GarrisonTestCommand() {}

    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        if (!RaidResearchTestCommand.ENABLED) return null;
        return Commands.literal("ascendtestgarrison").requires(source -> source.hasPermission(2))
                .then(Commands.literal("list").executes(ctx -> list(ctx.getSource())))
                .then(Commands.literal("boss").then(Commands.argument("player", EntityArgument.player()).executes(ctx -> boss(ctx.getSource(), EntityArgument.getPlayer(ctx, "player")))))
                .then(Commands.literal("scan").executes(ctx -> scan(ctx.getSource())))
                .then(Commands.literal("beat").then(Commands.argument("player", EntityArgument.player()).executes(ctx -> record(ctx.getSource(), EntityArgument.getPlayer(ctx, "player"), 0))))
                .then(Commands.literal("forget").then(Commands.argument("player", EntityArgument.player()).executes(ctx -> record(ctx.getSource(), EntityArgument.getPlayer(ctx, "player"), 1))))
                .then(Commands.literal("win").then(Commands.argument("player", EntityArgument.player()).then(Commands.argument("rank", StringArgumentType.word()).executes(ctx -> win(ctx.getSource(),
                        EntityArgument.getPlayer(ctx, "player"), StringArgumentType.getString(ctx, "rank"))))))
                .then(Commands.literal("beaten").then(Commands.argument("player", EntityArgument.player()).executes(ctx -> record(ctx.getSource(), EntityArgument.getPlayer(ctx, "player"), 2))));
    }

    private static int list(CommandSourceStack source) {
        var lines = GarrisonRuntime.describe();
        source.sendSuccess(() -> Component.literal(lines.size() + " trainers loaded"), false);
        for (var line : lines) source.sendSuccess(() -> Component.literal(line), false);
        return lines.size();
    }

    /** Starts the Sleeping Colossus's boss fight beside the player, whatever the player has or has not done. */
    private static int boss(CommandSourceStack source, net.minecraft.server.level.ServerPlayer player) {
        var npc = new com.cobblemon.mod.common.entity.npc.NPCEntity(player.serverLevel());
        npc.moveTo(player.getX() + 5, player.getY(), player.getZ(), 90.0f, 0.0f);
        npc.setNpc(com.cobblemon.mod.common.api.npc.NPCClasses.getByIdentifier(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("ascensionlib", "colossus_boss")));
        npc.initialize(60);
        player.serverLevel().addFreshEntity(npc);
        source.sendSuccess(() -> Component.literal(com.ascensionlib.battle.BossFight.possible(player) + " " + GarrisonRuntime.bossBattle(player, npc, com.ascensionlib.expedition.Expeditions.boss("sleeping_colossus"))), false);
        return 1;
    }

    private static int scan(CommandSourceStack source) {
        var level = source.getLevel();
        var pos = new net.minecraft.world.level.ChunkPos(net.minecraft.core.BlockPos.containing(source.getPosition()));
        GarrisonRuntime.rescan(level, pos);
        source.sendSuccess(() -> Component.literal("Scanned chunk " + pos.x + "," + pos.z + "; " + GarrisonRuntime.liveTrainers() + " trainers loaded"), false);
        return 1;
    }

    private static int win(CommandSourceStack source, net.minecraft.server.level.ServerPlayer player, String rankId) {
        com.cobbleascend.domain.v1.Garrison.Rank rank;
        try {
            rank = com.cobbleascend.domain.v1.Garrison.Rank.fromId(rankId);
        } catch (IllegalArgumentException unknown) {
            source.sendFailure(Component.literal("Unknown rank " + rankId + " (grunt, lieutenant, head)."));
            return 0;
        }
        boolean done = GarrisonRuntime.simulateWin(player, rank);
        source.sendSuccess(() -> Component.literal(done ? "Simulated a win over the nearest " + rankId : "No loaded " + rankId + " in this dimension"), false);
        return done ? 1 : 0;
    }

    private static int record(CommandSourceStack source, net.minecraft.server.level.ServerPlayer player, int mode) {
        var level = source.getLevel();
        var lab = Laboratories.labKey(level, net.minecraft.core.BlockPos.containing(source.getPosition()));
        if (lab.isEmpty()) {
            source.sendFailure(Component.literal("Not inside a guarded laboratory."));
            return 0;
        }
        var records = GarrisonRecords.get(level.getServer());
        String text;
        switch (mode) {
            case 0 -> text = "beat " + lab.get() + ": " + records.beat(lab.get(), player.getUUID());
            case 1 -> text = "forgot " + lab.get() + ": " + records.forget(lab.get(), player.getUUID());
            default -> text = "beaten " + lab.get() + ": " + records.hasBeaten(lab.get(), player.getUUID());
        }
        source.sendSuccess(() -> Component.literal(text), false);
        return 1;
    }
}
