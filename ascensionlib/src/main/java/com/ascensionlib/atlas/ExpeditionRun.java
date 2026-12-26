package com.ascensionlib.atlas;

import com.ascensionlib.AscensionApi;
import com.ascensionlib.atlas.AtlasDirector.Plan;
import com.ascensionlib.atlas.AtlasMap.Habitat;
import com.ascensionlib.atlas.AtlasMap.Mechanic;
import com.ascensionlib.atlas.AtlasMap.Twist;
import com.ascensionlib.atlas.ExpeditionLayout.Placed;
import com.ascensionlib.atlas.ExpeditionPlaces.Place;
import com.ascensionlib.atlas.Habitats.Candidate;
import com.ascensionlib.battle.ProfileZones;
import com.ascensionlib.web.SeasonLink;
import com.ascensionlib.web.WebUi;
import com.cobbleascend.domain.Rarity;
import com.cobbleascend.domain.v1.CharterRun;
import com.cobbleascend.domain.v1.CharterUnique;
import com.cobblemon.mod.common.CobblemonEntities;
import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.pokemon.Species;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntConsumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * One player's expedition while they are on it: the wild Pokemon, how many may still be caught, and the parts that make this one different (its
 * contract, side finds, twist and the map's own rule; each a {@link Part}). {@link ExpeditionWilds} keeps the runs and hears the game's events; its
 * class comment is the threat model for both.
 */
final class ExpeditionRun {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/Atlas");

    static final String TAG = "ascensionlib.expedition.";
    private static final int PER_TICK = 2, STRAY = 20;
    /** Ticks off the owner's isles before the run ends without them, and what a fall takes from a Short Night. */
    private static final int AWAY = 100, FALL = 300;
    private static final double SPARKLE_RANGE = 32;
    /** Ticks to stand in a way home while there is still something to stay for, and ticks offline after which the Charter is spent. */
    private static final int LEAVING = 40, OFFLINE = 6000;
    /** Ticks after a rejoin before the panel is opened again: the same wait as the main overlay's. */
    private static final int REJOINED = 100;
    /** With this many wilds left or fewer, the panel says where the nearest is; and how long the world is left before it is asked again to take one. */
    private static final int FEW = 3, AGAIN = 100;

    enum Role {
        WILD, HERD, CUB, GUARDIAN, PRIZE;

        /** Whether a Spooked run can scare it off: what a contract or a find needs never is. */
        boolean timid() { return this == WILD; }

        /** How many times a Skittish run's turns it stands for; 0 is that it never flees. */
        int patience() { return this == PRIZE ? 2 : this == GUARDIAN ? 0 : 1; }
    }

    enum How {
        CAUGHT, BEATEN, FLED, SCARED;

        boolean won() { return this == CAUGHT || this == BEATEN; }
    }

    /**
     * A wild Pokemon of the run, waiting to be set down or out there. When it moves to another isle the same Pokemon goes with it in a new body, so
     * it is never rolled again.
     */
    static final class Wild {
        final Species species;
        final int level;
        final Role role;
        Vec3 at;
        Placed isle;
        int tier;
        Rarity floor;
        boolean raised, glows;
        /** The owner has been told that it is about to break off. */
        boolean restless;
        /** The tick it is next tried to be set down, after the world would not take it. */
        int notBefore;
        /** Shiny whatever its own roll says. */
        boolean lucky;
        /** It has broken a ball that was the only one for it. */
        boolean wary;
        UUID body;
        Pokemon pokemon;
        Rarity rated;
        final ExpeditionHunt.Turns turns = new ExpeditionHunt.Turns();

        Wild(Species species, int level, Role role, int tier, Rarity floor) {
            this.species = species;
            this.level = level;
            this.role = role;
            this.tier = tier;
            this.floor = floor;
        }

        String name() { return species.getName(); }

        /** Made when first needed, and kept for good. */
        Pokemon pokemon() {
            if (pokemon == null) {
                var properties = new PokemonProperties();
                properties.setSpecies(species.getResourceIdentifier().toString());
                properties.setLevel(level);
                pokemon = properties.create();
                if (lucky) pokemon.setShiny(true);
                mark();
            }
            return pokemon;
        }

        private void mark() {
            if (tier > 1) pokemon.getPersistentData().putInt(ProfileZones.POKEMON_TIER_KEY, Math.min(tier, ProfileZones.MAX_TIER));
            if (floor != null) ProfileZones.markFloor(pokemon, floor);
        }
    }

    /** One of the things that make this run what it is. Every method is called on the server thread. */
    interface Part {
        /** Before anything else: which bridges are shut, how crowded and how rare each region is. */
        default void rules(ExpeditionRun run) {}

        /** Before anyone is set down: take places and put up sites. The contract goes first, so that the best places are its. */
        default void begin(ExpeditionRun run) {}

        /** Once the wilds are chosen. */
        default void settled(ExpeditionRun run) {}

        /** Every tick; {@code player} is null while the owner is away. */
        default void tick(ExpeditionRun run, ServerLevel level, ServerPlayer player) {}

        /** Five times a second while the owner is there: what only they see. */
        default void marks(ExpeditionRun run, ServerLevel level, ServerPlayer player, boolean calm) {}

        default void gone(ExpeditionRun run, Wild wild, How how) {}

        /** The run itself is about to stop this battle: nobody won it, and nobody left it. */
        default void stopped(UUID battle) {}

        /** A step of the contract was done. */
        default void stepped(ExpeditionRun run) {}

        /** The owner has set foot on another isle than the last. */
        default void entered(ExpeditionRun run, Placed isle) {}

        /** Why a bridge is not there, for an owner who stands before it, or null when it is not this part's doing. */
        default String shut(ExpeditionRun run, ExpeditionLayout.Bridge link) { return null; }

        /** One line, told on arrival, or null. */
        default String told() { return null; }

        default void end(ExpeditionRun run, ServerPlayer player) {}
    }

    /** A ball that hit a wild and will not hold it, until it has broken open: the wild's body, and whether the throw was a battle's turn. */
    record Miss(Entity ball, UUID wild, boolean inBattle) {}

    final UUID owner;
    final AtlasIsland.Island where;
    final AtlasExpedition.Ground ground;
    final Plan plan;
    final BlockPos camp;
    /** The Charter's own terms, and those terms as the plan plays them. */
    final CharterRun charter, terms;
    final int charterTier;
    final String tag = TAG + UUID.randomUUID();
    final ResourceKey<Level> dimension;
    final Random random = new Random();
    final ExpeditionHunt.Catches catches, prizeCatch;
    final ExpeditionHunt.Balls throwsAllowed;
    final ExpeditionHunt.Scouts scouts;
    /** Lights the star the Charter was set in, once the contract is done; null where there is no star (an operator's visit). */
    final Runnable onCharted;
    final String starId;
    /** Pays what a beaten boss drops, once a Charter; null on an operator's visit, which drops nothing. */
    final Runnable onSpoils;
    /** Pays what a beaten wild may drop, by its number among the beaten; null on an operator's visit. */
    final IntConsumer onBeaten;
    /** Hears that the Charter is spent for good; null where there is none. */
    private Runnable onSpent;
    private int beaten, knockedOut;
    /** Whether the clock has run out: the wilds are gone, and only the way home is left. */
    private boolean dark;
    /** Why the contract was lost, for the panel. */
    private String lost = "";

    final Habitats habitats;
    final ExpeditionPlaces places;
    final ExpeditionStages stages;
    final ExpeditionSites sites;
    final ExpeditionSpans spans;
    final ExpeditionRides rides;
    final ExpeditionQuests.Quest quest;
    /** What the Charter's unique adds, or null. */
    final Part unique;
    /** The boss of an ordinary run, or null. A Hunted run's is its hunter. */
    final ExpeditionBoss boss;
    final List<Part> parts = new ArrayList<>();
    /** The torn Charter this run is, or null on every other. */
    final TornCharters.Trip trip;
    private final Map<Species, Integer> drawn = new HashMap<>();

    final List<Wild> waiting = new ArrayList<>();
    /** By the body's entity ID. */
    final Map<UUID, Wild> out = new LinkedHashMap<>();
    /** Bodies scared off, fled or left behind. One whose chunk was unloaded at the time goes when it next loads. */
    final Set<UUID> gone = new HashSet<>();
    /** Balls that hold a reserved catch, until they capture or vanish, and those whose catch is the prize's own. */
    final Map<UUID, Entity> held = new HashMap<>();
    final Set<UUID> heldPrize = new HashSet<>();
    /** Balls that failed and have not broken open yet, by ball. */
    final Map<UUID, Miss> missed = new LinkedHashMap<>();

    HuntPanel.Outcome outcome = HuntPanel.Outcome.HUNTING;
    int ticks;
    /** Ticks added to the clock by what was found. */
    int extraTime;
    private int lastLeft = Integer.MAX_VALUE, away;
    /** Why the run ends with this tick, for the owner to read; null while it goes on. */
    String over;

    // what the parts set, and the rest of the run reads
    /** How crowded each region is (1 is usual), tiers its wilds are above the Charter's, who lives there, and how many wilds are kept back. */
    final double[] crowding = {1, 1, 1};
    final int[] regionTier = {0, 0, 0};
    final Habitat[] homes = new Habitat[3];
    int reserved, herd = 1;
    /** Regions where a Scouter shows nothing. */
    final Set<Integer> unscoutable = new HashSet<>();
    /** How far each part lets the owner see marks. */
    private final Map<Object, Double> sights = new HashMap<>();
    private boolean bonusGiven;
    private int revealedUntil;
    /** The isle the owner is on or was last on, and those they have been to. */
    Placed isle;
    final Set<Placed> seen = new HashSet<>();
    /** Where a fall leads back to: the isle last stood on, and the bridge it was reached by, or null when it was not by a bridge. */
    private Placed stood;
    private ExpeditionLayout.Bridge crossed, entrance;
    private final ExpeditionGate gate = new ExpeditionGate(this);

    private String lastPanel = "";
    private boolean panelOpen, panelTried;
    private Object connection;
    /** Whether the isle the owner is on is one they have been to before. */
    private boolean retracing;
    private int leaving, leavingAt, offline;
    /** The guide has heard that the owner is about to leave an open contract. */
    private boolean warned;

    ExpeditionRun(UUID owner, AtlasIsland.Island where, AtlasExpedition.Ground ground, Habitats habitats, CharterRun charter, int charterTier,
                  Runnable onCharted, String starId, Runnable onSpoils, IntConsumer onBeaten, Runnable onSpent, TornCharters.Trip trip) {
        this.owner = owner;
        this.trip = trip;
        this.where = where;
        this.ground = ground;
        this.plan = ground.plan();
        this.camp = where.centre();
        this.habitats = habitats;
        this.charter = charter;
        this.terms = trip != null ? charter : AtlasDirector.terms(charter, plan);          // few wilds, and no fewest there
        this.charterTier = Math.max(1, charterTier);
        this.onCharted = onCharted;
        this.starId = starId;
        this.onSpoils = onSpoils;
        this.onBeaten = onBeaten;
        this.onSpent = onSpent;
        this.dimension = where.sky().dimension;
        this.catches = new ExpeditionHunt.Catches(trip == null ? terms.catches() : trip.kind.prizeOnly ? 0 : trip.left);
        this.prizeCatch = new ExpeditionHunt.Catches(trip != null ? trip.left : 1);
        this.throwsAllowed = new ExpeditionHunt.Balls(terms.ballLimit());
        this.scouts = new ExpeditionHunt.Scouts(terms.scoutLimit(), terms.scoutCost());
        for (int i = 0; i < 3; i++) homes[i] = plan.map().regions().get(i).habitat();
        this.places = new ExpeditionPlaces(plan.layout(), ground.spots(), random);
        this.stages = new ExpeditionStages(plan.layout());
        this.sites = new ExpeditionSites(this);
        this.spans = new ExpeditionSpans(this);
        this.rides = new ExpeditionRides(this);
        this.isle = places.isle(new ExpeditionLayout.Cell(0, 0));
        this.stood = isle;
        seen.add(isle);
        this.quest = trip != null ? trip.quest() : ExpeditionQuests.of(plan.contract());
        parts.add(quest);
        if (plan.map().mechanic() != null) parts.add(ExpeditionMechanics.of(plan.map().mechanic()));
        if (plan.twist() != null) parts.add(ExpeditionTwists.of(plan.twist()));
        for (var rumor : plan.rumors()) parts.add(ExpeditionRumors.of(rumor));
        this.unique = ExpeditionUniques.of(terms.unique());
        if (unique != null) parts.add(unique);
        this.boss = !(unique instanceof ExpeditionStalker) && random.nextInt(100) < terms.bossPercent() ? new ExpeditionBoss() : null;
        if (boss != null) parts.add(boss);
    }

    ExpeditionLayout layout() { return plan.layout(); }

    // ------------------------------------------------------------------------------------------------------------------ setting out

    /** Works out who and what is where. Nothing is in the world yet. */
    void begin() {
        for (var part : parts) part.rules(this);
        for (var part : parts) part.begin(this);
        if (trip != null) return;                                                     // its quest has set out everyone there is
        for (var secret : layout().secrets()) {
            var isle = places.isle(secret.bridge().to());
            int count = secret.rumor() == null ? 1 : 2;
            reserved += count;
            for (int i = 0; i < count; i++) {
                var place = places.any(isle);
                if (place != null) raise(add(place, draw(isle.region()), Role.WILD));
            }
        }
        int count = Math.max(terms.wilds() / 2, terms.wilds() - reserved);
        for (var place : places.crowd(Math.max(1, count / herd), crowding)) {
            var pick = draw(place.isle().region());
            add(place, pick, Role.WILD);
            for (int i = 1; i < herd; i++) {
                var next = places.any(place.isle());
                if (next != null) add(next, pick, Role.WILD);
            }
        }
        for (var part : parts) part.settled(this);
    }

    /** What the owner is told on arrival. */
    void greet(ServerPlayer player) {
        title(player, plan.map().name(), quest.contract.label + ": " + quest.contract.line, 60);
        if (trip != null) {
            player.sendSystemMessage(Component.literal(quest.told() + " " + (trip.left > 0 ? trip.kind.prizeOnly ? "It is the only one you may keep from here." : "You may keep one Pokemon from here, so choose well." : "You have kept your one Pokemon from here.")
                    + " You can come back until it is finished.").withStyle(ChatFormatting.GREEN));
            return;
        }
        tell("island.arrive", SeasonLink.with("twist", plan.twist() == Twist.FOG_OF_WAR ? "fog" : plan.twist() == Twist.MIRROR ? "mirror" : plan.twist() == Twist.SILENT_RUN ? "silent" : ""));
        // what holds on every map of this kind waits under the pointer; what this Charter alone does is said
        var rules = Component.literal(plan.map().name()).withStyle(ChatFormatting.GREEN);
        for (var part : parts) {
            var line = part.told();
            if (line != null && part != unique && part != boss) rules.append(Component.literal("\n\n" + line).withStyle(part == quest ? ChatFormatting.AQUA
                    : part instanceof ExpeditionRumors.Find ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.YELLOW));
        }
        player.sendSystemMessage(Component.literal("Catch up to " + terms.catches() + " wild Pokemon, and the " + quest.contract.prize + " besides. ").withStyle(ChatFormatting.GREEN)
                .append(Component.literal("[Map rules]").withStyle(style -> style.withColor(ChatFormatting.AQUA).withUnderlined(true)
                        .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, rules)))));
        var special = new ArrayList<String>();
        for (var part : parts) if ((part == unique || part == boss) && part.told() != null) special.add(part.told());
        var costs = costs(terms);
        if (terms.evened()) costs.addAll(0, ExpeditionUniques.costs(terms).subList(unique == null ? 0 : 1, unique == null ? 1 : 2));
        special.addAll(costs);
        if (!special.isEmpty()) say(String.join(" ", special), ChatFormatting.GOLD);
    }

    /** What this run takes from the player, a sentence for each. */
    static List<String> costs(CharterRun terms) {
        var out = new ArrayList<String>();
        if (terms.ballLimit() > 0) out.add("You may throw " + terms.ballLimit() + " Poke Balls.");
        if (terms.minuteLimit() > 0) out.add("The night ends in " + terms.minuteLimit() + " minutes.");
        if (terms.wildsPerKnockout() > 0) out.add("Each knockout or missed ball scares " + terms.wildsPerKnockout() + " more away.");
        if (terms.fleeAfterTurns() > 0) out.add("A wild flees after " + terms.fleeAfterTurns() + " turns, and a missed ball is one. The one you came for stays twice as long.");
        if (terms.scoutLimit() == 0) out.add("No Scouters work here.");
        else if (terms.scoutLimit() > 0) out.add("You may scout " + terms.scoutLimit() + " wilds.");
        else if (terms.scoutCost() > 1) out.add("Scouting costs " + terms.scoutCost() + " Scouters.");
        return out;
    }

    // ------------------------------------------------------------------------------------------------------------------ wild Pokemon

    /** A species for a region: mostly of the habitat that lives there. */
    Candidate draw(int region) { return habitats.draw(homes[region], AtlasDirector.habitatShare(plan.dials()), drawn, random); }

    Wild add(Place place, Candidate pick, Role role) { return add(place, pick.species(), role, ExpeditionHunt.level(random), null); }

    Wild add(Place place, Species species, Role role, int level, Rarity floor) {
        var wild = make(species, level, role, ExpeditionHunt.tier(terms.rarityHalves(), random) + regionTier[place.isle().region()], floor);
        wild.at = place.at(camp);
        wild.isle = place.isle();
        waiting.add(wild);
        return wild;
    }

    /** What the season guide hears of a Charter's own run; an operator's visit and a torn Charter say nothing here. */
    void tell(String fact, com.google.gson.JsonObject with) { if (onCharted != null) SeasonLink.post(owner, fact, with); }

    /** A Pokemon rolled before the run, set out as it is. */
    Wild saved(Place place, Pokemon pokemon, Role role, Rarity floor) {
        var wild = new Wild(pokemon.getSpecies(), pokemon.getLevel(), role, 1, floor);
        wild.pokemon = pokemon;
        wild.at = place.at(camp);
        wild.isle = place.isle();
        waiting.add(wild);
        return wild;
    }

    /** Every wild of a run is made here, so that what a corrupted Charter promises of them holds for all. */
    Wild make(Species species, int level, Role role, int tier, Rarity floor) {
        var wild = new Wild(species, level, role, tier, null);
        wild.lucky = ExpeditionUniques.luck(terms);
        floor(wild, floor);
        return wild;
    }

    /** Puts a floor under a wild not yet set down. A One Throw run has one of its own, and the higher stands. */
    void floor(Wild wild, Rarity floor) {
        var least = terms.unique() == CharterUnique.ONE_THROW ? Rarity.EPIC : null;
        wild.floor = floor == null || least != null && least.ordinal() > floor.ordinal() ? least : floor;
    }

    /** The prize, not yet set down: level and habitat are its contract's, its floor the Charter's. */
    Wild prize(Place place, Species species, int level) {
        var wild = add(place, species, Role.PRIZE, level, AtlasDirector.prizeFloor(charterTier, plan.dials()));
        wild.glows = true;
        waiting.remove(wild);
        return wild;
    }

    /** One tier rarer, once in a wild's life. */
    void raise(Wild wild) {
        if (wild == null || wild.raised) return;
        wild.raised = true;
        wild.tier = Math.min(wild.tier + 1, ProfileZones.MAX_TIER);
        wild.rated = null;
        if (wild.pokemon != null) wild.mark();
    }

    boolean known(Wild wild) { return waiting.contains(wild) || out.containsValue(wild); }

    /** Every wild of the run that is still to be had. */
    List<Wild> about() {
        var all = new ArrayList<>(waiting);
        all.addAll(out.values());
        return all;
    }

    /** What a wild would be caught as. */
    Rarity rating(Wild wild) {
        if (wild.rated == null) {
            var service = AscensionApi.service();
            if (service.isEmpty()) return Rarity.COMMON;
            try {
                wild.rated = service.get().previewWild(wild.pokemon(), Math.max(1, wild.tier)).rarity();
            } catch (RuntimeException failure) {
                wild.rated = Rarity.COMMON;
            }
        }
        return wild.rated;
    }

    PokemonEntity body(ServerLevel level, Wild wild) { return wild.body != null && level.getEntity(wild.body) instanceof PokemonEntity body ? body : null; }

    /** Whether a wild is in a battle or a ball just now, and so may not be touched. */
    boolean engaged(ServerLevel level, Wild wild) {
        var body = body(level, wild);
        return body != null && (body.isBattling() || body.isBusy());
    }

    /** Where a wild is, or will be. */
    Vec3 position(ServerLevel level, Wild wild) {
        var body = level == null ? null : body(level, wild);
        return body != null ? body.position() : wild.at;
    }

    /**
     * Takes a wild to another place, as the same Pokemon in a new body; false while it is engaged. The old body goes now, or when its chunk loads.
     */
    boolean move(ServerLevel level, Wild wild, Place to) {
        if (to == null || !known(wild) || engaged(level, wild)) return false;
        if (wild.body != null) {
            var body = body(level, wild);
            out.remove(wild.body);
            gone.add(wild.body);
            wild.body = null;
            if (body != null) {
                var owner = owner(level);
                if (owner != null) ExpeditionMarks.puff(level, owner, body.position());
                body.discard();
            }
            waiting.add(wild);
        }
        wild.at = to.at(camp);
        wild.isle = to.isle();
        return true;
    }

    /** Takes a wild out of the run; false when it is engaged, unless {@code even} then. */
    boolean dismiss(ServerLevel level, Wild wild, boolean even) {
        if (!known(wild) || !even && engaged(level, wild)) return false;
        waiting.remove(wild);
        if (wild.body == null) return true;
        out.remove(wild.body);
        gone.add(wild.body);
        var body = body(level, wild);
        if (body == null) return true;
        if (body.isBattling()) {
            var battle = BattleRegistry.getBattle(body.getBattleId());
            if (battle != null) {
                if (unique != null) unique.stopped(battle.getBattleId());
                battle.stop();
            }
        }
        body.discard();
        return true;
    }

    /** A wild was caught, beaten, or left: the parts hear of it, and the prize ends the contract. */
    void gone(Wild wild, How how) {
        if (wild == quest.prize) {
            if (how.won()) finish(how);
            else lose("The " + quest.contract.prize + (how == How.FLED ? " broke off the fight and got away." : " got away."));
        }
        if (how == How.BEATEN) {
            knockedOut++;
            drop();
            spend(false);                                                             // what it taught the team stays theirs, so the run is not given back
        }
        for (var part : parts) part.gone(this, wild, how);
    }

    /** The one catch a run can earn on top of its Charter's; a second find that would pay it shows every rare wild for a while instead. */
    void bonusCatch(String why) {
        if (bonusGiven) {
            say(why + " Every rare wild shows itself for a minute.", ChatFormatting.LIGHT_PURPLE);
            reveal(1200);
            return;
        }
        bonusGiven = true;
        catches.more();
        say(why + " You may catch one more.", ChatFormatting.LIGHT_PURPLE);
        sound(SoundEvents.PLAYER_LEVELUP, 1.3f);
    }

    /** Every wild that is Epic or better shows, however far off. */
    void reveal(int forTicks) { revealedUntil = Math.max(revealedUntil, ticks + forTicks); }

    /** Whether the prize is out and has its catch of its own. On the first torn Charter it shares the one there is. */
    boolean prizeOpen() { return (trip == null || trip.kind.prizeOnly) && out.containsValue(quest.prize) && outcome == HuntPanel.Outcome.HUNTING && !prizeCatch.spent(); }

    // ------------------------------------------------------------------------------------------------------------------ the contract

    private void finish(How how) {
        if (outcome != HuntPanel.Outcome.HUNTING) return;
        outcome = how == How.CAUGHT ? HuntPanel.Outcome.CAUGHT : HuntPanel.Outcome.BEATEN;
        spend();
        LOG.info("Expedition hunt for slot {}: the {} {} {}", where.slot(), quest.contract.prize, quest.prize.name(), how);
        var player = player();
        if (player != null) won(player, how);                                         // the news first, and then what it pays
        if (trip != null) close();
        chart();
    }

    /** A torn Charter is finished for good; a failure is told rather than breaking the run. */
    private void close() {
        try {
            trip.finished();
            say("The gold gate behind the camp leads home.", ChatFormatting.AQUA);
        } catch (RuntimeException failure) {
            LOG.error("Could not finish torn Charter {} of {}", trip.number, owner, failure);
            say("This could not be saved just now. Tell an admin: this is logged.", ChatFormatting.RED);
        }
    }

    private void won(ServerPlayer player, How how) {
        panel(player);
        var line = "The " + quest.contract.prize + ", " + rating(quest.prize).displayName() + " " + quest.prize.name() + ", was " + (how == How.CAUGHT ? "caught" : "beaten") + ". ";
        title(player, onCharted != null ? "Island charted" : quest.contract.label + " complete", line.trim(), 70);
        sound(SoundEvents.PLAYER_LEVELUP, 1f);
        tell("island.won", null);
        say(line + (onCharted != null ? "The island is charted." : quest.contract.label + " complete."), ChatFormatting.GOLD);
    }

    /** The star lights, once: the store makes sure a repeat changes nothing, and a failure leaves it dark rather than breaking the run. */
    private void chart() {
        if (onCharted == null) return;
        try {
            onCharted.run();
        } catch (RuntimeException failure) {
            LOG.error("Could not chart the star, or pay the map's Charter, for slot {}", where.slot(), failure);
            say("The island or the map's Charter could not be saved just now. Tell an admin: this is logged.", ChatFormatting.RED);
        }
    }

    /** Something was taken from the run, or it is over: from now on a server that stops does not owe the Charter back. */
    void spend() { spend(true); }

    /** As {@link #spend()}; not {@code now} is within the second, together with what the other runs did in it. */
    private void spend(boolean now) {
        var tell = onSpent;
        if (tell == null) return;
        try {
            tell.run();
            onSpent = null;
            if (now) com.ascensionlib.SharedSave.now();
            else com.ascensionlib.SharedSave.soon();
        } catch (RuntimeException failure) {                                       // asked again at the next thing taken
            LOG.error("Could not mark the Charter of slot {} spent", where.slot(), failure);
        }
    }

    /** What the boss drops is paid: the store makes sure a repeat pays nothing, and a failure is told rather than breaking the run. */
    void spoils() {
        if (onSpoils == null) return;
        spend();
        try {
            onSpoils.run();
        } catch (RuntimeException failure) {
            LOG.error("Could not pay the boss's drops for slot {}", where.slot(), failure);
            say("The boss's drops could not be paid just now. Tell an admin: this is logged.", ChatFormatting.RED);
        }
    }

    /**
     * A wild was beaten, and may drop something. Only as many as the Charter itself holds: what a mechanic, a twist or a contract adds past that
     * drops nothing, so no map is a farm.
     */
    private void drop() {
        if (onBeaten == null || beaten >= terms.wilds()) return;
        try {
            onBeaten.accept(beaten++);
        } catch (RuntimeException failure) {
            LOG.error("Could not pay what a wild dropped for slot {}", where.slot(), failure);
            say("What it dropped could not be paid just now. Tell an admin: this is logged.", ChatFormatting.RED);
        }
    }

    void lose(String why) {
        if (outcome != HuntPanel.Outcome.HUNTING) return;
        outcome = HuntPanel.Outcome.LOST;
        lost = why;
        spend();
        tell("island.lost", null);
        say(why + (onCharted != null ? " The island stays dark." : ""), ChatFormatting.RED);
        var player = player();
        if (player != null) {
            title(player, quest.contract.label + " lost", why, 60);
            panel(player);
        }
        sound(SoundEvents.BEACON_DEACTIVATE, 1f);
    }

    /** Whether an isle can be walked to by the time so many steps are done, on a map whose steps open its ways. */
    boolean openAt(Placed isle, int steps) { return !plan.has(Mechanic.THORNS) || stages.reach(steps).contains(isle.cell()); }

    // ------------------------------------------------------------------------------------------------------------------ what the owner hears and sees

    ServerPlayer player() {
        var server = AscensionApi.server();
        var player = server == null ? null : server.getPlayerList().getPlayer(owner);
        return player != null && player.level().dimension().equals(dimension) && player.isAlive() && !com.ascensionlib.Departures.gone(player) ? player : null;
    }

    ServerPlayer owner(ServerLevel level) { return level.getPlayerByUUID(owner) instanceof ServerPlayer player && player.isAlive() && !com.ascensionlib.Departures.gone(player) ? player : null; }

    boolean busy(ServerPlayer player) { return player.isSpectator() || BattleRegistry.getBattleByParticipatingPlayer(player) != null; }

    void say(String line, ChatFormatting colour) {
        var player = player();
        if (player != null) player.sendSystemMessage(Component.literal(line).withStyle(colour));
    }

    /** A short line over the hotbar. */
    void hint(String line) {
        var player = player();
        if (player != null) player.displayClientMessage(Component.literal(line).withStyle(ChatFormatting.GOLD), true);
    }

    void title(ServerPlayer player, String title, String under, int stay) {
        player.connection.send(new ClientboundSetTitlesAnimationPacket(10, stay, 20));
        player.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal(under).withStyle(ChatFormatting.YELLOW)));
        player.connection.send(new ClientboundSetTitleTextPacket(Component.literal(title).withStyle(ChatFormatting.GOLD)));
    }

    void sound(SoundEvent sound, float pitch) {
        var player = player();
        if (player != null) player.level().playSound(null, player.blockPosition(), sound, SoundSource.PLAYERS, 1f, pitch);
    }

    /** A find: the light, the chime and the line that go with it. */
    void found(Vec3 at, String line) {
        var player = player();
        if (player == null) return;
        ExpeditionMarks.burst(player.serverLevel(), player, at);
        sound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.2f);
        say(line, ChatFormatting.AQUA);
    }

    /** How far the owner may see marks while this part has its say; the shortest wins. */
    void sight(Object part, double range) { sights.put(part, range); }

    double sight() { return sights.values().stream().mapToDouble(Double::doubleValue).min().orElse(400); }

    /** The way from one place to another as the owner is told it: a map of mirrors turns it about. */
    String way(double dx, double dz) {
        if (plan.has(Mechanic.MIRRORED)) dx = -dx;                                    // left for right
        if (plan.has(Twist.MIRROR)) { dx = -dx; dz = -dz; }                           // and there for here
        return ExpeditionHunt.compass((int) dx, (int) dz);
    }

    /** Where something is from where the owner stands: "120 m north", or only the way in a fog. */
    String toward(ServerPlayer player, Vec3 at) {
        var way = way(at.x - player.getX(), at.z - player.getZ());
        return plan.has(Twist.FOG_OF_WAR) ? "Somewhere " + way : HuntPanel.metres(Math.sqrt(at.distanceToSqr(player.position()))) + " m " + way;
    }

    // ------------------------------------------------------------------------------------------------------------------ every tick

    void tick(ServerLevel level) {
        ticks++;
        var player = owner(level);
        if (left(level, player)) return;
        if (!dark && clockRunOut(player)) fallDark(level);
        held.entrySet().removeIf(ball -> {
            if (!ball.getValue().isRemoved()) return false;
            catches.release(ball.getKey());
            prizeCatch.release(ball.getKey());
            heldPrize.remove(ball.getKey());
            return true;
        });
        brokenOpen(level);
        flee(level);
        if (player != null && ticks % 5 == 0) walk(player);
        rides.tick(level, player);
        if (!dark) sites.tick(level, player);
        spans.tick(level);
        for (var part : parts) part.tick(this, level, player);
        if (dark) waiting.clear();                                                    // whatever a part would still send out
        setDown(level);
        if (ticks % 40 == 0) bringBack(level);
        if (player == null) return;
        if (ticks % 4 == 0) marks(level, player);
        if (ticks % 20 == 0 || ticks == 1) panel(player);
        if (gate.tick(level, player)) AtlasIsland.home(player);                       // which ends the run: nothing may follow
    }

    /**
     * The clock has run out: a contract still open is lost, and everything wild goes. The run itself goes on, with its bridges and the gate home,
     * until the owner leaves, so that nobody is left at the far end of a dark map.
     */
    private void fallDark(ServerLevel level) {
        dark = true;
        LOG.info("Expedition hunt for slot {}: the night is over after {} ticks", where.slot(), ticks);
        boolean open = outcome == HuntPanel.Outcome.HUNTING;
        lose("The night is over.");
        say(open ? "The wild Pokemon have gone." : "The night is over, and the wild Pokemon have gone.", ChatFormatting.RED);
        for (var part : boss != null ? List.of(boss) : unique instanceof ExpeditionStalker ? List.of(unique) : List.<Part>of()) {
            part.end(this, player());
            parts.remove(part);
        }
        waiting.clear();
        for (var wild : List.copyOf(out.values())) dismiss(level, wild, true);
    }

    private int ticksLeft() { return terms.minuteLimit() * 1200 + extraTime - ticks; }

    /** Whether the owner is on the server and in another world, and has been for long enough that the run is over. */
    private boolean left(ServerLevel level, ServerPlayer player) {
        var gone = player != null ? null : level.getServer().getPlayerList().getPlayer(owner);
        away = gone != null && gone.isAlive() && !gone.level().dimension().equals(dimension) ? away + 1 : 0;
        if (away > AWAY) over = "You left.";
        // logging out does not wait for a restart to give a poor run back; a crash while playing still does
        offline = level.getServer().getPlayerList().getPlayer(owner) == null ? offline + 1 : 0;
        if (offline == OFFLINE) spend();
        return over != null;
    }

    /** Counts the tick against the clock, warning as it runs down; true once it is over and the run with it. It stands still in a battle. */
    private boolean clockRunOut(ServerPlayer player) {
        if (terms.minuteLimit() == 0) return false;
        if (player != null && BattleRegistry.getBattleByParticipatingPlayer(player) != null) extraTime++;
        int left = ticksLeft();
        var warning = passed(left, 200) ? "10 seconds" : passed(left, 1200) ? "1 minute" : passed(left, 6000) ? "5 minutes" : null;
        lastLeft = left;
        if (warning != null) say("The night ends in " + warning + ".", ChatFormatting.RED);
        return left <= 0;
    }

    private boolean passed(int left, int mark) { return lastLeft != Integer.MAX_VALUE && lastLeft > mark && left <= mark; }

    /**
     * Puts the owner back on the isle they last stood on, where they came onto it. False when there is none with a way off it: then the camp is the
     * place. On a Short Night it takes some of the night.
     */
    boolean setBack(ServerPlayer player, String why) {
        if (terms.minuteLimit() > 0 && outcome == HuntPanel.Outcome.HUNTING) {
            extraTime -= FALL;
            say("That cost you " + FALL / 20 + " seconds of the night.", ChatFormatting.RED);
        }
        rides.stop();
        // where bridges come and go with the owner, there is always a way on, though none that stands all the way back
        boolean follows = plan.has(Mechanic.LANTERN_PATHS) || plan.has(Mechanic.VINES);
        if (stood.camp() || !follows && !spans.home(stood.cell())) return false;
        var by = entrance != null ? entrance : spans.every().stream().map(b -> b.link).filter(l -> l.touches(stood.cell()) && spans.up(l)).findFirst().orElse(null);
        if (by == null) return false;
        var at = spans.pad(by, stood.cell());
        double dx = camp.getX() + 0.5 + stood.cell().x() * AtlasExpedition.SPACING - at.x, dz = camp.getZ() + 0.5 + stood.cell().z() * AtlasExpedition.SPACING - at.z;
        player.teleportTo(player.serverLevel(), at.x, at.y, at.z, Set.of(), (float) Math.toDegrees(Math.atan2(-dx, dz)), 0f);
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance = 0;
        sites.settle(at);
        hint(why + " Back to " + stood.name() + ".");
        sound(SoundEvents.ENDERMAN_TELEPORT, 1.3f);
        return true;
    }

    /** Notes the isle the owner is on, and names it the first time. */
    private void walk(ServerPlayer player) {
        var here = places.under(player.getX() - camp.getX(), player.getZ() - camp.getZ());
        var bridge = spans.under(player);
        ExpeditionMechanics.brisk(player, bridge != null || retracing && here == isle);
        player.getFoodData().setExhaustion(0);                                        // the walk is long, and hunger is no part of it
        if (bridge == null && here != null && !busy(player)) shutWay(player, here);
        if (bridge != null) crossed = bridge.link;
        else if (here != null && here != stood && player.onGround() && !rides.riding() && player.getY() >= camp.getY() + here.height() - 8) {
            stood = here;
            entrance = crossed != null && crossed.touches(here.cell()) ? crossed : null;
        }
        if (here == null || here == isle || player.getY() < camp.getY() + here.height() - 8) return;
        isle = here;
        retracing = !seen.add(here);
        if (!retracing && !rides.riding()) hint(capital(here.name()) + "  \u00b7  " + seen.size() + " of " + layout().islands().size() + " isles" + (plan.has(Twist.SILENT_RUN) ? "" : company(here)));
        for (var part : parts) part.entered(this, here);
    }

    /** Says why a bridge the owner has walked up to is not there, and when it will be. */
    private void shutWay(ServerPlayer player, Placed here) {
        for (var bridge : spans.every()) {
            var link = bridge.link;
            if (!link.touches(here.cell()) || spans.up(link) || layout().secret(link.from()) || layout().secret(link.to())) continue;
            if (spans.pad(link, here.cell()).distanceToSqr(player.position()) > 12) continue;
            var line = parts.stream().map(part -> part.shut(this, link)).filter(java.util.Objects::nonNull).findFirst().orElse(null);
            if (line != null) hint(line);
            return;
        }
    }

    /**
     * Whether the owner, who stands in a way home, goes. While there is still something to stay for they must stand in it for a moment: it ends the
     * run for good, and a step back on arrival should not.
     */
    boolean goingHome(ServerPlayer player) {
        if (busy(player)) return false;
        if (outcome != HuntPanel.Outcome.HUNTING && (about().isEmpty() || catches.caught() >= catches.limit())) return true;
        leaving = ticks - leavingAt > 2 ? 1 : leaving + 1;
        leavingAt = ticks;
        if (leaving == 1 && !warned && outcome == HuntPanel.Outcome.HUNTING) {
            warned = true;
            tell("island.going_home", null);
        }
        if (leaving % 4 == 1) hint(trip != null ? "Going home. You can come back  " + ExpeditionSites.bar(leaving, LEAVING) : "Going home ends this run  " + ExpeditionSites.bar(leaving, LEAVING));
        return leaving >= LEAVING;
    }

    /** How many wilds are on an isle, for the line that names it. */
    private String company(Placed here) {
        long wild = about().stream().filter(w -> w.isle == here && w != quest.prize).count();
        return "  \u00b7  " + (wild == 0 ? "nothing wild here" : wild + " wild here");
    }

    /** The way to the nearest wild when few are left, or null: never to one on a hidden isle, which is told of nowhere. */
    private String lastOnes(ServerPlayer player) {
        var all = about().stream().filter(w -> w != quest.prize).toList();
        if (all.isEmpty() || all.size() > FEW) return null;
        return all.stream().filter(w -> !layout().secret(w.isle.cell())).map(w -> position(player.serverLevel(), w))
                .min(Comparator.comparingDouble(at -> at.distanceToSqr(player.position()))).map(at -> toward(player, at)).orElse(null);
    }

    /**
     * What only the owner sees: beams on what is to be found, one on the prize once it is out, and a sparkle in the rarity colour over wilds that
     * are Epic or better.
     */
    private void marks(ServerLevel level, ServerPlayer player) {
        boolean calm = AscensionApi.calmEffects(player.getUUID());
        sites.marks(level, player, calm);
        var prize = quest.prize;
        if (known(prize) && outcome == HuntPanel.Outcome.HUNTING) {
            var at = position(level, prize);
            if (at.distanceToSqr(player.position()) <= sight() * sight()) {
                ExpeditionMarks.beam(level, player, at, ExpeditionMarks.RED, ticks, calm);
                ExpeditionMarks.gem(level, player, at, prize.floor, ticks);
            }
        }
        for (var part : parts) part.marks(this, level, player, calm);
        if (ticks % 20 != 0 || AscensionApi.service().isEmpty()) return;
        boolean all = revealedUntil > ticks, moonless = plan.has(Twist.MOONLESS);
        double range = all ? 400 : Math.min(sight(), SPARKLE_RANGE);
        for (var wild : all ? about() : List.copyOf(out.values())) {
            var body = body(level, wild);
            if (body != null && body.isBattling() || body == null && !all) continue;
            var at = position(level, wild);
            if (at.distanceToSqr(player.position()) > range * range) continue;
            var colour = ExpeditionMarks.sparkle(rating(wild));
            if (colour == null && moonless) colour = ExpeditionMarks.colour(0xc8c8d8);
            if (colour == null) continue;
            double top = body == null ? 1.6 : body.getBbHeight() + 0.4;
            if (all) for (int h = 0; h < 6; h++) level.sendParticles(player, new DustParticleOptions(colour, 1.8f), true, at.x, at.y + top + h, at.z, 1, 0.1, 0.1, 0.1, 0);
            else level.sendParticles(player, new DustParticleOptions(colour, 1.2f), false, at.x, at.y + top, at.z, calm ? 1 : 3, 0.25, 0.15, 0.25, 0);
        }
    }

    /** Wilds that have fought for as long as a Skittish run lets them break off and are gone. */
    private void flee(ServerLevel level) {
        if (terms.fleeAfterTurns() == 0) return;
        for (var wild : List.copyOf(out.values())) {
            var body = body(level, wild);
            if (body == null || !body.isBattling() || wild.role.patience() == 0) continue;
            var battle = BattleRegistry.getBattle(body.getBattleId());
            if (battle == null) continue;
            int left = terms.fleeAfterTurns() * wild.role.patience() - wild.turns.played(battle.getBattleId(), battle.getTurn());
            if (left <= 0) leave(level, wild);
            else if (left == 1 && !wild.restless) {
                wild.restless = true;
                say((wild == quest.prize ? "The " + quest.contract.prize : "The wild " + wild.name()) + " will break off after this turn.", ChatFormatting.GOLD);
            }
        }
    }

    /** A wild that has had enough breaks off and is gone. */
    void leave(ServerLevel level, Wild wild) {
        if (!dismiss(level, wild, true)) return;
        LOG.info("Expedition hunt for slot {}: {} fled", where.slot(), wild.name());
        if (wild != quest.prize) say("The wild " + wild.name() + " fled.", ChatFormatting.RED);
        gone(wild, How.FLED);
    }

    /** Balls that failed and have now broken open cost what a Skittish or Spooked run takes for a miss. */
    private void brokenOpen(ServerLevel level) {
        for (var miss : List.copyOf(missed.entrySet())) {
            if (!miss.getValue().ball().isRemoved()) continue;
            missed.remove(miss.getKey());
            var wild = out.get(miss.getValue().wild());
            if (wild != null && wild.wary) {
                if (wild.role != Role.GUARDIAN) { leave(level, wild); continue; }
                say("The wild " + wild.name() + " will not be held now. It must be beaten.", ChatFormatting.RED);  // others wait on it, so it stays
            }
            if (terms.wildsPerKnockout() > 0) scare(level, wild, "miss");
            if (terms.fleeAfterTurns() > 0 && !miss.getValue().inBattle() && wild != null && wild.role.patience() > 0
                    && wild.turns.miss() >= terms.fleeAfterTurns() * wild.role.patience()) leave(level, wild);
        }
    }

    /** On a Spooked run others leave: unseen ones first, then those farthest from the player, never {@code spared}. */
    void scare(ServerLevel level, Wild spared, String cause) {
        var player = owner(level);
        var from = player != null ? player.position() : camp.getCenter();
        var timid = new ArrayList<Wild>();
        for (int i = waiting.size() - 1; i >= 0; i--) if (waiting.get(i).role.timid()) timid.add(waiting.get(i));
        out.values().stream().filter(w -> w != spared && w.role.timid()).sorted(Comparator.comparingDouble(w -> -w.at.distanceToSqr(from))).forEach(timid::add);
        timid.sort(Comparator.comparing(w -> quest.wants(this, w)));                  // what the contract still needs goes last
        int fled = 0;
        for (var wild : timid) {
            if (fled == terms.wildsPerKnockout()) break;
            if (!dismiss(level, wild, false)) continue;
            fled++;
            gone(wild, How.SCARED);
        }
        LOG.info("Expedition hunt for slot {}: a {} scared {} away", where.slot(), cause, fled);
        if (fled > 0) say("The " + cause + " scared " + fled + " more wild Pokemon away.", ChatFormatting.RED);
    }

    /** A few of the waiting wilds, wherever the ground is loaded enough to hold them. */
    private void setDown(ServerLevel level) {
        int done = 0;
        for (var wild : List.copyOf(waiting)) {
            if (done == PER_TICK) return;
            if (wild.notBefore > ticks || !level.isPositionEntityTicking(BlockPos.containing(wild.at))) continue;
            waiting.remove(wild);
            done++;
            try {
                var entity = new PokemonEntity(level, wild.pokemon(), CobblemonEntities.POKEMON);
                if (wild.glows) entity.setGlowingTag(true);                           // a glow the owner can find it by from a way off
                entity.moveTo(wild.at.x, wild.at.y, wild.at.z, level.getRandom().nextFloat() * 360f, 0f);
                entity.setPersistenceRequired();                                      // it waits for the player however long they take
                entity.addTag(tag);
                wild.body = entity.getUUID();
                out.put(wild.body, wild);
                if (!level.addFreshEntity(entity)) {
                    LOG.warn("The world would not take a wild {} at {}", wild.name(), BlockPos.containing(wild.at));
                    later(wild);
                }
            } catch (RuntimeException failure) {
                LOG.error("Could not set down a wild {}", wild.name(), failure);
                later(wild);
            }
        }
    }

    /** A wild that could not be set down waits and is tried again: a contract may need it. */
    private void later(Wild wild) {
        if (wild.body != null) out.remove(wild.body);
        wild.body = null;
        wild.notBefore = ticks + AGAIN;
        waiting.add(wild);
    }

    /** Wilds that fell, flew or walked off are put back where they were. */
    private void bringBack(ServerLevel level) {
        for (var wild : out.values()) {
            var body = body(level, wild);
            if (body == null || body.isBattling() || body.isBusy()) continue;
            double dx = body.getX() - wild.at.x, dz = body.getZ() - wild.at.z;
            if (body.getY() >= AtlasIsland.LOST && body.getY() >= wild.at.y - 12 && dx * dx + dz * dz <= STRAY * STRAY) continue;
            body.teleportTo(wild.at.x, wild.at.y, wild.at.z);
            body.setDeltaMovement(Vec3.ZERO);
            body.fallDistance = 0;
        }
    }

    /** It never began: whatever part of it is there goes, without a word, and its Charter is not spent. */
    void scrap(MinecraftServer server) {
        onSpent = null;
        var level = server.getLevel(dimension);
        var clean = new ArrayList<Runnable>();
        clean.add(rides::stop);
        clean.add(() -> gate.close(level));
        for (var part : parts) clean.add(() -> part.end(this, server.getPlayerList().getPlayer(owner)));
        if (level != null) for (var wild : List.copyOf(out.values())) clean.add(() -> dismiss(level, wild, true));
        for (var each : clean) {
            try {
                each.run();
            } catch (RuntimeException failure) {
                LOG.warn("Part of a run that never began was not taken away", failure);
            }
        }
    }

    /** The run is over: its wilds go, and nothing more of it can be caught. */
    void end(MinecraftServer server) {
        var leaver = server.getPlayerList().getPlayer(owner);
        // a ball that already holds one may still close after the run is gone, and nobody would count it then
        if (trip != null && !held.isEmpty() && trip.held != null) trip.caught(trip.held);
        spend();
        rides.stop();
        gate.close(server.getLevel(dimension));
        if (leaver != null) ExpeditionMechanics.ground(leaver);
        for (var part : parts) part.end(this, leaver);
        if (leaver != null) {
            tell("island.leave", null);
            if (trip != null && outcome == HuntPanel.Outcome.HUNTING) SeasonLink.post(leaver, "torn.left", SeasonLink.with("n", trip.number));
            if (panelOpen) {
                WebUi.emitTo(leaver, PANEL, "hunt", "{\"on\":false}");                // a bridge that cannot close the layer still empties it
                WebUi.closeLayer(leaver, PANEL);
            }
            if (outcome == HuntPanel.Outcome.HUNTING && onCharted != null)
                leaver.sendSystemMessage(Component.literal("The expedition is over, and the island stays dark.").withStyle(ChatFormatting.RED));
            if (catches.caught() + prizeCatch.caught() + knockedOut > 0)
                leaver.sendSystemMessage(Component.literal("This run: " + (catches.caught() + prizeCatch.caught()) + " caught, " + knockedOut + " beaten, " + seen.size() + " of "
                        + layout().islands().size() + " isles, " + HuntPanel.clock(ticks / 20) + ".").withStyle(ChatFormatting.GRAY));
        }
        waiting.clear();
        var level = server.getLevel(dimension);
        if (level != null) for (var wild : List.copyOf(out.values())) dismiss(level, wild, true);     // unloaded ones go as they load
    }

    // ------------------------------------------------------------------------------------------------------------------ the panel

    /** The hunt panel's page: a HUD layer of the Snobblemon GUI (layout tools/gen_ui_hunt.py there). */
    private static final String PANEL = "hunt.html";

    /**
     * Sends the panel when it changed: opened at the first send (once per run; a player without the Snobblemon Client or with an old one simply has no
     * panel, and the chat lines say the same things), then a short JSON only when it differs from the last.
     */
    private void panel(ServerPlayer player) {
        if (connection != player.connection) {                                         // they left the server and came back: the panel went with them
            if (connection != null && player.tickCount < REJOINED) return;             // asked too soon, their client cannot show it yet
            connection = player.connection;
            panelOpen = panelTried = false;
            lastPanel = "";
        }
        if (!panelOpen) {
            if (panelTried) return;
            panelTried = true;
            panelOpen = WebUi.openLayer(player, PANEL);
            if (!panelOpen) return;
        }
        String json = HuntPanel.json(facts(player)).toString();
        if (json.equals(lastPanel)) return;
        lastPanel = json;
        WebUi.emitTo(player, PANEL, "hunt", json);
    }

    private HuntPanel.Facts facts(ServerPlayer player) {
        var prize = quest.prize;
        boolean hunting = outcome == HuntPanel.Outcome.HUNTING;
        String at = hunting && known(prize) ? toward(player, position(player.serverLevel(), prize)) : null;
        return new HuntPanel.Facts(starId, plan.map().name(), where.type(), quest.contract.prize, quest.letters(this), prize.floor, prize.level, at, rows(player, at), plan.twist() == null ? "" : plan.twist().label,
                trip != null && trip.kind.prizeOnly ? prizeCatch.caught() : catches.caught(), trip != null && trip.kind.prizeOnly ? prizeCatch.limit() : catches.limit(), (int) about().stream().filter(w -> w != prize).count(), lastOnes(player), !dark && terms.minuteLimit() > 0 ? Math.max(0, ticksLeft() / 20) : 0, outcome,
                hunting ? quest.contract.line : lost, onCharted != null);
    }

    /** The contract's steps, and once they are done what is left of it: the prize itself. */
    private List<HuntPanel.Row> rows(ServerPlayer player, String prizeAt) {
        var rows = new ArrayList<>(quest.rows(this, player));
        if (outcome == HuntPanel.Outcome.LOST)                                        // nothing leads anywhere now
            rows.replaceAll(row -> row.state().equals("done") ? row : new HuntPanel.Row(row.title(), "Not done", "todo"));
        if (prizeAt != null && rows.stream().noneMatch(row -> row.state().equals("next")))
            rows.add(new HuntPanel.Row("Catch or beat the " + quest.contract.prize, capital(quest.prize.isle.name()) + " \u00b7 " + prizeAt, "next"));
        return rows;
    }

    /** Whether a map's gates still stand between the camp and an isle. */
    boolean shutOff(Placed there) { return plan.map().mechanic() != null && GATED.contains(plan.map().mechanic()) && !spans.home(there.cell()); }

    private static final Set<Mechanic> GATED = Set.of(Mechanic.THORNS, Mechanic.SIEGE_GATES, Mechanic.MASTERS, Mechanic.BRACKET, Mechanic.CHARGE, Mechanic.RAINBOW_STAIRS,
            Mechanic.RIDDLES);

    /** For the test command. */
    String state() {
        var line = "\"" + plan.map().name() + "\" " + plan.contract() + " " + plan.map().mechanic() + " " + plan.twist() + " " + plan.rumors()
                + ": waiting " + waiting.size() + ", set down " + out.size() + ", caught " + catches.caught() + " of " + catches.limit() + " +" + prizeCatch.caught()
                + ", throws left " + (throwsAllowed.limited() ? throwsAllowed.left() : "any") + ", seconds " + ticks / 20 + ", steps " + quest.done + " of " + quest.total()
                + ", " + outcome + (unique instanceof ExpeditionStalker hunter ? ", hunter " + hunter.state(this) : terms.unique() != null ? ", " + terms.unique() : "")
                + (boss == null ? "" : ", boss " + boss.state())
                + ", " + spans.state() + ", isle " + isle.name() + ", seen " + seen.size();
        return line + "; prize " + quest.prize.name() + (known(quest.prize) ? " (out) " : " (hidden) ") + at(quest.prize.at);
    }

    static String at(Vec3 at) { return Math.round(at.x - 0.5) + " " + Math.round(at.y) + " " + Math.round(at.z - 0.5); }

    static String capital(String word) { return word.isEmpty() ? word : Character.toUpperCase(word.charAt(0)) + word.substring(1); }
}
