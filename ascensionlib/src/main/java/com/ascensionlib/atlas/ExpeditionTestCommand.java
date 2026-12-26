package com.ascensionlib.atlas;

import com.ascensionlib.research.RaidResearchTestCommand;
import com.ascensionlib.AscensionApi;
import com.ascensionlib.scout.ScoutEncounters;
import com.cobbleascend.domain.v1.CharterRun;
import com.cobbleascend.domain.v1.CharterUnique;
import com.cobblemon.mod.common.battles.BattleBuilder;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.battles.InBattleMove;
import com.cobblemon.mod.common.battles.MoveActionResponse;
import com.cobblemon.mod.common.battles.SwitchActionResponse;
import com.cobblemon.mod.common.CobblemonEntities;
import com.cobblemon.mod.common.api.pokeball.PokeBalls;
import com.cobblemon.mod.common.entity.pokeball.EmptyPokeBallEntity;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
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
 * {@code move} to battle the nearest wild and use the first move (or send in the next Pokemon when one has fainted), {@code scout} to spend a Scouter on it, {@code use} to right-click with the held item as the client would, and {@code state}.
 * {@code visit <map> [contract] [twist] [rumors]} raises one map with parts of its plan chosen, {@code skip} does the next step of the contract, {@code sites} and
 * {@code wilds} say where everything is, and {@code rehearse <seeds>} sets out on every map under every contract without a world.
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
                .then(Commands.literal("rehearse").then(number("seeds", 1).executes(ctx -> rehearse(ctx.getSource(), get(ctx, "seeds")))))
                .then(Commands.argument("player", EntityArgument.player())
                        .then(number("balls", 1).executes(ctx -> run(ctx.getSource(), EntityArgument.getPlayer(ctx, "player"), get(ctx, "balls"))))
                        .then(Commands.literal("terms").then(terms))
                        .then(Commands.literal("fight").executes(ctx -> fight(ctx.getSource(), EntityArgument.getPlayer(ctx, "player"))))
                        .then(Commands.literal("move").executes(ctx -> move(ctx.getSource(), EntityArgument.getPlayer(ctx, "player"))))
                        .then(Commands.literal("smart").executes(ctx -> smart(ctx.getSource(), EntityArgument.getPlayer(ctx, "player"))))
                        .then(Commands.literal("scout").executes(ctx -> scout(ctx.getSource(), EntityArgument.getPlayer(ctx, "player"))))
                        .then(Commands.literal("use").executes(ctx -> use(ctx.getSource(), EntityArgument.getPlayer(ctx, "player"))))
                        .then(Commands.literal("chart").then(Commands.argument("star", StringArgumentType.word())
                                .executes(ctx -> say(ctx.getSource(), ExpeditionWilds.restartCharting(EntityArgument.getPlayer(ctx, "player"),
                                        StringArgumentType.getString(ctx, "star")) ? "Hunting again, charting on the Quarry" : "No run"))))
                        .then(Commands.literal("stars").executes(ctx -> {
                            var who = EntityArgument.getPlayer(ctx, "player").getUUID();
                            return say(ctx.getSource(), "stars " + AscensionApi.store().map(store -> store.atlasStars(who).toString()).orElse("no store"));
                        }))
                        .then(Commands.literal("visit").then(word("map").executes(ctx -> visit(ctx, null, null, null))
                                .then(word("contract").executes(ctx -> visit(ctx, "contract", null, null))
                                        .then(word("twist").executes(ctx -> visit(ctx, "contract", "twist", null))
                                                .then(word("rumors").executes(ctx -> visit(ctx, "contract", "twist", "rumors")))))))
                        .then(Commands.literal("skip").executes(ctx -> {
                            var run = ExpeditionWilds.of(EntityArgument.getPlayer(ctx, "player").getUUID());
                            if (run != null) run.quest.skip(run);
                            return say(ctx.getSource(), run == null ? "No run" : run.state());
                        }))
                        .then(Commands.literal("sites").executes(ctx -> {
                            var run = ExpeditionWilds.of(EntityArgument.getPlayer(ctx, "player").getUUID());
                            if (run == null) return say(ctx.getSource(), "No run");
                            for (var site : run.sites.all) say(ctx.getSource(), "Site " + ExpeditionRun.at(site.at) + (site.place == null ? "" : " on " + site.place.name())
                                    + " dwell " + site.dwell + (site.live() ? "" : " (shut)") + " \"" + site.prompt.get() + "\"");
                            return 1;
                        }))
                        .then(Commands.literal("wilds").executes(ctx -> {
                            var run = ExpeditionWilds.of(EntityArgument.getPlayer(ctx, "player").getUUID());
                            if (run == null) return say(ctx.getSource(), "No run");
                            for (var wild : run.about()) say(ctx.getSource(), wild.role + " " + wild.name() + " L" + wild.level + " tier " + wild.tier + " " + ExpeditionRun.at(wild.at)
                                    + " on " + wild.isle.name());
                            return 1;
                        }))
                        .then(Commands.literal("unique").then(word("name").executes(ctx -> {
                            var name = StringArgumentType.getString(ctx, "name").toUpperCase(Locale.ROOT);
                            var asked = Arrays.stream(CharterUnique.values()).filter(u -> u.name().equals(name)).findFirst().orElse(null);
                            boolean done = ExpeditionWilds.restart(EntityArgument.getPlayer(ctx, "player"), old -> new CharterRun(old.wilds(),
                                    asked == CharterUnique.ALL_OR_NOTHING ? old.catches() * 2 : old.catches(), old.rarityHalves(), old.bossPercent(), old.scoutCost(),
                                    old.scoutLimit(), old.wildsPerKnockout(), old.fleeAfterTurns(), old.ballLimit(), old.minuteLimit(), name.equals("EVENED"), asked));
                            return say(ctx.getSource(), done ? "Hunting again: " + (name.equals("EVENED") ? "evened" : String.valueOf(asked)) : "No run");
                        })))
                        .then(Commands.literal("boss").executes(ctx -> {
                            var who = EntityArgument.getPlayer(ctx, "player");
                            boolean done = ExpeditionWilds.restart(who, old -> new CharterRun(old.wilds(), old.catches(), old.rarityHalves(), 100, old.scoutCost(), old.scoutLimit(),
                                    old.wildsPerKnockout(), old.fleeAfterTurns(), old.ballLimit(), old.minuteLimit(), old.evened(), old.unique()));
                            return say(ctx.getSource(), done ? "Hunting again with a boss" : "No run");
                        }).then(Commands.literal("go").executes(ctx -> {
                            var who = EntityArgument.getPlayer(ctx, "player");
                            var run = ExpeditionWilds.of(who.getUUID());
                            if (run == null || run.boss == null) return say(ctx.getSource(), "No boss");
                            beside(who, run.boss.at());
                            return say(ctx.getSource(), "Beside " + run.boss.state());
                        })).then(Commands.literal("fight").executes(ctx -> {
                            var who = EntityArgument.getPlayer(ctx, "player");
                            var run = ExpeditionWilds.of(who.getUUID());
                            var bodies = run == null || run.boss == null ? List.<PokemonEntity>of() : who.serverLevel().getEntitiesOfClass(PokemonEntity.class,
                                    who.getBoundingBox().inflate(64), e -> run.boss.is(e.getUUID()));
                            if (bodies.isEmpty()) return say(ctx.getSource(), "No boss near");
                            if (!bodies.get(0).canBattle(who)) return say(ctx.getSource(), "It cannot be fought now");   // as Cobblemon asks of a client
                            return say(ctx.getSource(), "Fight: " + BattleBuilder.INSTANCE.pve(who, bodies.get(0)).getClass().getSimpleName() + ", it has " + run.boss.moves());
                        })))
                        .then(Commands.literal("spoils").then(number("tier", 1).executes(ctx -> {
                            var who = EntityArgument.getPlayer(ctx, "player");
                            AscensionApi.store().ifPresent(store -> AtlasPortals.payBoss(ctx.getSource().getServer(), store, UUID.randomUUID(), who.getUUID(), get(ctx, "tier")));
                            return say(ctx.getSource(), "Paid a boss's drops");
                        })))
                        .then(Commands.literal("prestige").then(number("slot", 1).executes(ctx -> {       // the Constellation page's button
                            var who = EntityArgument.getPlayer(ctx, "player");
                            var pokemon = com.cobblemon.mod.common.Cobblemon.INSTANCE.getStorage().getParty(who).get(get(ctx, "slot") - 1);
                            if (pokemon == null) return say(ctx.getSource(), "Nothing in that slot");
                            com.ascensionlib.constellation.ConstellationNet.pressPrestige(who, pokemon);
                            return say(ctx.getSource(), pokemon.getSpecies().getName() + " is level " + pokemon.getLevel() + ", rank " + com.ascensionlib.PrestigeRank.of(pokemon));
                        })))
                        .then(Commands.literal("meteor").executes(ctx -> meteor(ctx, "small"))                // as CobbleRaids pays a beaten celestial boss
                                .then(word("size").executes(ctx -> meteor(ctx, StringArgumentType.getString(ctx, "size")))))
                        .then(Commands.literal("shard").then(number("wilds", 1).executes(ctx -> {
                            var who = EntityArgument.getPlayer(ctx, "player");
                            int fell = 0;
                            for (int i = Math.min(get(ctx, "wilds"), 1000); i > 0; i--)
                                if (AscensionApi.store().map(store -> AtlasPortals.payWild(ctx.getSource().getServer(), store, UUID.randomUUID(), who.getUUID())).orElse(false)) fell++;
                            return say(ctx.getSource(), fell + " Imprint Shards dropped");
                        })))
                        .then(Commands.literal("hurry").executes(ctx -> {
                            var run = ExpeditionWilds.of(EntityArgument.getPlayer(ctx, "player").getUUID());
                            if (run == null || !(run.unique instanceof ExpeditionStalker hunter)) return say(ctx.getSource(), "Nothing hunts here");
                            hunter.hurry(run);
                            return say(ctx.getSource(), run.state());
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

    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, String> word(String name) { return Commands.argument(name, StringArgumentType.word()); }

    /** To one map by its slug, with parts of the plan chosen: a hyphen (or nothing) leaves one to the seed. Rumors are joined by dots. */
    private static int visit(CommandContext<CommandSourceStack> ctx, String contract, String twist, String rumors) throws CommandSyntaxException {
        var player = EntityArgument.getPlayer(ctx, "player");
        var slug = StringArgumentType.getString(ctx, "map");
        var map = AtlasMaps.ALL.stream().filter(m -> m.slug().equals(slug)).findFirst().orElse(null);
        if (map == null) return say(ctx.getSource(), "Maps: " + String.join(" ", AtlasMaps.ALL.stream().map(AtlasMap::slug).toList()));
        String c = contract == null ? "-" : StringArgumentType.getString(ctx, contract), t = twist == null ? "-" : StringArgumentType.getString(ctx, twist);
        String r = rumors == null ? "-" : StringArgumentType.getString(ctx, rumors);
        var plan = AtlasDirector.plan(player.getRandom().nextLong(), map, c.equals("-") ? null : AtlasMap.Contract.valueOf(c.toUpperCase(Locale.ROOT)),
                t.equals("-") ? null : AtlasMap.Twist.valueOf(t.toUpperCase(Locale.ROOT)),
                r.equals("-") ? null : Arrays.stream(r.split("\\.")).map(each -> AtlasMap.Rumor.valueOf(each.toUpperCase(Locale.ROOT))).toList(), AtlasDirector.Dials.NONE);
        return say(ctx.getSource(), AtlasIsland.visit(player, map.type(), plan) ? "Raising " + map.name() : "Refused");
    }

    /**
     * Sets out on every map under every contract with nothing in the world, so many seeds each, and says what went wrong: a run that cannot be set up,
     * a prize or a step on ground that is never reached, two wilds in one place.
     */
    private static int rehearse(CommandSourceStack source, int seeds) {
        int runs = 0, wrong = 0;
        long started = System.nanoTime(), worst = 0;
        var hunters = new java.util.TreeMap<String, java.util.Set<String>>();
        var forged = new HashMap<IsleForge.Kind, List<ExpeditionHunt.Spot>>();             // one of each kind will do for all of them
        for (var map : AtlasMaps.ALL) {
            Map<String, List<ExpeditionHunt.Spot>> landmarks;
            try {
                landmarks = ExpeditionHunt.spots(map.type());
            } catch (RuntimeException missing) {
                say(source, "No islands for " + map.name() + ": " + missing.getMessage());
                continue;
            }
            var habitats = Habitats.of(map.type());
            for (int seed = 0; seed < seeds; seed++)
                for (var contract : AtlasMap.Contract.values()) {
                    var plan = AtlasDirector.plan(seed * 104729L + contract.ordinal(), map, contract, null, AtlasDirector.Dials.NONE);
                    var where = AtlasIsland.Island.of(9000, map.type());
                    try {
                        var spots = new HashMap<>(landmarks);
                        for (var isle : plan.layout().islands())
                            if (isle.wild()) spots.put(isle.island(), forged.computeIfAbsent(isle.kind(), kind -> AtlasExpedition.forgeNow(plan, isle).spots()));
                        var bridges = new LinkedHashMap<ExpeditionLayout.Bridge, ExpeditionBridge>();
                        for (var link : plan.layout().bridges()) bridges.put(link, ExpeditionBridge.of(plan, link));
                        var ground = AtlasExpedition.Ground.of(plan, spots, bridges);
                        long begun = System.nanoTime();
                        var run = new ExpeditionRun(new UUID(0, runs), where, ground, habitats, corrupted(seed), 1 + seed % 5, null, null, null, null, null, null);
                        run.begin();
                        worst = Math.max(worst, System.nanoTime() - begun);
                        if (run.unique instanceof ExpeditionStalker hunter) hunters.computeIfAbsent(map.type(), t -> new java.util.TreeSet<>()).add(hunter.name());
                        runs++;
                        var bad = check(run);
                        if (bad != null) { wrong++; say(source, "WRONG " + map.name() + " " + contract + " seed " + seed + ": " + bad + " | " + run.state()); }
                    } catch (RuntimeException failure) {
                        wrong++;
                        LoggerFactory.getLogger("AscensionLib/Test").error("BROKE {} {} seed {} {} {}", map.name(), contract, seed, plan.twist(), plan.rumors(), failure);
                    }
                }
        }
        hunters.forEach((type, names) -> say(source, "Hunters " + type + ": " + String.join(", ", names)));
        return say(source, "Rehearsed " + runs + " runs, " + wrong + " wrong, in " + (System.nanoTime() - started) / 1_000_000 + " ms; the slowest to set up took " + worst / 1_000_000 + " ms");
    }

    /** Plain terms with each unique in turn, and one run in five with none; every other one is Evened as well. */
    private static CharterRun corrupted(int seed) {
        var p = ExpeditionWilds.PLAIN;
        int which = seed % (CharterUnique.values().length + 1);
        return new CharterRun(p.wilds(), p.catches(), p.rarityHalves(), seed % 3 == 0 ? 0 : 100, p.scoutCost(), p.scoutLimit(), p.wildsPerKnockout(), p.fleeAfterTurns(),
                p.ballLimit(), p.minuteLimit(), seed % 2 == 1, which == 0 ? null : CharterUnique.values()[which - 1]);
    }

    private static String check(ExpeditionRun run) {
        var walk = ExpeditionLayout.distances(new ExpeditionLayout.Cell(0, 0), run.layout().bridges()).keySet();
        if (run.quest.prize == null) return "no prize";
        if (!walk.contains(run.quest.prize.isle.cell())) return "the prize is out of reach";
        int least = switch (run.quest.contract) { case HUNT -> 3; case DEN, BEACONS -> 4; case SURVEY -> 8; case CENSUS -> 2; default -> 0; };
        if (run.quest.total() < least) return "only " + run.quest.total() + " steps";
        for (var site : run.sites.all) if (site.place != null && !walk.contains(site.place.isle().cell())) return "a site out of reach on " + site.place.name();
        for (var wild : run.about()) if (wild.role == ExpeditionRun.Role.GUARDIAN && !walk.contains(wild.isle.cell())) return "a guardian out of reach";
        if (run.unique instanceof ExpeditionStalker hunter && (hunter.isle().camp() || !walk.contains(hunter.isle().cell()))) return "the hunter starts on " + hunter.isle().name();
        if (run.boss != null && (run.boss.isle().camp() || !walk.contains(run.boss.isle().cell()) || run.boss.at().equals(run.camp.getCenter())))
            return "the boss starts on " + run.boss.isle().name();
        if (run.boss == null != (run.terms.bossPercent() == 0 || run.unique instanceof ExpeditionStalker)) return "a boss where none should be, or none";
        if (run.terms.unique() == CharterUnique.ONE_THROW)
            for (var wild : run.about()) if (wild.floor == null || wild.floor.ordinal() < com.cobbleascend.domain.Rarity.EPIC.ordinal()) return "a " + wild.role + " without a floor";
        long wilds = run.about().stream().filter(w -> w.role != ExpeditionRun.Role.GUARDIAN).count();
        if (wilds < run.terms.wilds() / 2 || wilds > run.terms.wilds() + 12) return wilds + " wilds for " + run.terms.wilds();
        for (var part : run.parts) if (part.told() != null && part.told().contains("null")) return part.told();
        return null;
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

    /** Onto solid ground a few blocks from {@code at}, so that nobody falls off the isle; above it where there is none. */
    private static void beside(ServerPlayer who, Vec3 at) {
        var level = who.serverLevel();
        for (int far = 5; far >= 3; far--)
            for (int side = 0; side < 16; side++)
                for (int up = 2; up >= -2; up--) {
                    var spot = net.minecraft.core.BlockPos.containing(at.x + Math.cos(side * Math.PI / 8) * far, at.y + up, at.z + Math.sin(side * Math.PI / 8) * far);
                    if (!level.getBlockState(spot.below()).isCollisionShapeFullBlock(level, spot.below()) || !level.getBlockState(spot).isAir() || !level.getBlockState(spot.above()).isAir()) continue;
                    who.teleportTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5);
                    who.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, at.add(0, 1.5, 0));
                    return;
                }
        who.teleportTo(at.x, at.y + 4, at.z);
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

    private static int meteor(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx, String size) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        var who = EntityArgument.getPlayer(ctx, "player").getUUID();
        return say(ctx.getSource(), "Paid: " + com.ascensionlib.AscensionRewards.settleMeteor("meteor:test-" + UUID.randomUUID(), size, java.util.Map.of(who, 1.0)));
    }

    private static int move(CommandSourceStack source, ServerPlayer player) {
        var battle = BattleRegistry.getBattleByParticipatingPlayer(player);
        var actor = battle == null ? null : battle.getActor(player);
        if (actor == null || actor.getRequest() == null) return say(source, "No move to make");
        if (!actor.getMustChoose()) return say(source, "Not asked yet");                        // a client is only asked then
        if (actor.getRequest().getForceSwitch().contains(true)) {
            var out = actor.getActivePokemon().get(0).getBattlePokemon();
            var next = actor.getPokemonList().stream().filter(p -> p != out && p.getHealth() > 0).findFirst().orElse(null);
            if (next == null) return say(source, "Nobody left to send in");
            actor.setActionResponses(List.of(new SwitchActionResponse(next.getUuid())));
            return say(source, "Sent in " + next.getOriginalPokemon().getSpecies().getName());
        }
        if (actor.getRequest().getActive() == null) return say(source, "No move to make");
        var move = actor.getRequest().getActive().get(0).getMoves().stream().filter(InBattleMove::canBeUsed).findFirst().orElse(null);
        if (move == null) return say(source, "No usable move");
        var targets = move.getTarget().getTargetList().invoke(actor.getActivePokemon().get(0));
        String target = targets == null || targets.isEmpty() ? null : targets.get(0).getPNX();
        int turn = battle.getTurn();
        actor.setActionResponses(List.of(new MoveActionResponse(move.getId(), target, null)));
        return say(source, "Turn " + turn + ": used " + move.getId());
    }

    /** Lets Cobblemon's best trainer AI choose for the player, to see how a fight goes for someone who knows how to battle. */
    private static int smart(CommandSourceStack source, ServerPlayer player) {
        var battle = BattleRegistry.getBattleByParticipatingPlayer(player);
        var actor = battle == null ? null : battle.getActor(player);
        if (actor == null || actor.getRequest() == null) return say(source, "No move to make");
        if (!actor.getMustChoose()) return say(source, "Not asked yet");
        boolean forced = actor.getRequest().getForceSwitch().contains(true);
        battle.saveBattleLog();                                                                // battle_logs/, as far as it has got
        var mine = actor.getActivePokemon().get(0);
        var set = actor.getRequest().getActive() == null ? null : actor.getRequest().getActive().get(0);
        var chosen = PLAYERS.computeIfAbsent(battle.getBattleId(), id -> new com.cobblemon.mod.common.battles.ai.StrongBattleAI(5)).choose(mine, battle, actor.getSide(), set, forced);
        int turn = battle.getTurn();
        String who = mine.getBattlePokemon() == null ? "?" : mine.getBattlePokemon().getOriginalPokemon().getSpecies().getName();
        actor.setActionResponses(List.of(chosen));
        return say(source, "Turn " + turn + ": " + who + (forced ? " fell, " : " ") + (chosen instanceof MoveActionResponse move ? "used " + move.getMoveName()
                : chosen instanceof SwitchActionResponse in ? "made way for " + actor.getPokemonList().stream().filter(p -> p.getUuid().equals(in.getNewPokemonId())).findFirst()
                        .map(p -> p.getOriginalPokemon().getSpecies().getName()).orElse("?") : chosen.getClass().getSimpleName()));
    }

    private static final java.util.Map<java.util.UUID, com.cobblemon.mod.common.battles.ai.StrongBattleAI> PLAYERS = new java.util.HashMap<>();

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
