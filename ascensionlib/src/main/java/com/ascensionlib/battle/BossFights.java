package com.ascensionlib.battle;

import com.ascensionlib.atlas.BossMind;
import com.cobbleascend.domain.v1.BattleFx;
import com.cobblemon.mod.common.api.battles.interpreter.BattleMessage;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.actor.AIBattleActor;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.events.battles.BattleStartedEvent;
import com.cobblemon.mod.common.api.moves.Moves;
import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.battles.ShowdownInterpreter;
import com.cobblemon.mod.common.battles.dispatch.InterpreterInstruction;
import com.cobblemon.mod.common.net.messages.client.effect.SpawnSnowstormEntityParticlePacket;
import com.cobblemon.mod.common.net.messages.client.animation.PlayPosableAnimationPacket;
import com.cobblemon.mod.common.pokemon.Pokemon;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import kotlin.Unit;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.world.BossEvent.BossBarColor;
import net.minecraft.world.BossEvent.BossBarOverlay;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The six constellation bosses (docs/FAKEMON-FIGHTS.md). The rules run in {@code ext-ascensionlib-bosses.js}; this marks which wild Pokemon fights
 * by them, draws the one bar that shows its planets, heat, sand and so on, and changes its form when the script says a stage has begun.
 *
 * <p>Only a marked Pokemon has any of it: one a player has caught is an ordinary Pokemon of its species. A fight that ends without a knockout leaves
 * nothing behind: the boss is made whole, in its first form, when the next battle with it starts.
 */
public final class BossFights {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/Fights");
    private static final String KEY = "ascensionlib_fight";
    /** Set beside {@link #KEY} on one that is to be worn down and caught. */
    private static final String CALLING = "ascensionlib_calling";
    private static final int LEVEL = 100;
    /** Hears of a Calling that is won, once its battle has shown it. */
    private static Consumer<PokemonBattle> yielded = battle -> {};

    /** Its size in its arena, its four moves, the form of each stage ("" for none), how far into the change the form switches, and its bar. */
    enum Boss {
        ORROWL(2.8f, List.of("psyshock", "flashcannon", "airslash", "shadowball"), "phase-two", "", 2.6f, 5.6f, BossBarColor.YELLOW),
        RIMEWYRM(2.4f, List.of("icebeam", "dragonpulse", "auroracollapse", "earthquake"), "unbound", "last_stand", 3.5f, 7f, BossBarColor.BLUE),
        ANVILOX(2.2f, List.of("hammerfall", "heatcrash", "earthquake", "stoneedge"), "", "furnace_open", 2.4f, 5f, BossBarColor.RED),
        PHAROLUME(2.5f, List.of("surf", "shadowball", "lastbeacon", "icebeam"), "", "last_stand", 3.5f, 7f, BossBarColor.WHITE),
        MYCELUNE(2.2f, List.of("moonblast", "sludgebomb", "midnightbloom", "psychic"), "moonlit", "", 2.5f, 5.6f, BossBarColor.PINK),
        CHRONUBIS(2.8f, List.of("earthquake", "shadowclaw", "crunch", "stoneedge"), "phase-two", "", 2.6f, 5.6f, BossBarColor.YELLOW);

        final float size, turns, lasts;
        final List<String> moves;
        final String half, last;
        final BossBarColor colour;

        Boss(float size, List<String> moves, String half, String last, float turns, float lasts, BossBarColor colour) {
            this.size = size;
            this.moves = moves;
            this.half = half;
            this.last = last;
            this.turns = turns;
            this.lasts = lasts;
            this.colour = colour;
        }

        String id() { return name().toLowerCase(java.util.Locale.ROOT); }

        static Boss of(String id) {
            for (var boss : values()) if (boss.id().equals(id)) return boss;
            return null;
        }
    }

    private static final Map<UUID, ServerBossEvent> BARS = new HashMap<>();
    /** A form to put on at a tick; {@code hides} also takes it out of sight, as Rimewyrm under its lake. */
    private record Change(int at, Pokemon pokemon, String form, boolean hides) {}
    private static final List<Change> CHANGES = new java.util.ArrayList<>();
    /** Who is out of sight, by battle, so that a fight cut short shows it again. */
    private static final Map<UUID, Pokemon> FIGHTERS = new HashMap<>();
    private static int ticks;

    private BossFights() {}

    public static List<String> names() { return java.util.Arrays.stream(Boss.values()).map(Boss::id).toList(); }

    /** A boss ready to be set down: level 100, its size, its moves, not to be caught, and marked to fight by its rules. Null when its species is not here. */
    public static Pokemon create(String name) {
        var boss = Boss.of(name);
        if (boss == null || com.cobblemon.mod.common.api.pokemon.PokemonSpecies.getByName(name) == null) return null;
        var pokemon = PokemonProperties.Companion.parse(name + " level=" + LEVEL + " uncatchable=yes").create();
        pokemon.setScaleModifier(boss.size);
        var moves = boss.moves.stream().map(Moves::getByName).filter(java.util.Objects::nonNull).toList();
        if (moves.size() < boss.moves.size()) LOG.warn("{} is missing moves: it was given {} of {}", name, moves.size(), boss.moves);
        if (!moves.isEmpty()) {
            pokemon.getMoveSet().clear();
            moves.forEach(move -> pokemon.getMoveSet().add(move.create()));
        }
        pokemon.getPersistentData().putString(KEY, name);
        return pokemon;
    }

    /** The same for a Calling: it has no last stand and is never knocked out, and {@link #onYield} hears when it is worn down. */
    public static Pokemon createCalling(String name) {
        var pokemon = create(name);
        if (pokemon != null) pokemon.getPersistentData().putBoolean(CALLING, true);
        return pokemon;
    }

    public static void onYield(Consumer<PokemonBattle> listener) { yielded = listener; }

    /** Its size in its arena. */
    public static float size(String name) { return Boss.of(name).size; }

    private static Boss of(Pokemon pokemon) { return Boss.of(pokemon.getPersistentData().getString(KEY)); }

    /** The effects this Pokemon fights with, empty when it is not one of these bosses. */
    static List<BattleFx.Effect> effects(Pokemon pokemon) {
        var boss = of(pokemon);
        return boss == null ? List.of() : List.of(new BattleFx.Effect("boss_hide", BossCrown.HIDE, null), new BattleFx.Effect("fight_" + boss.id(), pokemon.getPersistentData().getBoolean(CALLING) ? 2 : 1, null));
    }

    public static void install() {
        CobblemonEvents.BATTLE_STARTED_PRE.subscribe((Consumer<BattleStartedEvent.Pre>) event -> {
            for (var actor : event.getBattle().getActors())
                for (var member : actor.getPokemonList()) {
                    var pokemon = member.getOriginalPokemon();
                    if (of(pokemon) == null) continue;
                    CHANGES.removeIf(change -> change.pokemon == pokemon);
                    pokemon.setForcedAspects(Set.of());
                    pokemon.heal();
                    if (actor instanceof AIBattleActor thinking) BossMind.think(thinking);
                }
        });
        try {
            on("-bossmeter", BossFights::meter);
            on("-bossstage", BossFights::stage);
        } catch (RuntimeException | LinkageError ex) {
            LOG.warn("The bosses' bars and forms could not be registered with Cobblemon: {}", ex.toString());
        }
    }

    private static void on(String line, BiConsumer<PokemonBattle, BattleMessage> what) {
        ShowdownInterpreter.registerUpdateInstructionParser(line, (battle, set, message, rest) -> (InterpreterInstruction) current -> what.accept(current, message));
    }

    private static void meter(PokemonBattle battle, BattleMessage message) {
        var said = message.getRawMessage().strip().split("\\|", -1);          // "", -bossmeter, kind, value, max, label
        if (said.length < 6) return;
        battle.dispatchGo(() -> {
            var boss = bossIn(battle);
            if (boss == null || battle.getEnded()) return Unit.INSTANCE;
            float max = Math.max(1, number(said[4]));
            var name = boss.getSpecies().getTranslatedName().copy().append(Component.literal("  \u00b7  " + said[5]));
            var bar = BARS.computeIfAbsent(battle.getBattleId(), id -> new ServerBossEvent(name, of(boss).colour, BossBarOverlay.PROGRESS));
            bar.setName(name);
            bar.setOverlay(max == 6 || max == 3 ? BossBarOverlay.NOTCHED_6 : BossBarOverlay.PROGRESS);
            bar.setProgress(Math.clamp(number(said[3]) / max, 0f, 1f));
            battle.getPlayers().forEach(bar::addPlayer);
            if (of(boss) == Boss.ORROWL) planets(boss, said[2].equals("planets") ? Math.round(number(said[3])) : -1);
            FIGHTERS.put(battle.getBattleId(), boss);
            return Unit.INSTANCE;
        });
    }

    /** Shows only the planets that still shield Orrowl, or all of them for -1. One that breaks goes in a burst of stars. */
    private static void planets(Pokemon boss, int left) {
        var forms = new java.util.HashSet<>(boss.getForcedAspects());
        int before = -1;
        for (int i = 0; i <= 3; i++) if (forms.remove("planets-" + i)) before = i;
        if (left == before) return;
        if (left >= 0) forms.add("planets-" + left);
        boss.setForcedAspects(Set.copyOf(forms));
        var entity = boss.getEntity();
        if (entity == null || left < 0 || left >= before) return;
        new SpawnSnowstormEntityParticlePacket(ResourceLocation.fromNamespaceAndPath("cobblemon", "orrowl_burst"), entity.getId(), List.of("middle"), null, List.of())
                .sendToPlayersAround(entity.getX(), entity.getY(), entity.getZ(), 128, entity.level().dimension(), player -> false);
    }

    private static float number(String text) {
        try { return Float.parseFloat(text); } catch (NumberFormatException wrong) { return 0; }
    }

    /** A stage has begun: it plays its change, puts on the new form part of the way in, and the battle waits until it is done. */
    private static void stage(PokemonBattle battle, BattleMessage message) {
        var said = message.getRawMessage().strip().split("\\|", -1);          // "", -bossstage, species, half or last
        if (said.length < 4) return;
        var known = Boss.of(said[2]);
        if (known == null) return;
        if (said[3].equals("yield")) {
            battle.dispatchWaiting(2.5f, () -> { yielded.accept(battle); return Unit.INSTANCE; });
            return;
        }
        boolean burst = said[3].equals("burst"), dives = known == Boss.RIMEWYRM && said[3].equals("half");
        battle.dispatchWaiting(burst ? 2f : dives ? known.turns + 0.5f : known.lasts, () -> {
            var pokemon = bossIn(battle);
            var entity = pokemon == null ? null : pokemon.getEntity();
            if (entity == null) return Unit.INSTANCE;
            if (burst) entity.setInvisible(false);
            new PlayPosableAnimationPacket(entity.getId(), Set.of(burst ? "cry" : "phase_change"), List.of())
                    .sendToPlayersAround(entity.getX(), entity.getY(), entity.getZ(), 128, entity.level().dimension(), player -> false);
            if (burst) return Unit.INSTANCE;
            var form = said[3].equals("half") ? known.half : known.last;
            if (!form.isEmpty()) CHANGES.add(new Change(ticks + Math.round(known.turns * 20), pokemon, form, dives));
            return Unit.INSTANCE;
        });
    }

    private static Pokemon bossIn(PokemonBattle battle) {
        for (var actor : battle.getActors())
            for (var member : actor.getPokemonList()) if (of(member.getOriginalPokemon()) != null) return member.getEffectedPokemon();
        return null;
    }

    public static void tick(MinecraftServer server) {
        ticks++;
        for (var due = CHANGES.iterator(); due.hasNext(); ) {
            var change = due.next();
            if (change.at > ticks) continue;
            due.remove();
            var forms = new java.util.HashSet<>(change.pokemon.getForcedAspects());
            forms.add(change.form);
            change.pokemon.setForcedAspects(Set.copyOf(forms));
            if (change.hides && change.pokemon.getEntity() != null) change.pokemon.getEntity().setInvisible(true);
        }
        if (BARS.isEmpty() || ticks % 10 != 0) return;
        BARS.entrySet().removeIf(entry -> {
            if (BattleRegistry.getBattle(entry.getKey()) != null) return false;
            entry.getValue().removeAllPlayers();
            var boss = FIGHTERS.remove(entry.getKey());
            CHANGES.removeIf(change -> change.pokemon == boss);
            if (boss != null && boss.getEntity() != null) boss.getEntity().setInvisible(false);
            return true;
        });
    }

    /** On a server stop, so that nothing of one world is left for the next. */
    public static void clear() {
        BARS.values().forEach(ServerBossEvent::removeAllPlayers);
        BARS.clear();
        FIGHTERS.clear();
        CHANGES.clear();
    }
}
