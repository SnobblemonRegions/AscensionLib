package com.ascensionlib.station;

import com.ascensionlib.research.RaidResearchTestCommand;
import com.cobblemon.mod.common.Cobblemon;
import com.cobbleascend.domain.Rarity;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.ArrayList;
import java.util.Locale;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.LoggerFactory;

/**
 * Test seam for the stations, only with {@code -Dascensionlib.testResearch=true} (a headless bot has no page):
 * <ul>
 *   <li>{@code /ascendteststation <player> give <reclaimer|altar|atlas|rare|epic|legendary> [count]} gives a station item or capture tickets;</li>
 *   <li>{@code /ascendteststation <player> <reclaimer|altar> <action> [json]} runs that page's handler {@code ascension_<kind>_<action>} as if the page
 *   at the nearest station of that kind within reach had sent the JSON. {@code "slots":"1,3"} stands for those party slots' Pokemon in {@code ids}.
 *   The handlers log their answers.</li>
 *   <li>{@code /ascendteststation <player> rite <tier>} right-clicks that offering stone at the Wishing Shrine within reach;
 *   {@code rite show_<nothing|small|big|jackpot>} plays the show for a made-up result, spending and giving nothing; {@code rite show_wake} plays Jirachi's waking show.</li>
 * </ul>
 */
public final class StationTestCommand {
    private StationTestCommand() {}

    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        if (!RaidResearchTestCommand.ENABLED) return null;
        return Commands.literal("ascendteststation").requires(source -> source.hasPermission(2))
                .then(Commands.argument("player", EntityArgument.player())
                        .then(Commands.literal("give")
                                .then(Commands.argument("what", StringArgumentType.word())
                                        .executes(ctx -> give(ctx.getSource(), EntityArgument.getPlayer(ctx, "player"), StringArgumentType.getString(ctx, "what"), 1))
                                        .then(Commands.argument("count", IntegerArgumentType.integer(1, 64))
                                                .executes(ctx -> give(ctx.getSource(), EntityArgument.getPlayer(ctx, "player"),
                                                        StringArgumentType.getString(ctx, "what"), IntegerArgumentType.getInteger(ctx, "count"))))))
                        .then(Commands.literal("request")
                                .then(Commands.argument("key", StringArgumentType.word())
                                        .then(Commands.argument("spec", StringArgumentType.greedyString())
                                                .executes(ctx -> post(ctx.getSource(), EntityArgument.getPlayer(ctx, "player"),
                                                        StringArgumentType.getString(ctx, "key"), StringArgumentType.getString(ctx, "spec"))))))
                        .then(Commands.argument("kind", StringArgumentType.word())
                                .then(Commands.argument("action", StringArgumentType.word())
                                        .executes(ctx -> run(ctx.getSource(), EntityArgument.getPlayer(ctx, "player"), StringArgumentType.getString(ctx, "kind"),
                                                StringArgumentType.getString(ctx, "action"), "{}"))
                                        .then(Commands.argument("json", StringArgumentType.greedyString())
                                                .executes(ctx -> run(ctx.getSource(), EntityArgument.getPlayer(ctx, "player"), StringArgumentType.getString(ctx, "kind"),
                                                        StringArgumentType.getString(ctx, "action"), StringArgumentType.getString(ctx, "json")))))));
    }

    /** Puts a known request ({@code ProfessorRequests.Request.encode()} form) on the player's board, so a test can fill it. */
    private static int post(CommandSourceStack source, ServerPlayer player, String key, String spec) {
        var slot = ReclaimerWeb.Key.parse(key);
        var store = com.ascensionlib.AscensionApi.store().orElse(null);
        if (slot == null || store == null) {
            source.sendFailure(Component.literal("No request slot " + key));
            return 0;
        }
        try {
            store.postProfessorRequest(player.getUUID(), slot.period(), slot.slot(), com.cobbleascend.domain.v1.ProfessorRequests.Request.decode(spec), true);
        } catch (RuntimeException refused) {
            source.sendFailure(Component.literal("Not posted: " + refused.getMessage()));
            LoggerFactory.getLogger("AscensionLib/Test").info("Station test: request not posted for {}: {}", player.getGameProfile().getName(),
                    refused.getMessage());
            return 0;
        }
        LoggerFactory.getLogger("AscensionLib/Test").info("Station test: posted {} for {}", key, player.getGameProfile().getName());
        source.sendSuccess(() -> Component.literal("Posted " + key), false);
        return 1;
    }

    /** {@code /ascendteststation <player> rite <bronze|silver|gold>}: a right-click on that offering stone at the shrine within reach. */
    private static int rite(CommandSourceStack source, ServerPlayer player, String tierName) {
        for (var prize : com.cobbleascend.domain.v1.WagerAltar.PrizeClass.values())
            if (tierName.equalsIgnoreCase("show_" + prize.name()) && ShrineRite.preview(player, prize)) return 1;
        if (tierName.equalsIgnoreCase("show_wake") && ShrineRite.previewWaking(player)) return 1;
        for (var tier : com.cobbleascend.domain.v1.WagerAltar.Tier.values())
            if (tier.name().equalsIgnoreCase(tierName) && ShrineRite.clickNearest(player, tier)) {
                LoggerFactory.getLogger("AscensionLib/Test").info("Station test: {} clicked the {} stone", player.getGameProfile().getName(), tierName);
                return 1;
            }
        source.sendFailure(Component.literal("No " + tierName + " offering stone within reach"));
        LoggerFactory.getLogger("AscensionLib/Test").info("Station test: no {} stone for {}", tierName, player.getGameProfile().getName());
        return 0;
    }

    private static int give(CommandSourceStack source, ServerPlayer player, String what, int count) {
        switch (what.toLowerCase(Locale.ROOT)) {
            case "reclaimer" -> Stations.give(player, Station.RECLAIMER);
            case "altar" -> Stations.give(player, Station.ALTAR);
            case "atlas" -> Stations.give(player, Station.ATLAS);
            case "trophy" -> Trophies.owe(player.getUUID());
            case "won_trophy" -> Trophies.won(player);
            case "rare", "epic", "legendary" -> CaptureTickets.give(player, Rarity.valueOf(what.toUpperCase(Locale.ROOT)), count);
            default -> {
                source.sendFailure(Component.literal("Nothing called " + what));
                return 0;
            }
        }
        source.sendSuccess(() -> Component.literal("Gave " + what), false);
        return 1;
    }

    private static int run(CommandSourceStack source, ServerPlayer player, String kindName, String action, String json) {
        if (kindName.equals("rite")) return rite(source, player, action);
        Station kind = switch (kindName) {
            case "reclaimer" -> Station.RECLAIMER;
            case "altar" -> Station.ALTAR;
            case "atlas" -> Station.ATLAS;
            default -> null;
        };
        if (kind == null) {
            source.sendFailure(Component.literal("No station " + kindName));
            return 0;
        }
        StationSites.Site site = null;
        double best = Double.MAX_VALUE;
        for (var s : StationSites.of(source.getServer()).all()) {
            if (s.kind() != kind || !s.dimension().equals(player.level().dimension())) continue;
            double d = player.distanceToSqr(s.pos().getX() + 0.5, s.pos().getY() + 0.5, s.pos().getZ() + 0.5);
            if (d < best) { best = d; site = s; }
        }
        if (site == null) {
            source.sendFailure(Component.literal("No " + kind.title + " here"));
            LoggerFactory.getLogger("AscensionLib/Test").info("Station test: no {} for {}", kind.title, player.getGameProfile().getName());
            return 0;
        }
        JsonObject payload;
        try {
            payload = JsonParser.parseString(json).getAsJsonObject();
        } catch (RuntimeException bad) {
            source.sendFailure(Component.literal("Bad JSON"));
            return 0;
        }
        if (payload.has("slots")) {
            var ids = new ArrayList<String>();
            var party = Cobblemon.INSTANCE.getStorage().getParty(player);
            for (var part : payload.get("slots").getAsString().split(",")) {
                var p = party.get(Integer.parseInt(part.trim()) - 1);
                ids.add(p == null ? "00000000-0000-0000-0000-000000000000" : p.getUuid().toString());
            }
            payload.addProperty("ids", String.join(",", ids));
        }
        var handlers = switch (kind) {
            case RECLAIMER -> ReclaimerWeb.HANDLERS;
            case ALTAR -> AltarWeb.HANDLERS;
            case ATLAS -> com.ascensionlib.atlas.AtlasWeb.HANDLERS;
            case TROPHY -> java.util.Map.<String, com.ascensionlib.web.WebUi.PageHandler>of();   // it has no page
        };
        var handler = handlers.get("ascension_" + kindName + "_" + action);
        if (handler == null) {
            source.sendFailure(Component.literal("No action " + action));
            return 0;
        }
        switch (kind) {
            case RECLAIMER -> ReclaimerWeb.openForTest(player, site);
            case ALTAR -> AltarWeb.openForTest(player, site);
            case ATLAS -> com.ascensionlib.atlas.AtlasWeb.openForTest(player, site);
            case TROPHY -> {}
        }
        handler.handle(player, payload);
        return 1;
    }
}
