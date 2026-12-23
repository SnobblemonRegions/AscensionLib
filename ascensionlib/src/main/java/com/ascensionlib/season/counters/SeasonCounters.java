package com.ascensionlib.season.counters;

import com.ascensionlib.season.AscensionSeason;
import com.ascensionlib.season.SeasonConfig;
import com.ascensionlib.season.SeasonSpots;
import com.cobbleascend.store.ProgressionStore;
import com.cobbleascend.store.SeasonFact;
import com.cobbleascend.store.SeasonTick;
import com.cobblemon.mod.common.api.Priority;
import com.cobblemon.mod.common.api.battles.model.actor.ActorType;
import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.events.battles.BattleFaintedEvent;
import com.cobblemon.mod.common.api.events.battles.BattleFledEvent;
import com.cobblemon.mod.common.api.events.battles.BattleVictoryEvent;
import com.cobblemon.mod.common.api.events.berry.BerryHarvestEvent;
import com.cobblemon.mod.common.api.events.pokemon.HatchEggEvent;
import com.cobblemon.mod.common.api.events.pokemon.LevelUpEvent;
import com.cobblemon.mod.common.api.events.pokemon.PokemonCapturedEvent;
import com.cobblemon.mod.common.api.events.pokemon.TradeEvent;
import com.cobblemon.mod.common.api.events.pokemon.evolution.EvolutionCompleteEvent;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.tag.convention.v2.ConventionalBiomeTags;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The season's counters: what players do, turned into counts for challenges, Starlight and the chapters' tasks. The rules are in the classes beside
 * this one; here is only the wiring to the game. Every hook first asks {@link #on()}, one field, so with the season off nothing else runs. Small
 * things wait in memory up to {@value #SAVE_TICKS} ticks and are saved as one operation; bosses, raids, badges and marks are saved at once.
 */
public final class SeasonCounters {
    private static final Logger LOG = LoggerFactory.getLogger("ascensionlib");
    static final int SAVE_TICKS = 300, LOOK_TICKS = 100, SECOND = 20, LADDER_SECONDS = 10;
    /** After the season comes on, the guide needs up to five seconds to see it; a badge told before that would be lost for good. */
    static final int SETTLE_TICKS = 200;
    /** Saving stops for this tick once it took so long; the rest goes in the next ticks. One operation is always saved. */
    static final long SAVE_NANOS = 3_000_000L;
    /** The most counts in one operation: about 3 ms of work, without waiting for the disk. */
    static final int PIECE = 25;
    private static final String GROWTH = "ascensionlib_season_growth";

    private SeasonCounters() {}

    /** What the counters know about one online player. */
    private static final class Watch {
        boolean loaded;
        final Set<Integer> ladder = new HashSet<>();
        final Set<String> broken = new HashSet<>();
        String square = "";
        int clicked = -100, lookAt;
    }

    private record Place(String dimension, BlockPos spot) {}

    private static MinecraftServer server;
    private static ProgressionStore store;
    private static volatile boolean counting;
    private static Gatherer gatherer = new Gatherer((id, ticks) -> {});
    private static final Knockouts KNOCKOUTS = new Knockouts();
    private static final Map<UUID, Watch> WATCHES = new HashMap<>();
    /** Work the store's own transactions leave for after they are committed; they may run on another thread. */
    private static final Queue<Runnable> LATER = new ConcurrentLinkedQueue<>();
    private static final Set<String> SAID = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static Map<Place, String> marks = Map.of(), baskets = Map.of(), lanterns = Map.of();
    private static boolean saving, saveFailed;
    /** No look at badges before this tick. */
    private static int ladderFrom;

    private static boolean on() { return counting; }

    // --- life ------------------------------------------------------------------------------------------

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(SeasonCounters::tick);
        ServerPlayConnectionEvents.DISCONNECT.register((handler, left) -> left(handler.getPlayer()));
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> on() ? click(player, level, hand, hit.getBlockPos()) : InteractionResult.PASS);
        CobblemonEvents.POKEMON_CAPTURED.subscribe((Consumer<PokemonCapturedEvent>) event -> {
            if (on()) guard("catch", event.getPlayer(), () -> caught(event));
        });
        CobblemonEvents.EVOLUTION_COMPLETE.subscribe((Consumer<EvolutionCompleteEvent>) event -> {
            if (!on()) return;
            var player = event.getPokemon().getOwnerPlayer();
            var pokemon = event.getPokemon();
            if (player != null) guard("evolve", player, () -> gatherer.add(PlayRules.evolved(player.getUUID(), pokemon.getUuid(),
                    pokemon.getSpecies().getResourceIdentifier().toString(), pokemon.getForm().getName())));
        });
        CobblemonEvents.HATCH_EGG_POST.subscribe((Consumer<HatchEggEvent.Post>) event -> {
            if (on()) guard("hatch", event.getPlayer(), () -> gatherer.add(PlayRules.hatched(event.getPlayer().getUUID(), event.getPokemon().getUuid())));
        });
        CobblemonEvents.BERRY_HARVEST.subscribe((Consumer<BerryHarvestEvent>) event -> {
            if (!on() || !real(event.getPlayer())) return;                      // a machine that picks is not in the player list
            guard("berries", event.getPlayer(), () -> {
                int picked = event.getDrops().stream().mapToInt(ItemStack::getCount).sum();
                gatherer.add(CounterMap.map(event.getPlayer().getUUID(), "berries", "", picked));
            });
        });
        CobblemonEvents.TRADE_EVENT_POST.subscribe((Consumer<TradeEvent.Post>) event -> {
            if (!on()) return;
            var one = online(event.getTradeParticipant1().getUuid());
            var two = online(event.getTradeParticipant2().getUuid());
            if (one == null || two == null || one == two) return;               // both sides must be players
            guard("trade", one, () -> gatherer.add(List.of(new SeasonTick(one.getUUID(), "beacon_trades", two.getUUID().toString(), 1))));
            guard("trade", two, () -> gatherer.add(List.of(new SeasonTick(two.getUUID(), "beacon_trades", one.getUUID().toString(), 1))));
        });
        // last, so a level cap that changes the new level has had its say
        CobblemonEvents.LEVEL_UP_EVENT.subscribe(Priority.LOWEST, (Consumer<LevelUpEvent>) event -> {
            if (!on()) return;
            var player = event.getPokemon().getOwnerPlayer();
            if (player != null) guard("level", player, () -> levelled(player, event));
        });
        CobblemonEvents.BATTLE_FAINTED.subscribe((Consumer<BattleFaintedEvent>) event -> { if (on()) fainted(event); });
        CobblemonEvents.BATTLE_FLED.subscribe((Consumer<BattleFledEvent>) event -> { if (on()) KNOCKOUTS.end(event.getBattle().getBattleId()); });
        CobblemonEvents.BATTLE_VICTORY.subscribe((Consumer<BattleVictoryEvent>) event -> { if (on()) won(event); });
        AscensionSeason.listen((event, json) -> { if (event.equals("challenge.done")) LATER.add(() -> finished(json)); });
    }

    /** After the store is open and the season's state is loaded. */
    public static void start(MinecraftServer started, ProgressionStore opened) {
        clear();
        server = started;
        store = opened;
        gatherer = new Gatherer((id, ticks) -> opened.seasonRecordSmall(id, ticks));
        opened.seasonMapper(SeasonCounters::committed);
        look();
    }

    /** Before the store closes: whatever still waits is saved. */
    public static void stop() {
        flushNow();
        if (store != null) store.seasonMapper(null);
        clear();
        server = null;
        store = null;
    }

    private static void clear() {
        counting = false;
        saving = false;
        saveFailed = false;
        KNOCKOUTS.clear();
        WATCHES.clear();
        LATER.clear();
        SAID.clear();
        marks = Map.of();
        baskets = Map.of();
        lanterns = Map.of();
    }

    /** Saves everything that waits, now. Never throws; what fails stays for the next time. */
    public static void flushNow() {
        while (flush(Integer.MAX_VALUE, Long.MAX_VALUE)) { }
    }

    /**
     * Staff let the player start the season anew: everything remembered about them goes, and what still waits for them is dropped. Call it before the
     * store forgets them; no new login is needed. Never throws.
     */
    public static void forget(UUID player) {
        if (store == null || player == null) return;
        for (Runnable work; (work = LATER.poll()) != null; ) safely("later", work);
        gatherer.drop(player);
        WATCHES.remove(player);
    }

    /** Batches for the given time. True when more waits and the store is well. */
    private static boolean flush(int most, long nanos) {
        if (gatherer.empty()) return false;
        try {
            boolean more = gatherer.flush(most, nanos, System::nanoTime);
            saveFailed = false;
            return more;
        } catch (RuntimeException failure) {
            if (!saveFailed) LOG.error("Season counts could not be saved ({} wait for the next try)", gatherer.size(), failure);
            saveFailed = true;
            return false;
        }
    }

    private static void left(ServerPlayer player) {
        if (store == null) return;
        if (gatherer.waitingFor(player.getUUID())) flushNow();
        gatherer.forget(player.getUUID());
        WATCHES.remove(player.getUUID());
    }

    private static void tick(MinecraftServer running) {
        if (store == null) return;
        int now = running.getTickCount();
        if (now % LOOK_TICKS == 0) look();
        if (!counting) return;
        for (Runnable work; (work = LATER.poll()) != null; ) safely("later", work);
        if (now % SECOND == 0) second(running, now);
        if (now % SAVE_TICKS == 0) saving = true;
        if (saving) saving = flush(PIECE, SAVE_NANOS);
    }

    /** Is the season counting? Read from the calendar every few seconds, so all other code asks one field. */
    private static void look() {
        boolean count = false;
        try {
            if (AscensionSeason.enabled()) {
                var calendar = JsonParser.parseString(AscensionSeason.calendar()).getAsJsonObject();
                String phase = calendar.has("phase") ? calendar.get("phase").getAsString() : "";
                count = Set.of("running", "quiet", "finale").contains(phase);
                gatherer.secondWave(calendar.has("week") && calendar.get("week").getAsInt() >= CounterMap.SECOND_WAVE_WEEK);
                if (count) {
                    marks = SeasonConfig.current().on("marks") ? places(SeasonConfig.current().marks()) : Map.of();
                    baskets = SeasonConfig.current().on("baskets") && AscensionSeason.treatOn(1) ? places(SeasonConfig.current().baskets()) : Map.of();
                    lanterns = SeasonConfig.current().on("lanterns") ? places(SeasonConfig.current().lanterns()) : Map.of();
                }
            }
        } catch (RuntimeException failure) {
            count = false;
            once("calendar", failure);
        }
        if (counting && !count) flushNow();
        if (!count && counting) WATCHES.clear();
        if (count && !counting) ladderFrom = server.getTickCount() + SETTLE_TICKS;
        counting = count;
    }

    private static Map<Place, String> places(List<SeasonConfig.Spot> spots) {
        if (spots.isEmpty()) return Map.of();
        var out = new HashMap<Place, String>();
        for (var spot : spots) out.put(new Place(spot.dimension(), BlockPos.containing(spot.x(), spot.y(), spot.z())), spot.id());
        return out;
    }

    // --- once a second ---------------------------------------------------------------------------------

    private static void second(MinecraftServer running, int now) {
        for (var player : running.getPlayerList().getPlayers()) {
            var watch = WATCHES.computeIfAbsent(player.getUUID(), id -> new Watch());
            if (gatherer.secondWave() && player.getVehicle() instanceof PokemonEntity) guard("ride", player, () -> rode(player, watch));
            boolean turn = Math.floorMod(player.getUUID().hashCode() + now / SECOND, LADDER_SECONDS) == 0;
            if (now >= ladderFrom && (turn || watch.lookAt != 0 && now >= watch.lookAt)) {
                watch.lookAt = 0;
                guard("ladder", player, () -> ladder(player, watch));
            }
        }
        if (!baskets.isEmpty() && now % 40 == 0) baskets.keySet().forEach(place -> sparkle(running, place));
    }

    private static void rode(ServerPlayer player, Watch watch) {
        var chunk = player.chunkPosition();
        String square = player.level().dimension().location() + "/" + chunk.x + "," + chunk.z;
        if (square.equals(watch.square)) return;
        watch.square = square;
        gatherer.add(List.of(new SeasonTick(player.getUUID(), "winter_ride", square, 1)));
    }

    /** Badges, the Elite Four and the Champion as the gyms record them: a score and two tags, only read. */
    private static void ladder(ServerPlayer player, Watch watch) {
        if (!watch.loaded) load(player, watch);
        var scoreboard = player.getServer().getScoreboard();
        var objective = scoreboard.getObjective("snob_gym");
        var score = objective == null ? null : scoreboard.getPlayerScoreInfo(player, objective);
        var steps = PlayRules.ladder(score == null ? 0 : score.value(), player.getTags().contains("cap_85"), player.getTags().contains("cap_100"));
        if (steps.isEmpty()) return;
        int highest = steps.get(steps.size() - 1);
        for (int step : steps) {
            if (watch.ladder.contains(step)) continue;
            String id = PlayRules.ladderId(step);
            save("season-ladder/" + id + "/" + player.getUUID(), PlayRules.climbed(player.getUUID(), step));
            if (Links.canPost()) {
                String told = AscensionSeason.choice(player.getUUID(), "badge_told." + id, null);
                if (told == null || told.isEmpty()) {
                    var json = new JsonObject();
                    json.addProperty("n", step);
                    json.addProperty("id", id);
                    json.addProperty("now", highest);
                    AscensionSeason.choice(player.getUUID(), "badge_told." + id, "1");
                    Links.post(player, "badge", json.toString());
                }
            }
            watch.ladder.add(step);
        }
    }

    /** The challenges the player has finished already, so nothing more is sent for them. */
    private static void load(ServerPlayer player, Watch watch) {
        watch.loaded = true;
        var view = JsonParser.parseString(AscensionSeason.view(player.getUUID())).getAsJsonObject();
        if (!view.has("challenges")) return;
        for (var entry : view.getAsJsonArray("challenges")) {
            var challenge = entry.getAsJsonObject();
            if (challenge.get("done").getAsBoolean()) gatherer.done(player.getUUID(), challenge.get("id").getAsString());
        }
    }

    private static void finished(String json) {
        var event = JsonParser.parseString(json).getAsJsonObject();
        var player = UUID.fromString(event.get("player").getAsString());
        if (online(player) != null) gatherer.done(player, event.get("id").getAsString());
    }

    // --- catching, growing, fighting ---------------------------------------------------------------------

    private static void caught(PokemonCapturedEvent event) {
        var player = event.getPlayer();
        if (!real(player)) return;
        var pokemon = event.getPokemon();
        var level = player.serverLevel();
        var at = player.blockPosition();
        var biome = level.getBiome(at);
        var types = new ArrayList<String>();
        for (var type : pokemon.getTypes()) types.add(type.getShowdownId());
        String species = pokemon.getSpecies().getResourceIdentifier().toString();
        int time = time(level);
        boolean snowy = biome.is(ConventionalBiomeTags.IS_SNOWY) || biome.value().hasPrecipitation() && biome.value().coldEnoughToSnow(at);
        gatherer.add(PlayRules.caught(new PlayRules.Catch(player.getUUID(), pokemon.getUuid(), species, types,
                biome.unwrapKey().map(key -> key.location().toString()).orElse(""), snowy, at.getY(), time)));
        together(player, new ChapterTasks.Deed(ChapterTasks.What.CATCH, pokemon.getUuid().toString(), species, time, cave(level, at)));
    }

    /** The time of day, 0 to 23999, or {@link PlayRules#NO_TIME} where the clock stands still. */
    private static int time(ServerLevel level) {
        return level.dimensionType().hasFixedTime() ? PlayRules.NO_TIME : (int) Math.floorMod(level.getDayTime(), 24000L);
    }

    private static boolean cave(ServerLevel level, BlockPos at) {
        return level.dimensionType().hasSkyLight() && at.getY() < level.getSeaLevel() && level.getBrightness(LightLayer.SKY, at) == 0;
    }

    private static void levelled(ServerPlayer player, LevelUpEvent event) {
        var pokemon = event.getPokemon();
        var data = pokemon.getPersistentData();
        var before = data.getCompound(GROWTH);
        var growth = new PlayRules.Growth(before.getString("owner"), before.getInt("gained"))
                .levelled(player.getUUID().toString(), event.getOldLevel(), event.getNewLevel());
        before.putString("owner", growth.owner());
        before.putInt("gained", growth.gained());
        data.put(GROWTH, before);
        gatherer.add(PlayRules.raised(player.getUUID(), pokemon.getUuid(), growth, event.getNewLevel()));
    }

    /** Whoever stands opposite a Pokemon that faints knocked it out. */
    private static void fainted(BattleFaintedEvent event) {
        safely("knockout", () -> {
            var killed = event.getKilled().getActor();
            if (killed.getType() == ActorType.PLAYER) return;
            for (var active : killed.getSide().getOppositeSide().getActivePokemon()) {
                var fighter = active.getBattlePokemon();
                if (fighter == null || active.getActor().getType() != ActorType.PLAYER) continue;
                KNOCKOUTS.add(event.getBattle().getBattleId(), active.getActor().getUuid(),
                        fighter.getOriginalPokemon().getSpecies().getResourceIdentifier().toString());
            }
        });
    }

    private static void won(BattleVictoryEvent event) {
        var battle = event.getBattle().getBattleId();
        var knocked = KNOCKOUTS.end(battle);
        boolean player = event.getLosers().stream().anyMatch(actor -> actor.getType() == ActorType.PLAYER);
        boolean story = event.getLosers().stream().anyMatch(actor -> actor.getPokemonList().stream()
                .anyMatch(foe -> foe.getEffectedPokemon().getPersistentData().getBoolean(PlayRules.STORY)));
        if (!PlayRules.countsAsWin(event.getWasWildCapture(), player, story)) return;
        var beaten = new ArrayList<Integer>();
        for (var loser : event.getLosers()) for (var foe : loser.getPokemonList()) beaten.add(foe.getEffectedPokemon().getLevel());
        for (BattleActor winner : event.getWinners()) {
            if (winner.getType() != ActorType.PLAYER) continue;
            var who = online(winner.getUuid());
            if (who == null) continue;
            guard("win", who, () -> {
                int best = 0;
                for (var mine : winner.getPokemonList()) best = Math.max(best, mine.getEffectedPokemon().getLevel());
                gatherer.add(PlayRules.won(new PlayRules.Win(who.getUUID(), knocked.getOrDefault(winner.getUuid(), Set.of()), best, beaten,
                        Links.rental(who.getUUID()))));
                together(who, new ChapterTasks.Deed(ChapterTasks.What.WIN, battle.toString(), "", time(who.serverLevel()),
                        cave(who.serverLevel(), who.blockPosition())));
                watch(who).lookAt = who.getServer().getTickCount() + 2 * SECOND;    // it may have been a gym
            });
        }
    }

    // --- chapters ----------------------------------------------------------------------------------------

    /** A catch or a win counts for the player and for party members nearby. */
    private static void together(ServerPlayer player, ChapterTasks.Deed deed) {
        chapter(player.getUUID(), deed);
        for (var member : Links.party(player.getUUID())) {
            if (!(member instanceof UUID id) || id.equals(player.getUUID())) continue;
            var friend = online(id);
            if (friend != null && friend.level() == player.level() && friend.distanceToSqr(player) <= ChapterTasks.NEAR * ChapterTasks.NEAR)
                chapter(id, deed);
        }
    }

    /** True when the task moved. */
    private static boolean chapter(UUID player, ChapterTasks.Deed deed) {
        String chapter = AscensionSeason.currentChapter(player);
        if (chapter == null || chapter.isEmpty()) return false;
        var task = ChapterTasks.of(chapter, deed, SeasonSpots.now().lanterns() > 0);
        return task != null && AscensionSeason.chapterTask("season-task/" + chapter + "/" + task.id() + "/" + player, player, chapter, task.amount());
    }

    // --- counts from other code ----------------------------------------------------------------------------

    /** One report from another mod or another part of this one; see {@link CounterMap}. Never throws; false only when it was lost. */
    public static boolean count(String operationId, UUID player, String counter, String mark, int amount) {
        if (!on() || operationId == null || operationId.isBlank() || player == null || counter == null) return true;
        return safely("count " + counter, () -> {
            var ticks = CounterMap.map(player, counter, mark, amount);
            if (ticks.isEmpty()) {
                if (amount > 0) once("counter " + counter, null);
                return;
            }
            if (CounterMap.small(counter)) {
                gatherer.add(ticks);
                return;
            }
            save(operationId, ticks);
            switch (counter) {
                case "meteor_boss" -> chapter(player, ChapterTasks.Deed.other(ChapterTasks.What.METEOR, String.valueOf(mark)));
                case "raid" -> chapter(player, ChapterTasks.Deed.other(ChapterTasks.What.RAID, String.valueOf(mark)));
                case "tower_floor" -> chapter(player, ChapterTasks.Deed.other(ChapterTasks.What.FLOOR, String.valueOf(mark)));
                // a finished Torn Charter counts even before its chapter opens: the season keeps an id that starts like this
                case "torn_finish" -> {
                    if ("1".equals(mark) || "2".equals(mark))
                        AscensionSeason.chapterTask("season-torn/" + mark + "/chapter/" + player, player, "chapter" + mark, ChapterTasks.ALL);
                }
                default -> { }
            }
        });
    }

    /** A raid was won; {@code shares} are everyone's parts of the damage. A retry of the same raid changes nothing. */
    public static void raidWon(String encounterId, String tier, Map<UUID, Double> shares) {
        if (!on() || encounterId == null || shares == null) return;
        safely("raid", () -> PlayRules.raid(tier, shares).forEach((player, together) -> {
            count("season-raid/" + encounterId + "/" + player, player, "raid", encounterId, 1);
            if (together) count("season-raid-together/" + encounterId + "/" + player, player, "raid_together", encounterId, 1);
        }));
    }

    /** A Pokemon has just been prestiged to {@code rank}. */
    public static void prestiged(ServerPlayer player, UUID pokemonId, int rank) {
        if (!on() || player == null || pokemonId == null) return;
        safely("prestige", () -> {
            String mark = pokemonId + "/" + rank;
            count("season-prestige/" + mark, player.getUUID(), "prestige", mark, 1);
            save("season-prestige-rank/" + mark, CounterMap.prestigeRanks(player.getUUID(), Math.max(1, rank)));
            chapter(player.getUUID(), ChapterTasks.Deed.other(ChapterTasks.What.PRESTIGE, mark));
        });
    }

    /** The store asks this inside its own transaction, on whichever thread it runs. */
    private static List<SeasonTick> committed(SeasonFact fact) {
        if (!on()) return List.of();
        if (fact.kind() == com.cobbleascend.store.Kind.MAP_CHARTER && fact.playerId() != null)
            LATER.add(() -> chapter(fact.playerId(), ChapterTasks.Deed.other(ChapterTasks.What.CHARTER, fact.operationId().toString())));
        return StoreCounts.map(fact);
    }

    /** Saved at once. If the store fails just then, the counts wait with the small ones: each has a mark, so none can count twice. */
    private static void save(String operationId, List<SeasonTick> ticks) {
        try {
            store.seasonRecord(id(ticks.get(0).player(), operationId), ticks);
        } catch (RuntimeException failure) {
            once("save at once", failure);
            gatherer.add(ticks);
        }
    }

    /** Made with the player, so a staff reset lets the player earn the same thing again. */
    private static UUID id(UUID player, String operationId) { return store.seasonOperation(player, operationId); }

    // --- the hub: old marks, Moon Baskets, Tamsin's list ------------------------------------------------------

    private static InteractionResult click(Player clicker, Level level, InteractionHand hand, BlockPos spot) {
        if (marks.isEmpty() && baskets.isEmpty() && lanterns.isEmpty() || hand != InteractionHand.MAIN_HAND || !(clicker instanceof ServerPlayer player) || player.isSpectator())
            return InteractionResult.PASS;
        var place = new Place(level.dimension().location().toString(), spot);
        String mark = marks.get(place);
        boolean basket = mark == null && baskets.containsKey(place);
        // outside its chapter a lantern is an ordinary block
        String lantern = mark == null && !basket ? lanterns.get(place) : null;
        if (lantern != null && !"chapter4".equals(AscensionSeason.currentChapter(player.getUUID()))) lantern = null;
        if (mark == null && !basket && lantern == null) return InteractionResult.PASS;
        var watch = watch(player);
        int now = player.getServer().getTickCount();
        if (now - watch.clicked < 10) return InteractionResult.SUCCESS;
        watch.clicked = now;
        if (basket) guard("basket", player, () -> basket(player, spot));
        else if (mark != null) guard("mark", player, () -> mark(player, mark));
        else light(player, lantern, spot);
        return InteractionResult.SUCCESS;
    }

    private static void mark(ServerPlayer player, String mark) {
        boolean known = store.seasonMarks(player.getUUID(), "winter_marks").contains(mark);
        if (known) {
            tell(player, "You found this mark already.");
            return;
        }
        count("season-mark/" + mark + "/" + player.getUUID(), player.getUUID(), "hub_mark", mark, 1);
        int found = store.seasonMarks(player.getUUID(), "winter_marks").size();
        tell(player, "You found an old mark! " + found + " of " + SeasonSpots.now().marks());
        var json = new JsonObject();
        json.addProperty("id", mark);
        json.addProperty("count", found);
        json.addProperty("of", SeasonSpots.now().marks());
        Links.post(player, "mark.found", json.toString());
    }

    /** Chapter 4: one of the four lanterns at the tower gates. Everybody lights their own, each once. */
    private static void light(ServerPlayer player, String lantern, BlockPos spot) {
        guard("lantern", player, () -> {
            if (!chapter(player.getUUID(), ChapterTasks.Deed.other(ChapterTasks.What.LANTERN, lantern))) {
                tell(player, "This lantern is lit already.");
                return;
            }
            var json = new JsonObject();
            json.addProperty("id", lantern);
            for (var entry : JsonParser.parseString(AscensionSeason.view(player.getUUID())).getAsJsonObject().getAsJsonArray("chapters")) {
                var row = entry.getAsJsonObject();
                if (!row.get("id").getAsString().equals("chapter4")) continue;
                json.addProperty("count", row.get("count").getAsInt());
                json.addProperty("of", row.get("goal").getAsInt());
            }
            player.serverLevel().sendParticles(player, ParticleTypes.GLOW, false, spot.getX() + 0.5, spot.getY() + 0.6, spot.getZ() + 0.5, 12, 0.3, 0.3, 0.3, 0);
            tell(player, "You lit a lantern! " + json.get("count") + " of " + json.get("of"));
            Links.post(player, "lantern.lit", json.toString());
        });
    }

    /** Three berries a day for each player. The day is saved first: a crash in between can lose them, never double them. */
    private static void basket(ServerPlayer player, BlockPos spot) {
        String day = LocalDate.now(ZoneOffset.UTC).toString();
        if (store.seasonRecord(id(player.getUUID(), "basket/" + day), List.of()).replayed()) {
            tell(player, "You had your berries today. Come back tomorrow!");
            return;
        }
        for (int i = 0; i < 3; i++) {
            var berry = ResourceLocation.parse(Supplies.BASKET.get(player.getRandom().nextInt(Supplies.BASKET.size())));
            player.getInventory().placeItemBackInInventory(new ItemStack(BuiltInRegistries.ITEM.get(berry)));
        }
        player.serverLevel().sendParticles(player, ParticleTypes.HAPPY_VILLAGER, false, spot.getX() + 0.5, spot.getY() + 1, spot.getZ() + 0.5, 8, 0.3, 0.2, 0.3, 0);
        tell(player, "Three berries from the Moon Basket!");
        Links.post(player, "basket.taken", "{}");
    }

    /** A soft glow on each basket for whoever is near enough to see it. */
    private static void sparkle(MinecraftServer running, Place place) {
        safely("sparkle", () -> {
            for (var level : running.getAllLevels()) {
                if (!level.dimension().location().toString().equals(place.dimension()) || !level.isLoaded(place.spot())) continue;
                level.sendParticles(ParticleTypes.GLOW, place.spot().getX() + 0.5, place.spot().getY() + 0.9, place.spot().getZ() + 0.5, 2, 0.25, 0.15, 0.25, 0);
            }
        });
    }

    /** Tamsin's list for one player: {@code [{"id","name","icon","need","have","done"}]}, or {@code []} before week 5. Never throws. */
    public static String supplies(ServerPlayer player) {
        var out = new JsonArray();
        if (!on() || !gatherer.secondWave()) return "[]";
        safely("supplies", () -> {
            var done = store.seasonMarks(player.getUUID(), "beacon_supplies");
            for (var supply : Supplies.LIST) {
                var row = new JsonObject();
                row.addProperty("id", supply.id());
                row.addProperty("name", supply.count() + " " + supply.name());
                row.addProperty("icon", supply.icon());
                row.addProperty("need", supply.count());
                row.addProperty("have", player.getInventory().clearOrCountMatchingItems(wanted(supply), 0, player.inventoryMenu.getCraftSlots()));
                row.addProperty("done", done.contains(supply.id()));
                out.add(row);
            }
        });
        return out.toString();
    }

    /**
     * Gives Tamsin one thing from the list. The server checks everything; the caller only names the line. Answers {@code ok}, {@code missing} (not
     * enough in the inventory), {@code done}, {@code closed} (not open yet, or no such thing) or {@code error}.
     */
    public static String handIn(ServerPlayer player, String supplyId) {
        var supply = supplyId == null ? null : Supplies.byId(supplyId);
        if (!on() || !gatherer.secondWave() || supply == null) return "closed";
        try {
            if (store.seasonMarks(player.getUUID(), "beacon_supplies").contains(supply.id())) return "done";
            var craft = player.inventoryMenu.getCraftSlots();
            if (player.getInventory().clearOrCountMatchingItems(wanted(supply), 0, craft) < supply.count()) return "missing";
            // saved, then taken, in one tick on one thread; if the save fails nothing is taken
            store.seasonRecord(id(player.getUUID(), "season-supply/" + supply.id()), CounterMap.map(player.getUUID(), "supply", supply.id(), 1));
            player.getInventory().clearOrCountMatchingItems(wanted(supply), supply.count(), craft);
            player.containerMenu.broadcastChanges();
            return "ok";
        } catch (RuntimeException failure) {
            once("hand in", failure);
            return "error";
        }
    }

    private static Predicate<ItemStack> wanted(Supplies.Supply supply) {
        if (supply.item().startsWith("#")) {
            var tag = TagKey.create(Registries.ITEM, ResourceLocation.parse(supply.item().substring(1)));
            return stack -> stack.is(tag);
        }
        var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(supply.item()));
        return stack -> stack.is(item);
    }

    // --- helpers -----------------------------------------------------------------------------------------

    private static Watch watch(ServerPlayer player) { return WATCHES.computeIfAbsent(player.getUUID(), id -> new Watch()); }

    private static ServerPlayer online(UUID player) { return server == null || player == null ? null : server.getPlayerList().getPlayer(player); }

    /** A player who is really connected, not a machine that acts as one. */
    private static boolean real(ServerPlayer player) { return player != null && online(player.getUUID()) == player; }

    private static void tell(ServerPlayer player, String line) {
        player.displayClientMessage(Component.literal(line).withStyle(ChatFormatting.LIGHT_PURPLE), true);
    }

    /** Runs one part for one player. If it breaks it is logged once and stays off for that player until they join again; the game goes on. */
    private static void guard(String part, ServerPlayer player, Runnable work) {
        if (player == null) return;
        var watch = watch(player);
        if (watch.broken.contains(part)) return;
        try {
            work.run();
        } catch (RuntimeException | LinkageError failure) {
            watch.broken.add(part);
            once(part, failure);
        }
    }

    private static boolean safely(String part, Runnable work) {
        try { work.run(); return true; } catch (RuntimeException | LinkageError failure) { once(part, failure); return false; }
    }

    private static void once(String part, Throwable failure) {
        if (!SAID.add(part)) return;
        if (failure == null) LOG.warn("Season: nobody knows the {}", part);
        else LOG.error("Season counting: \"{}\" failed (logged once)", part, failure);
    }
}
