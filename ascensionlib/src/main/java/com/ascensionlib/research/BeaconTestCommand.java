package com.ascensionlib.research;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;

/**
 * Test seam: {@code /ascendtestbeacon <VICTORY|DEFEAT> [absent player]} ends every running Beacon raid with that outcome, as CobbleRaids reports it,
 * then aborts the real encounter (a bot cannot beat a raid boss). The absent player counts as having left before the end. Exists only with
 * {@code -Dascensionlib.testResearch=true}.
 */
public final class BeaconTestCommand {
    private BeaconTestCommand() {}

    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        if (!RaidResearchTestCommand.ENABLED) return null;
        return Commands.literal("ascendtestbeacon").requires(source -> source.hasPermission(2))
                .then(Commands.argument("outcome", StringArgumentType.word())
                        .executes(ctx -> run(ctx.getSource(), StringArgumentType.getString(ctx, "outcome"), Set.of()))
                        .then(Commands.argument("absent", EntityArgument.player())
                                .executes(ctx -> run(ctx.getSource(), StringArgumentType.getString(ctx, "outcome"),
                                        Set.of(EntityArgument.getPlayer(ctx, "absent").getUUID())))));
    }

    private static int run(CommandSourceStack source, String outcome, Set<UUID> absent) {
        String o = outcome.toUpperCase(Locale.ROOT);
        if (!o.equals("VICTORY") && !o.equals("DEFEAT")) {
            source.sendFailure(Component.literal("Outcome must be VICTORY or DEFEAT"));
            return 0;
        }
        int ended = ResearchBeacon.testEnd(source.getServer(), o, absent);
        source.sendSuccess(() -> Component.literal("Ended " + ended + " Beacon raid(s) with " + o), false);
        return ended;
    }
}
