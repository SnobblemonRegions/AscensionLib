package com.ascensionlib.season;

import com.ascensionlib.AscensionApi;
import com.ascensionlib.AscensionLib;
import com.cobbleascend.domain.v1.SeasonDates;
import com.cobbleascend.domain.v1.SeasonRules;
import com.cobbleascend.store.ProgressionStore;
import com.cobbleascend.store.SeasonTick;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** {@code /season ...} for staff (permission level 2, as the other admin commands): look at the season, switch it, and move its date for a test. */
final class SeasonCommand {
    private static final Logger LOG = LoggerFactory.getLogger(AscensionLib.MOD_ID);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("EEE d MMM yyyy HH:mm z", Locale.ENGLISH).withZone(SeasonDates.ZONE);

    private SeasonCommand() {}

    private interface Work { String run() throws IOException; }

    static LiteralArgumentBuilder<CommandSourceStack> node() {
        var lamp = Commands.argument("lamp", IntegerArgumentType.integer(1, 6))
                .then(Commands.literal("light").executes(c -> live(c.getSource(), () -> lamp(number(c, "lamp"), true))))
                .then(Commands.literal("dark").executes(c -> live(c.getSource(), () -> lamp(number(c, "lamp"), false))))
                .then(Commands.literal("goal").then(Commands.argument("light", LongArgumentType.longArg(1, 10_000_000))
                        .executes(c -> live(c.getSource(), () -> goal(number(c, "lamp"), LongArgumentType.getLong(c, "light"))))));
        var week = Commands.argument("week", IntegerArgumentType.integer(1, SeasonDates.WEEKS + 1))
                .executes(c -> day(c.getSource(), number(c, "week"), 1))
                .then(Commands.argument("day", IntegerArgumentType.integer(1, 7)).executes(c -> day(c.getSource(), number(c, "week"), number(c, "day"))));
        return Commands.literal("season").requires(source -> source.hasPermission(2))
                .then(Commands.literal("status").executes(c -> live(c.getSource(), SeasonCommand::status))
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(c -> player(c.getSource(), EntityArgument.getPlayer(c, "player"), SeasonCommand::status))))
                .then(Commands.literal("enable").then(Commands.literal("on").executes(c -> enable(c.getSource(), true)))
                        .then(Commands.literal("off").executes(c -> enable(c.getSource(), false))))
                .then(Commands.literal("week").then(Commands.literal("real").executes(c -> date(c.getSource(), null))).then(week))
                .then(Commands.literal("lamp").then(lamp))
                .then(Commands.literal("chapter").then(Commands.argument("chapter", IntegerArgumentType.integer(1, 6)).then(Commands.literal("open")
                        .executes(c -> live(c.getSource(), () -> chapter(number(c, "chapter")))))))
                .then(Commands.literal("finale")
                        .then(Commands.literal("day").executes(c -> date(c.getSource(), LocalDate.now(SeasonDates.ZONE).minusDays(SeasonDates.FINALE_DAY))))
                        .then(Commands.literal("close").executes(c -> live(c.getSource(), () -> "The lamps are closed. The ending is " + SeasonCalendar.close() + ".")))
                        .then(show(Commands.literal("show")).then(show(Commands.literal("fast"))))
                        .then(Commands.literal("resume").executes(c -> live(c.getSource(), () -> Finale.resume(SeasonCalendar.store(), now(), false))))
                        .then(Commands.literal("restart").executes(c -> live(c.getSource(), () -> Finale.resume(SeasonCalendar.store(), now(), true))))
                        .then(Commands.literal("stop").executes(c -> live(c.getSource(), () -> Finale.stop(SeasonCalendar.store(), now())))
                                .then(Commands.literal("forget").executes(c -> live(c.getSource(), () -> Finale.stopForGood(SeasonCalendar.store())))))
                        .then(Commands.literal("tell").executes(c -> live(c.getSource(), () -> Finale.tellNow(SeasonCalendar.store()))))
                        .then(Commands.literal("move").then(Commands.argument("minutes", IntegerArgumentType.integer(-1440, 1440))
                                .executes(c -> live(c.getSource(), () -> Finale.move(SeasonCalendar.store(), SeasonCalendar.dates(), number(c, "minutes"), now())))))
                        .then(Commands.literal("clear").executes(c -> live(c.getSource(), SeasonCommand::clear))))
                .then(Commands.literal("count").then(Commands.argument("player", EntityArgument.player()).then(Commands.argument("amount", IntegerArgumentType.integer(1, 1000))
                        .then(Commands.argument("what", StringArgumentType.greedyString())
                                .suggests((c, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(SeasonRules.CHALLENGES.stream().map(SeasonRules.Challenge::id), b))
                                .executes(c -> player(c.getSource(), EntityArgument.getPlayer(c, "player"),
                                        found -> count(found, StringArgumentType.getString(c, "what"), number(c, "amount"))))))))
                .then(Commands.literal("reset").then(Commands.argument("player", EntityArgument.player())
                        .executes(c -> player(c.getSource(), EntityArgument.getPlayer(c, "player"), SeasonCommand::reset))));
    }

    /** The word before ({@code show} or {@code fast}) opens a real show; an ending after it makes it a test. */
    private static LiteralArgumentBuilder<CommandSourceStack> show(LiteralArgumentBuilder<CommandSourceStack> word) {
        boolean fast = word.getLiteral().equals("fast");
        word.executes(c -> show(c.getSource(), fast, null, false));
        for (var ending : SeasonRules.Ending.values()) word.then(Commands.literal(ending.id()).executes(c -> show(c.getSource(), fast, ending.id(), false))
                .then(Commands.literal("anyway").executes(c -> show(c.getSource(), fast, ending.id(), true))));
        return word;
    }

    private static int show(CommandSourceStack source, boolean fast, String ending, boolean anyway) {
        return live(source, () -> Finale.open(SeasonCalendar.store(), SeasonCalendar.dates(), fast, ending,
                (int) source.getServer().getPlayerList().getPlayers().stream().filter(player -> !player.hasPermissions(2)).count(), anyway, now()));
    }

    private static long now() { return System.currentTimeMillis(); }
    static String time(long at) { return TIME.format(Instant.ofEpochMilli(at)); }

    private static int number(com.mojang.brigadier.context.CommandContext<CommandSourceStack> context, String name) { return IntegerArgumentType.getInteger(context, name); }

    // --- answers --------------------------------------------------------------------------------------

    /** Runs something that needs a running season. */
    private static int live(CommandSourceStack source, Work work) {
        if (!SeasonCalendar.isRunning()) {
            source.sendFailure(Component.literal("No season runs. It needs firstDay in config/ascensionlib-season.json (or /season week 1) and /season enable on."));
            return 0;
        }
        return answer(source, work);
    }

    private static int player(CommandSourceStack source, ServerPlayer player, java.util.function.Function<ServerPlayer, String> work) {
        return live(source, () -> work.apply(player));
    }

    private static int answer(CommandSourceStack source, Work work) {
        try {
            String text = work.run();
            AscensionSeason.changed();
            LOG.info("Season command by {}: {}", source.getTextName(), text.lines().findFirst().orElse(""));
            source.sendSuccess(() -> Component.literal(text), false);
            return 1;
        } catch (IOException | RuntimeException failure) {
            LOG.warn("Season command failed", failure);
            source.sendFailure(Component.literal("That did not work: " + failure.getMessage()));
            return 0;
        }
    }

    private static ProgressionStore store() {
        return AscensionApi.store().orElseThrow(() -> new IllegalStateException("the progression store is not open"));
    }

    // --- the season itself ----------------------------------------------------------------------------

    private static int enable(CommandSourceStack source, boolean on) {
        return answer(source, () -> {
            var config = SeasonConfig.enable(SeasonConfig.file(), on);
            SeasonCalendar.begin(source.getServer());
            if (!on) return "The season is off. Everything counted so far is kept.";
            if (config.firstDay() == null && SeasonCalendar.staffDay(store()) == null)
                return "Switched on, but it has no first day yet. Set firstDay in config/ascensionlib-season.json, or use /season week 1 for a test.";
            return SeasonCalendar.isRunning() ? "The season is on.\n" + status() : "Switched on, but it did not start. See the log.";
        });
    }

    private static int day(CommandSourceStack source, int week, int day) {
        return date(source, SeasonDates.firstDayFor(Instant.now(), (week - 1) * 7 + day - 1));
    }

    /** Moves the season's first day in this world, so that today is another day of it. Null goes back to the file's date. */
    private static int date(CommandSourceStack source, LocalDate first) {
        return answer(source, () -> {
            SeasonCalendar.staffDay(store(), first);
            store().seasonState("finaleTold", "");
            Finale.forget(store());
            SeasonCalendar.begin(source.getServer());
            String said = first == null ? "The date of the config file counts again." : "For a test, the season now began on " + first + ". /season week real undoes it.";
            if (!SeasonCalendar.isRunning()) return said + " The season is switched off.";
            boolean stale = !SeasonCalendar.world().ending().isEmpty() && !SeasonCalendar.moment().lampsClosed();
            return said + "\n" + status() + (stale ? "\nAn ending is already written, so the lamps stand still. /season finale clear lets them count again." : "");
        });
    }

    private static String status() {
        SeasonCalendar.look();
        var dates = SeasonCalendar.dates();
        var moment = SeasonCalendar.moment();
        var world = SeasonCalendar.world();
        var out = new StringBuilder("Week " + moment.week() + ", day " + (moment.day() < 0 ? 0 : moment.day() % 7 + 1) + " (" + moment.phase().id() + ")");
        if (SeasonCalendar.staffDay(SeasonCalendar.store()) != null) out.append(", date moved by staff");
        out.append("\nOpens ").append(TIME.format(dates.opening())).append(", last meteor ").append(TIME.format(dates.lastMeteor()))
                .append(", finale ").append(time(Finale.shows(dates).first())).append(" and ").append(time(Finale.shows(dates).second()));
        for (var lamp : SeasonRules.LAMPS) {
            int n = lamp.number();
            out.append("\nLamp ").append(n).append(": ");
            if (world.lit(n)) out.append("lit ").append(TIME.format(Instant.ofEpochMilli(world.lamps().get(n).litAt()))).append(", goal ").append(world.goal(n));
            else if (world.goal(n) == 0) out.append("dark, goal made on ").append(java.time.LocalDate.ofInstant(dates.opening(), ZoneOffset.UTC).plusDays(lamp.goalDay()));
            else out.append("dark, ").append(n == world.next() ? Math.min(world.pool(), world.goal(n)) : 0).append(" of ").append(world.goal(n)).append(", ")
                        .append(SeasonRules.pace(lamp, world.goal(n), n == world.next() ? world.pool() : 0, false, moment.dayPart()).id());
        }
        out.append("\nLight waiting: ").append(world.pool()).append("\nChapters open: ").append(String.join(", ", world.openChapters()));
        if (!world.ending().isEmpty()) out.append("\nEnding: ").append(world.ending())
                .append(Finale.told() ? "" : " (players do not know it yet: the party of a show tells it, or /season finale tell if no show can ever run)");
        out.append("\nFinale: ").append(Finale.status(SeasonCalendar.store(), dates, now()));
        if (!SeasonSpots.missing().isEmpty()) out.append("\nPlaces missing (goals are made smaller to fit):\n").append(String.join("\n", SeasonSpots.missing()));
        return out.toString();
    }

    private static String lamp(int lamp, boolean lit) {
        SeasonCalendar.store().setSeasonLamp(lamp, lit);
        SeasonCalendar.look();
        return "Lamp " + lamp + " is " + (lit ? "lit" : "dark (it lights again by itself if there is enough light)") + ".";
    }

    private static String goal(int lamp, long light) {
        SeasonCalendar.store().setSeasonGoal(lamp, light);
        SeasonCalendar.look();
        return "Lamp " + lamp + " now needs " + light + ".";
    }

    private static String chapter(int chapter) {
        SeasonCalendar.store().openSeasonChapterForAll(SeasonRules.CHAPTERS.get(chapter));
        SeasonCalendar.look();
        return "Chapter " + chapter + " is open for everyone.";
    }

    private static String clear() {
        SeasonCalendar.store().seasonState("ending", "");
        SeasonCalendar.store().seasonState("finaleTold", "");
        Finale.forget(SeasonCalendar.store());
        SeasonCalendar.look();
        return "The ending is forgotten. The lamps count again until the finale begins.";
    }

    // --- one player -----------------------------------------------------------------------------------

    private static String status(ServerPlayer player) {
        var view = SeasonCalendar.store().season(player.getUUID());
        var out = new StringBuilder(player.getGameProfile().getName() + ": " + view.done().size() + " of " + SeasonSpots.now().challenges() + " done, Starlight today " + view.lightToday()
                + ", in all " + view.lightTotal() + ", joined in week " + view.joinedWeek() + ", level cap " + LevelCaps.of(player));
        out.append("\nCounts: ").append(view.counts().isEmpty() ? "none" : view.counts());
        out.append("\nChapters: ").append(view.chapters().isEmpty() ? "none" : view.chapters()).append(view.chapter().isEmpty() ? "" : "; in " + view.chapter());
        for (var gift : view.gifts())
            out.append("\nGift ").append(gift.gift()).append(gift.item().isEmpty() ? "" : " " + gift.item() + " x" + gift.amount())
                    .append(gift.handed() ? ": handed over" : gift.claimed() ? ": waiting" : ": earned, not asked for");
        return out.toString();
    }

    private static String count(ServerPlayer player, String what, int amount) {
        SeasonCalendar.store().seasonRecord(UUID.randomUUID(), List.of(new SeasonTick(player.getUUID(), what.strip(), "", amount)));
        SeasonCalendar.look();
        return "Counted. " + status(player);
    }

    private static String reset(ServerPlayer player) {
        var id = player.getUUID();
        com.ascensionlib.season.counters.SeasonCounters.forget(id);
        SeasonCalendar.store().resetSeasonPlayer(id);
        SeasonCalendar.forget(id);
        for (int n = 1; n <= 2; n++) com.ascensionlib.feature.Features.seasonAtlas().resetTorn(id, n);
        return player.getGameProfile().getName() + " starts the season anew, with unused Torn Charters unless they are on one now. Light already given stays in the lamps, and items owed stay owed.";
    }
}
