package com.ascensionlib.arena;

import com.ascensionlib.battle.BattleNormalization;
import com.ascensionlib.laboratory.TrainerLooks;
import com.ascensionlib.signature.AceMoves;
import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.Priority;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.events.battles.BattleEndedEvent;
import com.cobblemon.mod.common.api.events.battles.BattleStartedEvent;
import com.cobblemon.mod.common.api.npc.NPCClasses;
import com.cobblemon.mod.common.api.storage.StoreCoordinates;
import com.cobblemon.mod.common.api.storage.party.NPCPartyStore;
import com.cobblemon.mod.common.api.storage.party.PartyPosition;
import com.cobblemon.mod.common.api.storage.party.PlayerPartyStore;
import com.cobblemon.mod.common.battles.BattleFormat;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.battles.BattleRules;
import com.cobblemon.mod.common.battles.BattleSide;
import com.cobblemon.mod.common.battles.SuccessfulBattleStart;
import com.cobblemon.mod.common.battles.actor.PlayerBattleActor;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.entity.npc.NPCBattleActor;
import com.cobblemon.mod.common.entity.npc.NPCEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.entity.Entity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * One gym fight. The player's side is made of copies: five lent Pokemon and a level {@value LentPokemon#LEVEL} double of their Ace, so nothing that happens here,
 * hurt, item or experience, reaches a Pokemon anybody owns. Neither side fights with anything of this mod's except a signature move on each Ace
 * ({@link AceMoves}).
 */
final class ArenaFight {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/Arena");
    private static final String TAG = "ascensionlib_arena_leader";
    /** Who switches this mod's battle effects off for these fights. */
    private static final UUID OWNER = UUID.nameUUIDFromBytes("ascensionlib:arena".getBytes(java.nio.charset.StandardCharsets.UTF_8));
    /** Ticks for the pitch and its leader to reach the player before the first Pokemon goes out, and for the last one to fall before the player leaves. */
    private static final TicketType<BlockPos> GROUND = TicketType.create("ascensionlib_gym", Vec3i::compareTo);
    private static final int READY = 40, SLOWEST = 600, LINGER = 70;
    /** A connection that drops ends the battle a moment before the player is gone. */
    private static final int DROPPED = 5;

    private enum End { NONE, WON, LOST }

    private static final Map<UUID, ArenaFight> FIGHTS = new HashMap<>();
    /** Set while Cobblemon is being asked to start one of ours. */
    private static boolean starting;
    private static boolean stopping;

    final UUID player;
    final Gym gym;
    private final int slot;
    private final NPCEntity leader;
    private PokemonBattle battle;
    private int startsIn = READY, sinceEnd = -1;
    private End end = End.NONE;

    private ArenaFight(UUID player, Gym gym, int slot, NPCEntity leader) {
        this.player = player;
        this.gym = gym;
        this.slot = slot;
        this.leader = leader;
    }

    static ArenaFight of(UUID player) { return FIGHTS.get(player); }

    static PokemonBattle battleOf(UUID player) {
        var fight = FIGHTS.get(player);
        return fight == null ? null : fight.battle;
    }

    /** A leader nobody is fighting: left over from before the server stopped. */
    static boolean stray(Entity entity) { return entity.getTags().contains(TAG) && FIGHTS.values().stream().noneMatch(fight -> fight.leader == entity); }

    static void register() {
        CobblemonEvents.BATTLE_STARTED_PRE.subscribe(Priority.HIGHEST, (Consumer<BattleStartedEvent.Pre>) event -> {
            if (!starting) return;
            BattleNormalization.suppress(event.getBattle().getBattleId(), OWNER);
            for (var fight : FIGHTS.values()) if (fight.leader == stagedLeader(event.getBattle())) fight.stage(event.getBattle());
        });
        CobblemonEvents.BATTLE_ENDED.subscribe((Consumer<BattleEndedEvent>) event -> {
            for (var fight : FIGHTS.values()) if (fight.battle == event.getBattle()) fight.ended();
        });
        ServerLifecycleEvents.SERVER_STARTING.register(server -> stopping = false);
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            stopping = true;
            for (var fight : List.copyOf(FIGHTS.values())) fight.close();
        });
        // leaving in the middle of a fight loses it, or nobody would ever lose a heart; the server stopping does not
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            var fight = FIGHTS.get(handler.getPlayer().getUUID());
            if (fight == null || stopping) return;
            if (fight.battle != null && fight.end == End.NONE && fight.sinceEnd <= DROPPED) fight.end = End.LOST;
            fight.settle();
            fight.close();
        });
        ServerTickEvents.END_SERVER_TICK.register(ArenaFight::tick);
    }

    private static NPCEntity stagedLeader(PokemonBattle battle) {
        for (var actor : battle.getActors()) if (actor instanceof NPCBattleActor npc) return npc.getEntity();
        return null;
    }

    /** The gym's own stadium, for clients that draw one. */
    private void stage(PokemonBattle battle) {
        var on = leader.getServer().getPlayerList().getPlayer(player);
        if (on != null) BattleStages.show(on, battle, BattleStages.of(gym.place()), gym.team().size(), TrainerLooks.picture(gym.skin()));
    }

    /** The player's own Pokemon with this id, in the party or the PC. */
    static Pokemon owned(ServerPlayer player, String id) {
        if (id.isEmpty()) return null;
        var storage = Cobblemon.INSTANCE.getStorage();
        for (var mon : storage.getParty(player)) if (mon != null && mon.getUuid().toString().equals(id)) return mon;
        for (var mon : storage.getPC(player)) if (mon != null && mon.getUuid().toString().equals(id)) return mon;
        return null;
    }

    /** Takes the player to the gym. The battle begins once they stand there. Returns why not, or "". */
    static String begin(ServerPlayer player, ArenaRun run, Gym gym) {
        if (!run.open(gym.id()) || FIGHTS.containsKey(player.getUUID())) return "Not now.";
        if (BattleRegistry.getBattleByParticipatingPlayer(player) != null) return "Finish your battle first.";
        if (owned(player, run.ace) == null) return "Your Ace is gone. Pick another.";
        var level = ArenaWorld.level(player.getServer());
        var kind = NPCClasses.getByIdentifier(ResourceLocation.fromNamespaceAndPath("ascensionlib", "arena_leader"));
        if (level == null || kind == null) return "The gym is closed right now.";

        int slot = 0;
        var used = new HashSet<Integer>();
        for (var fight : FIGHTS.values()) used.add(fight.slot);
        while (used.contains(slot)) slot++;
        var pitch = ArenaWorld.pitch(slot);
        hold(level, pitch, true);
        ArenaPitch.raise(level, pitch, gym.place());

        var leader = new NPCEntity(level);
        leader.setNpc(kind);
        leader.moveTo(pitch.getX() + .5, pitch.getY() + 1, pitch.getZ() + .5 - ArenaPitch.STAND, 0f, 0f);
        leader.setCustomName(Component.literal(gym.leader()));
        leader.initialize(LentPokemon.LEVEL);
        leader.setYHeadRot(0f);
        leader.setYBodyRot(0f);
        TrainerLooks.dress(leader, gym.skin());
        leader.addTag(TAG);
        var fight = new ArenaFight(player.getUUID(), gym, slot, leader);
        FIGHTS.put(fight.player, fight);
        if (!level.addFreshEntity(leader)) {
            FIGHTS.remove(fight.player);
            hold(level, pitch, false);
            return "The gym is closed right now.";
        }
        fight.place(player);
        player.connection.send(new ClientboundSetTitlesAnimationPacket(5, 30, 10));
        player.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal(gym.leader() + ": " + gym.leads().word)));
        player.connection.send(new ClientboundSetTitleTextPacket(Component.literal(gym.name() + " Gym").withStyle(ChatFormatting.GOLD)));
        return "";
    }

    /** The ground stays loaded for the whole fight. Without this a slow connection arrives after it was put away again, and the leader with it. */
    private static void hold(ServerLevel level, BlockPos pitch, boolean on) {
        var middle = new ChunkPos(pitch);
        if (on) level.getChunkSource().addRegionTicket(GROUND, middle, 3, pitch);
        else level.getChunkSource().removeRegionTicket(GROUND, middle, 3, pitch);
    }

    /** Whether the player has arrived and the leader stands there. */
    private boolean ready(ServerPlayer player) {
        var ground = new ChunkPos(ArenaWorld.pitch(slot));
        return leader.tickCount >= 5 && player.getChunkTrackingView().contains(ground);
    }

    private void place(ServerPlayer player) {
        BlockPos pitch = ArenaWorld.pitch(slot);
        player.stopRiding();
        player.teleportTo(ArenaWorld.level(player.getServer()), pitch.getX() + .5, pitch.getY() + 1, pitch.getZ() + .5 + ArenaPitch.STAND, Set.of(), 180f, 0f);
        player.fallDistance = 0;
    }

    static void setBack(ServerPlayer player) {
        var fight = FIGHTS.get(player.getUUID());
        if (fight != null) fight.place(player);
    }

    private static void tick(MinecraftServer server) {
        if (FIGHTS.isEmpty()) return;
        for (var fight : List.copyOf(FIGHTS.values())) {
            var player = server.getPlayerList().getPlayer(fight.player);
            if (player == null) {
                fight.close();
                continue;
            }
            if (fight.battle == null) {
                // nothing can be sent out on ground that is not loaded yet, so a slow connection is waited for
                if (--fight.startsIn > 0 || !fight.ready(player) && fight.startsIn > -SLOWEST) continue;
                String refusal = fight.start(player);
                if (!refusal.isEmpty()) {
                    fight.close();
                    home(player);
                    ArenaWeb.say(player, false, refusal);
                }
                continue;
            }
            // a battle that vanished without a word counts for nothing
            if (fight.sinceEnd < 0 && BattleRegistry.getBattle(fight.battle.getBattleId()) == null) fight.ended();
            if (fight.sinceEnd >= 0 && ++fight.sinceEnd > LINGER) {
                var end = fight.end;
                fight.settle();
                fight.close();
                home(player);
                ArenaWeb.result(player, fight.gym, end == End.WON, end == End.LOST);
            }
        }
    }

    /** Back to the island, unless the player went somewhere else meanwhile. */
    private static void home(ServerPlayer player) { if (ArenaWorld.here(player.level())) ArenaWorld.arrive(player, false); }

    private String start(ServerPlayer player) {
        var run = ArenaWeb.run(player);
        if (run == null || !run.open(gym.id())) return "This run is over.";
        if (!ArenaWorld.here(player.level())) return "You left the gym.";
        if (BattleRegistry.getBattleByParticipatingPlayer(player) != null) return "Finish your battle first.";
        var ace = owned(player, run.ace);
        if (ace == null) return "Your Ace is gone. Pick another.";

        var mine = new ArrayList<BattlePokemon>();
        for (String slot : run.order()) {
            boolean own = slot.equals(ArenaRun.ACE);
            var copy = double50(own ? ace : LentPokemon.of(slot).make());
            if (own) AceMoves.bring(this.player, ace, copy.getEffectedPokemon());
            mine.add(copy);
        }
        var theirs = new ArrayList<BattlePokemon>();
        for (String species : gym.team()) theirs.add(double50(LentPokemon.of(species).make()));
        AceMoves.give(theirs.getLast().getEffectedPokemon(), gym.move().name(), gym.move().instead());
        // a Pokemon in no party counts as wild: it would drop what it holds when it faints
        var party = new LentParty(player.getUUID(), mine);
        var others = new NPCPartyStore(leader);
        for (int i = 0; i < theirs.size(); i++) others.set(i, theirs.get(i).getEffectedPokemon());

        var side = new PlayerBattleActor(player.getUUID(), mine);
        side.setBattleTheme(leader.getBattleTheme());
        var singles = BattleFormat.Companion.getGEN_9_SINGLES();
        var rules = new HashSet<>(singles.getRuleSet());
        rules.add(BattleRules.BAG_CLAUSE);                                  // no potions
        var format = singles.copy(singles.getMod(), singles.getBattleType(), rules, singles.getGen(), 0);
        starting = true;
        try {
            var started = BattleRegistry.INSTANCE.startBattle(format, new BattleSide(side), new BattleSide(new NPCBattleActor(leader, theirs, 5, LeaderMind.of(gym.leads()))), true);
            if (!(started instanceof SuccessfulBattleStart begun)) return "The fight could not start. You lost nothing.";
            battle = begun.getBattle();
        } catch (RuntimeException failure) {
            LOG.error("A gym fight could not start", failure);
            return "The fight could not start. You lost nothing.";
        } finally {
            starting = false;
        }
        battle.getBattlePartyStores().add(party);
        return "";
    }

    private static BattlePokemon double50(Pokemon pokemon) {
        var copy = BattlePokemon.Companion.safeCopyOf(pokemon);
        copy.getEffectedPokemon().setLevel(LentPokemon.LEVEL);
        copy.getEffectedPokemon().heal();
        return copy;
    }

    /** A party for one fight. Not filled with {@code set}: six in a player's party earn an advancement there, and these are lent. */
    private static final class LentParty extends PlayerPartyStore {
        LentParty(UUID player, List<BattlePokemon> team) {
            super(player);
            for (int i = 0; i < team.size(); i++) {
                var place = new PartyPosition(i);
                setAtPosition(place, team.get(i).getEffectedPokemon());
                team.get(i).getEffectedPokemon().getStoreCoordinates().set(new StoreCoordinates<>(this, place));
            }
        }
    }

    private void ended() {
        if (sinceEnd >= 0) return;
        sinceEnd = 0;
        var winners = battle.getWinners();
        if (winners.isEmpty()) return;                                      // a draw, or staff stopped it: it counts for nothing
        end = winners.stream().anyMatch(actor -> actor.getUuid().equals(player)) ? End.WON : End.LOST;
    }

    private void settle() {
        if (end == End.NONE) return;
        var run = ArenaWeb.run(player);
        if (run == null) return;
        if (end == End.WON) run.won(gym.id());
        else run.lost();
        end = End.NONE;
        ArenaWeb.save(player, run);
    }

    private void close() {
        FIGHTS.remove(player);
        if (battle != null) {
            if (!battle.getEnded()) battle.stop();
            BattleNormalization.release(battle.getBattleId(), OWNER);
        }
        if (!leader.isRemoved()) leader.discard();
        if (leader.level() instanceof ServerLevel level) hold(level, ArenaWorld.pitch(slot), false);
    }
}
