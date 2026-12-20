package com.ascensionlib.atlas;

import com.ascensionlib.research.RaidResearchTestCommand;
import com.ascensionlib.AscensionApi;
import com.ascensionlib.scout.ScoutEncounters;
import com.cobbleascend.domain.v1.CharterRun;
import com.cobblemon.mod.common.battles.BattleBuilder;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.battles.InBattleMove;
import com.cobblemon.mod.common.battles.MoveActionResponse;
import com.cobblemon.mod.common.CobblemonEntities;
import com.cobblemon.mod.common.api.pokeball.PokeBalls;
import com.cobblemon.mod.common.entity.pokeball.EmptyPokeBallEntity;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.Comparator;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;
import org.slf4j.LoggerFactory;

/**
 * Test seam, only with {@code -Dascensionlib.testResearch=true}: {@code /ascendtestexpedition <player> <balls>} throws that many Master Balls
 * as the player, all at once, one at each of the nearest expedition wilds. The balls take Cobblemon's own path (hit, result, shake, capture), so
 * a headless test can see that a run lets no more be caught than it allows. It logs what it threw at.
 *
 * <p>Also {@code terms <balls> <perKnockout> <flee> <minutes> <scoutCost> <scoutLimit>} to hunt again under those costs, {@code fight} and
 * {@code move} to battle the nearest wild and use the first move, {@code scout} to spend a Scouter on it, {@code use} to right-click with the held item as the client would, and {@code state}.
 */
public final class ExpeditionTestCommand {
    private ExpeditionTestCommand() {}

    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        if (!RaidResearchTestCommand.ENABLED) return null;
        var terms = Commands.argument("balls", IntegerArgumentType.integer(0)).then(number("perKnockout", 0).then(number("flee", 0)
                .then(number("minutes", 0).then(number("scoutCost", 1).then(number("scoutLimit", -1).executes(ctx -> {
                    var player = EntityArgument.getPlayer(ctx, "player");
                    boolean done = ExpeditionWilds.restart(player, old -> new CharterRun(old.wilds(), old.catches(), old.rarityHalves(),
                            old.bossPercent(), get(ctx, "scoutCost"), get(ctx, "scoutLimit"), get(ctx, "perKnockout"), get(ctx, "flee"),
                            get(ctx, "balls"), get(ctx, "minutes"), old.evened(), old.unique()));
                    return say(ctx.getSource(), done ? "Hunting again under new terms" : "No run");
                }))))));
        return Commands.literal("ascendtestexpedition").requires(source -> source.hasPermission(2))
                .then(Commands.argument("player", EntityArgument.player())
                        .then(number("balls", 1).executes(ctx -> run(ctx.getSource(), EntityArgument.getPlayer(ctx, "player"), get(ctx, "balls"))))
                        .then(Commands.literal("terms").then(terms))
                        .then(Commands.literal("fight").executes(ctx -> fight(ctx.getSource(), EntityArgument.getPlayer(ctx, "player"))))
                        .then(Commands.literal("move").executes(ctx -> move(ctx.getSource(), EntityArgument.getPlayer(ctx, "player"))))
                        .then(Commands.literal("scout").executes(ctx -> scout(ctx.getSource(), EntityArgument.getPlayer(ctx, "player"))))
                        .then(Commands.literal("use").executes(ctx -> use(ctx.getSource(), EntityArgument.getPlayer(ctx, "player"))))
                        .then(Commands.literal("chart").then(Commands.argument("star", com.mojang.brigadier.arguments.StringArgumentType.word())
                                .executes(ctx -> say(ctx.getSource(), ExpeditionWilds.restartCharting(EntityArgument.getPlayer(ctx, "player"),
                                        com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "star"), "grass") ? "Hunting again, charting on the Quarry" : "No run"))))
                        .then(Commands.literal("stars").executes(ctx -> {
                            var who = EntityArgument.getPlayer(ctx, "player").getUUID();
                            return say(ctx.getSource(), "stars " + AscensionApi.store().map(store -> store.atlasStars(who).toString()).orElse("no store"));
                        }))
                        .then(Commands.literal("state").executes(ctx ->
                                say(ctx.getSource(), ExpeditionWilds.state(EntityArgument.getPlayer(ctx, "player").getUUID())))));
    }

    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, Integer> number(String name, int least) {
        return Commands.argument(name, IntegerArgumentType.integer(least));
    }

    private static int get(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx, String name) {
        return IntegerArgumentType.getInteger(ctx, name);
    }

    private static int say(CommandSourceStack source, String line) {
        LoggerFactory.getLogger("AscensionLib/Test").info(line);
        source.sendSuccess(() -> Component.literal(line), false);
        return 1;
    }

    private static List<PokemonEntity> nearest(ServerPlayer player, int count) {
        return player.serverLevel().getEntitiesOfClass(PokemonEntity.class, player.getBoundingBox().inflate(256),
                        e -> e.getTags().stream().anyMatch(tag -> tag.startsWith("ascensionlib.expedition.")) && !e.isBusy()).stream()
                .sorted(Comparator.comparingDouble(player::distanceToSqr)).limit(count).toList();
    }

    private static int use(CommandSourceStack source, ServerPlayer player) {
        var stack = player.getMainHandItem();
        int before = stack.getCount();
        var result = player.gameMode.useItem(player, player.serverLevel(), stack, InteractionHand.MAIN_HAND);
        return say(source, "Used " + stack.getItem() + ": " + result + ", " + before + " -> " + player.getMainHandItem().getCount());
    }

    private static int fight(CommandSourceStack source, ServerPlayer player) {
        var wilds = nearest(player, 1);
        if (wilds.isEmpty()) return say(source, "No wild near");
        var wild = wilds.get(0);
        var result = BattleBuilder.INSTANCE.pve(player, wild);
        return say(source, "Fight with " + wild.getPokemon().getSpecies().getName() + " L" + wild.getPokemon().getLevel() + ": "
                + result.getClass().getSimpleName());
    }

    private static int move(CommandSourceStack source, ServerPlayer player) {
        var battle = BattleRegistry.getBattleByParticipatingPlayer(player);
        var actor = battle == null ? null : battle.getActor(player);
        if (actor == null || actor.getRequest() == null || actor.getRequest().getActive() == null) return say(source, "No move to make");
        var move = actor.getRequest().getActive().get(0).getMoves().stream().filter(InBattleMove::canBeUsed).findFirst().orElse(null);
        if (move == null) return say(source, "No usable move");
        var targets = move.getTarget().getTargetList().invoke(actor.getActivePokemon().get(0));
        String target = targets == null || targets.isEmpty() ? null : targets.get(0).getPNX();
        int turn = battle.getTurn();
        actor.setActionResponses(List.of(new MoveActionResponse(move.getId(), target, null)));
        return say(source, "Turn " + turn + ": used " + move.getId());
    }

    private static int scout(CommandSourceStack source, ServerPlayer player) {
        var wilds = nearest(player, 16);
        for (var wild : wilds) {
            var declared = ScoutEncounters.declareWild(player, wild);
            if (!declared.ok()) return say(source, declared.message());
            var state = ScoutEncounters.wildStateFor(player.getUUID());
            boolean known = state.entries().stream().anyMatch(e -> e.subjectId().equals(declared.subjectId()) && e.detail().isPresent());
            if (known) continue;
            var message = ScoutEncounters.use(player.getUUID(), declared.encounterId(), declared.subjectId());
            return say(source, message + " Scouters left: " + ScoutEncounters.wildStateFor(player.getUUID()).scouters());
        }
        return say(source, "Nothing left to scout");
    }

    private static int run(CommandSourceStack source, ServerPlayer player, int balls) {
        var level = player.serverLevel();
        var wilds = nearest(player, balls);
        for (var wild : wilds) {
            var ball = new EmptyPokeBallEntity(PokeBalls.INSTANCE.getMASTER_BALL(), level, player, CobblemonEntities.EMPTY_POKEBALL);
            ball.setPos(wild.getX(), wild.getY() + wild.getBbHeight() + 0.6, wild.getZ());
            ball.setDeltaMovement(new Vec3(0, -0.5, 0));
            level.addFreshEntity(ball);
        }
        return say(source, "Threw " + wilds.size() + " balls at " + String.join(", ", wilds.stream()
                .map(w -> w.getPokemon().getSpecies().getName() + " L" + w.getPokemon().getLevel()).toList()));
    }
}
