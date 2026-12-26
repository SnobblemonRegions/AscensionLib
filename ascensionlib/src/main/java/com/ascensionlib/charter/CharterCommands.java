package com.ascensionlib.charter;

import com.ascensionlib.AscensionApi;
import com.ascensionlib.ProfileService;
import com.ascensionlib.atlas.AtlasIsland;
import com.ascensionlib.wallet.WalletItems;
import com.cobbleascend.domain.Rules;
import com.cobbleascend.domain.v1.CharterCorruption;
import com.cobbleascend.domain.v1.CharterCost;
import com.cobbleascend.domain.v1.CraftException;
import com.cobbleascend.domain.v1.CurrencyItems;
import com.cobbleascend.domain.v1.MaterialId;
import com.cobbleascend.store.ProgressionStore;
import com.cobbleascend.store.ProgressionStore.CharterRecord;
import com.cobbleascend.store.StoreException;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.Map;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * {@code /ascend admin charter give <type> <tier>}, and {@code reroll [lock <n>]}, {@code upgrade} and {@code corrupt} on the Charter in hand,
 * paid with the material stacks carried; {@code visit <type>} goes to that type's island. Operator commands: players set Charters in stars at the Charting Atlas, which {@code charter atlas}
 * gives and only operators place. {@code torn start <n>} sets out on a torn Charter, {@code torn reset <player> <n>} makes it new again. {@code charter atlas portal} makes its portals stand where the operator does, {@code portal reset} beside it.
 */
public final class CharterCommands {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/Charters");

    private CharterCommands() {}

    private interface Change {
        void apply(ProgressionStore store, UUID operation, UUID player, CharterRecord record, Map<UUID, Long> batches);
    }

    public static LiteralArgumentBuilder<CommandSourceStack> admin() {
        return Commands.literal("charter")
                .then(Commands.literal("atlas").executes(ctx -> {
                    com.ascensionlib.station.Stations.give(ctx.getSource().getPlayerOrException(), com.ascensionlib.station.Station.ATLAS);
                    return done(ctx.getSource(), "Gave a Charting Atlas.");
                }).then(Commands.literal("portal").executes(ctx -> portal(ctx.getSource(), true))
                        .then(Commands.literal("reset").executes(ctx -> portal(ctx.getSource(), false)))))
                .then(Commands.literal("visit")
                        .then(Commands.argument("type", StringArgumentType.word())
                                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(Rules.TYPES, builder))
                                .executes(ctx -> visit(ctx.getSource(), StringArgumentType.getString(ctx, "type")))))
                .then(Commands.literal("torn")
                        .then(Commands.literal("start").then(Commands.argument("number", IntegerArgumentType.integer(1, 2)).executes(ctx -> {
                            String answer = com.ascensionlib.atlas.TornCharters.start(ctx.getSource().getPlayerOrException(), IntegerArgumentType.getInteger(ctx, "number"));
                            return answer.equals("ok") ? done(ctx.getSource(), "The islands are forming.") : fail(ctx.getSource(), "Not now: " + answer);
                        })))
                        .then(Commands.literal("reset").then(Commands.argument("player", net.minecraft.commands.arguments.EntityArgument.player()).then(Commands.argument("number", IntegerArgumentType.integer(1, 2)).executes(ctx -> {
                            var who = net.minecraft.commands.arguments.EntityArgument.getPlayer(ctx, "player");
                            return com.ascensionlib.atlas.TornCharters.reset(who.getUUID(), IntegerArgumentType.getInteger(ctx, "number")) ? done(ctx.getSource(), "Their torn Charter is as if never opened.")
                                    : fail(ctx.getSource(), "They have not opened it, or are on it now.");
                        })))))
                .then(Commands.literal("give")
                        .then(Commands.argument("type", StringArgumentType.word())
                                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(Rules.TYPES, builder))
                                .then(Commands.argument("tier", IntegerArgumentType.integer(1, 3))
                                        .executes(ctx -> give(ctx.getSource(), StringArgumentType.getString(ctx, "type"),
                                                IntegerArgumentType.getInteger(ctx, "tier"))))))
                .then(Commands.literal("reroll")
                        .executes(ctx -> reroll(ctx.getSource(), null))
                        .then(Commands.literal("lock")
                                .then(Commands.argument("modifier", IntegerArgumentType.integer(1, 4))
                                        .executes(ctx -> reroll(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "modifier") - 1)))))
                .then(Commands.literal("upgrade").executes(ctx -> change(ctx.getSource(), service().store().charterRules().upgradeCost(),
                        (store, op, player, record, batches) -> store.upgradeCharter(op, player, record.id(), record.revision(), batches))))
                .then(Commands.literal("corrupt").executes(ctx -> change(ctx.getSource(), service().store().charterRules().corruptCost(),
                        (store, op, player, record, batches) -> store.corruptCharter(op, player, record.id(), record.revision(), batches))));
    }

    private static ProfileService service() {
        return AscensionApi.service().orElseThrow(() -> new IllegalStateException("Progression is unavailable"));
    }

    /** How far from its Atlas a portal may stand: players should see it open. */
    private static final int PORTAL_REACH = 24;

    /** Makes the nearest Atlas raise its portals where the operator stands, its front the way they came from; or beside it again. */
    private static int portal(CommandSourceStack source, boolean here) throws CommandSyntaxException {
        var player = source.getPlayerOrException();
        var sites = com.ascensionlib.station.StationSites.of(source.getServer());
        var at = player.blockPosition();
        var site = sites.all().stream().filter(s -> s.kind() == com.ascensionlib.station.Station.ATLAS && s.dimension().equals(player.level().dimension()))
                .min(java.util.Comparator.comparingDouble(s -> s.pos().distSqr(at))).orElse(null);
        if (site == null || site.pos().distSqr(at) > PORTAL_REACH * PORTAL_REACH) return fail(source, "Stand within " + PORTAL_REACH + " blocks of a Charting Atlas.");
        if (here && site.pos().equals(at)) return fail(source, "Stand beside the Atlas, not in it.");
        sites.setPortal(site, here ? at : null, player.getDirection().getOpposite());
        return done(source, here ? "Portals now stand at " + at.toShortString() + ", facing " + player.getDirection().getOpposite().getName() + "."
                : "Portals now stand beside the Atlas.");
    }

    private static int give(CommandSourceStack source, String type, int tier) throws CommandSyntaxException {
        var player = source.getPlayerOrException();
        if (!Rules.TYPES.contains(type)) return fail(source, "Unknown type: " + type);
        try {
            var store = service().store();
            var op = UUID.randomUUID();
            store.mintCharter(op, type, tier);
            var record = store.charter(ProgressionStore.charterId(op)).orElseThrow();
            var stack = CharterItems.create(record, store.charterRules(), false);
            if (!player.getInventory().add(stack)) player.drop(stack, false);
            LOG.info("Player {} was given charter {} ({} tier {})", player.getUUID(), record.id(), type, tier);
            return done(source, "Gave a tier " + tier + " " + type + " Charter.");
        } catch (StoreException | CraftException | IllegalStateException exception) {
            return fail(source, exception.getMessage());
        }
    }

    private static int visit(CommandSourceStack source, String type) throws CommandSyntaxException {
        var player = source.getPlayerOrException();
        if (!Rules.TYPES.contains(type)) return fail(source, "Unknown type: " + type);
        return AtlasIsland.visit(player, type) ? done(source, "Visiting the " + type + " island.") : fail(source, "The island could not be raised.");
    }

    private static int reroll(CommandSourceStack source, Integer locked) throws CommandSyntaxException {
        return change(source, service().store().charterRules().rerollCost(locked),
                (store, op, player, record, batches) -> store.rerollCharter(op, player, record.id(), record.revision(), locked, batches));
    }

    /**
     * One paid change to the Charter in the main hand. The store burns the voucher batches and changes the row in one commit; the stacks are
     * shrunk only after it, and on the same server tick, so nothing else can spend them in between.
     */
    private static int change(CommandSourceStack source, CharterCost cost, Change change) throws CommandSyntaxException {
        var player = source.getPlayerOrException();
        var held = player.getItemInHand(InteractionHand.MAIN_HAND);
        var id = CharterItems.parse(held);
        if (id.isEmpty()) return fail(source, "Hold a Charter in your main hand.");
        try {
            var store = service().store();
            var record = store.charter(id.get()).orElse(null);
            if (record == null) return fail(source, "This Charter is not real.");
            var payment = CharterPayment.find(player, cost);
            if (payment == null) return fail(source, "You need " + cost.count() + " " + CurrencyItems.spec(MaterialId.fromId(cost.item())).name() + ".");
            change.apply(store, UUID.randomUUID(), player.getUUID(), record, payment.batches());
            payment.take(player);
            var after = store.charter(id.get()).orElseThrow();
            boolean destroyed = after.charter().corruption() == CharterCorruption.DESTROYED;
            player.setItemInHand(InteractionHand.MAIN_HAND, destroyed ? ItemStack.EMPTY : CharterItems.create(after, store.charterRules(), store.charterOwner(after.id()).isPresent()));
            player.getInventory().setChanged();
            LOG.info("Player {} changed charter {}: {}", player.getUUID(), id.get(), after.charter());
            return done(source, destroyed ? "The Charter was destroyed."
                    : after.charter().corruption() != null ? "The Charter is now " + after.charter().corruption().id() + "." : "Charter changed.");
        } catch (StoreException | CraftException | IllegalStateException exception) {
            return fail(source, exception.getMessage());
        }
    }

    private static int done(CommandSourceStack source, String text) {
        source.sendSuccess(() -> Component.literal("[Charter] " + text), false);
        return 1;
    }

    private static int fail(CommandSourceStack source, String text) {
        source.sendFailure(Component.literal("[Charter] " + text));
        return 0;
    }
}
