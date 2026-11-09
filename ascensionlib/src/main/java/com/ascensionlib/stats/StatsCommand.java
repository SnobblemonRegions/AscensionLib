package com.ascensionlib.stats;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.snobble.stats.StatsFormat;
import com.snobble.stats.StatsSink;
import com.snobble.stats.StatsSnapshot;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.network.chat.Component;

/**
 * The developer view of a mod's stats, under {@code devstats} (plain {@code stats} is taken by a player command in CobbleRaids):
 * {@code devstats player <name> [prefix]}, {@code devstats server [prefix]},
 * {@code devstats top <stat> [limit]}, {@code devstats flush} and {@code devstats status}. Permission level 3: players never
 * see this data. The file work happens on the stats writer thread; the answer comes back on the server thread.
 */
public final class StatsCommand {

    static final int PERMISSION = 3;
    private static final int MAX_LINES = 60;

    private StatsCommand() {}

    public static LiteralArgumentBuilder<CommandSourceStack> node(Supplier<StatsSink> sink) {
        return Commands.literal("devstats").requires(source -> source.hasPermission(PERMISSION))
                .then(Commands.literal("player")
                        .then(Commands.argument("player", GameProfileArgument.gameProfile())
                                .executes(ctx -> player(ctx, sink.get(), ""))
                                .then(Commands.argument("prefix", StringArgumentType.word())
                                        .executes(ctx -> player(ctx, sink.get(), StringArgumentType.getString(ctx, "prefix"))))))
                .then(Commands.literal("server")
                        .executes(ctx -> show(ctx.getSource(), sink.get(), sink.get().readServer(), ""))
                        .then(Commands.argument("prefix", StringArgumentType.word())
                                .executes(ctx -> show(ctx.getSource(), sink.get(), sink.get().readServer(), StringArgumentType.getString(ctx, "prefix")))))
                .then(Commands.literal("top")
                        .then(Commands.argument("stat", StringArgumentType.word())
                                .executes(ctx -> top(ctx.getSource(), sink.get(), StringArgumentType.getString(ctx, "stat"), 10))
                                .then(Commands.argument("limit", IntegerArgumentType.integer(1, 50))
                                        .executes(ctx -> top(ctx.getSource(), sink.get(), StringArgumentType.getString(ctx, "stat"),
                                                IntegerArgumentType.getInteger(ctx, "limit"))))))
                .then(Commands.literal("flush").executes(ctx -> flush(ctx.getSource(), sink.get())))
                .then(Commands.literal("status").executes(ctx -> status(ctx.getSource(), sink.get())));
    }

    private static int player(CommandContext<CommandSourceStack> ctx, StatsSink sink, String prefix) throws CommandSyntaxException {
        var profiles = GameProfileArgument.getGameProfiles(ctx, "player");
        for (var profile : profiles) show(ctx.getSource(), sink, sink.read(profile.getId()), prefix);
        return profiles.size();
    }

    private static int show(CommandSourceStack source, StatsSink sink, CompletableFuture<StatsSnapshot> read, String prefix) {
        if (!sink.enabled()) return off(source, sink);
        deliver(source, read, (snapshot, error) -> {
            if (error != null) {
                source.sendFailure(Component.literal("Stats: " + rootMessage(error)));
                return;
            }
            source.sendSuccess(() -> Component.literal(StatsFormat.heading(snapshot)).withStyle(ChatFormatting.GOLD), false);
            List<String> lines = StatsFormat.lines(snapshot, prefix);
            for (int i = 0; i < Math.min(MAX_LINES, lines.size()); i++) {
                String line = lines.get(i);
                source.sendSuccess(() -> Component.literal("  " + line).withStyle(ChatFormatting.GRAY), false);
            }
            if (lines.size() > MAX_LINES) {
                int more = lines.size() - MAX_LINES;
                source.sendSuccess(() -> Component.literal("  ... " + more + " more; narrow it with a prefix, or read the file in "
                        + sink.dir()).withStyle(ChatFormatting.DARK_GRAY), false);
            }
        });
        return 1;
    }

    private static int top(CommandSourceStack source, StatsSink sink, String stat, int limit) {
        if (!sink.enabled()) return off(source, sink);
        deliver(source, sink.top(stat, limit), (rows, error) -> {
            if (error != null) {
                source.sendFailure(Component.literal("Stats: " + rootMessage(error)));
                return;
            }
            source.sendSuccess(() -> Component.literal("Top " + rows.size() + " by " + stat).withStyle(ChatFormatting.GOLD), false);
            for (int i = 0; i < rows.size(); i++) {
                StatsSnapshot row = rows.get(i);
                String line = (i + 1) + ". " + (row.name().isEmpty() ? row.key() : row.name()) + "  " + StatsFormat.value(stat, row.get(stat));
                source.sendSuccess(() -> Component.literal("  " + line).withStyle(ChatFormatting.GRAY), false);
            }
        });
        return 1;
    }

    private static int flush(CommandSourceStack source, StatsSink sink) {
        if (!sink.enabled()) return off(source, sink);
        deliver(source, sink.flush(), (written, error) -> {
            if (error != null) source.sendFailure(Component.literal("Stats: " + rootMessage(error)));
            else source.sendSuccess(() -> Component.literal("Stats: wrote " + written + " player file(s) for " + sink.mod()), false);
        });
        return 1;
    }

    /**
     * Hands the answer to {@code reply} on the server thread. A player gets it when the writer thread is done. The console,
     * RCON and command blocks read a command's output only while it runs, so for them this waits (at most three seconds;
     * the writer thread does the file work meanwhile): a developer command, run by hand, never on a timer.
     */
    private static <T> void deliver(CommandSourceStack source, CompletableFuture<T> future, java.util.function.BiConsumer<T, Throwable> reply) {
        if (source.getEntity() != null) {
            future.whenComplete((value, error) -> source.getServer().execute(() -> reply.accept(value, error)));
            return;
        }
        T value = null;
        Throwable error = null;
        try {
            value = future.get(3, java.util.concurrent.TimeUnit.SECONDS);
        } catch (java.util.concurrent.ExecutionException failed) {
            error = failed.getCause();
        } catch (java.util.concurrent.TimeoutException slow) {
            error = new IllegalStateException("the stats writer did not answer within 3 s; try again");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            error = interrupted;
        }
        reply.accept(value, error);
    }

    private static int status(CommandSourceStack source, StatsSink sink) {
        if (!sink.enabled()) return off(source, sink);
        source.sendSuccess(() -> Component.literal("Stats for " + sink.mod() + ": " + sink.dir() + ", " + sink.queued()
                + " waiting, " + sink.dropped() + " dropped since start"), false);
        return 1;
    }

    private static int off(CommandSourceStack source, StatsSink sink) {
        source.sendFailure(Component.literal("Stats for " + sink.mod() + " are switched off (config/snobblestats.json)."));
        return 0;
    }

    private static String rootMessage(Throwable error) {
        Throwable t = error;
        while (t.getCause() != null && t != t.getCause()) t = t.getCause();
        return t.getMessage() == null ? t.toString() : t.getMessage();
    }
}
