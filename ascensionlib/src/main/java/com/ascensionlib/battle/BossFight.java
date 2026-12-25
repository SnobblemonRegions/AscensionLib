package com.ascensionlib.battle;

import com.ascensionlib.laboratory.GarrisonRuntime;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import com.cobblemon.mod.common.api.drop.DropTable;
import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.battles.BattleStartResult;
import com.cobblemon.mod.common.battles.actor.PlayerBattleActor;
import com.cobblemon.mod.common.battles.actor.PokemonBattleActor;
import com.cobblemon.mod.common.battles.ai.StrongBattleAI;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.entity.npc.NPCEntity;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.activestate.SentOutState;
import com.cobblemon.mod.common.util.PlayerExtensionsKt;
import java.lang.reflect.Proxy;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import kotlin.Unit;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A Pokemon that is itself the boss of a place. It stands at the post of a person nobody sees, whose NPC does the spotting and the
 * remembering. Whoever battles it gets one of their own, which only they see, and it fights alone at first and calls companions to its
 * side, one at a time, as it weakens.
 *
 * <p>The calling needs the Asymmetric Battles API (reached by reflection, so it stays optional) with an engine {@link EngineGuard} has
 * accepted, and a client that has the mod. Whoever lacks either battles the boss's whole team in the ordinary way, see {@link #possible}.
 */
public final class BossFight {
    /** Cobblemon property texts: the boss, and whoever it calls, in order. */
    public record Boss(String pokemon, List<String> companions) {}

    /** The boss calls its first companion once it is below this part of its health. */
    static final double CALLS_BELOW = 0.9;
    private static final Logger LOG = LoggerFactory.getLogger("ascensionlib");
    private static final String API = "com.necro.asymmetric.battles.common.api.";
    private static final ResourceLocation CLIENT_CHANNEL = ResourceLocation.fromNamespaceAndPath("asymmetricbattles", "multi_battle_actor_update");
    /** The place beside the boss: the second fighter of the second side. */
    private static final int BESIDE_BOSS = 4;
    /** Where a companion stands, in blocks from the boss: before it and between its arms, or a boss as wide as Regigigas hides it. */
    private static final double COMPANION_AHEAD = 3.5, COMPANION_ASIDE = 2.3;
    /** On every Pokemon made here. One that comes back from a save has no fight and no post any more: it goes. */
    private static final String TAG = "ascensionlib_boss";
    /** The look our resource pack turns into Cobblemon's own kneeling animation; without the pack it just stands. */
    private static final String KNEELS = "ascension-kneeling";
    /** How long the fallen stay in sight, in ticks. */
    private static final int LINGER = 40;

    private static final Map<UUID, Fight> FIGHTS = new HashMap<>();
    /** The boss everybody sees standing there, by the NPC whose post it is. */
    private static final Map<UUID, Body> BODIES = new HashMap<>();
    /** Whose fight a Pokemon belongs to. */
    private static final Map<UUID, UUID> OWNERS = new HashMap<>();
    private static final Deque<Entity> STRAYS = new ArrayDeque<>();

    private BossFight() {}

    private static final class Fight {
        NPCEntity npc;
        Boss boss;
        PokemonBattleActor actor;
        PlayerBattleActor player;
        final Deque<String> waiting = new ArrayDeque<>();
        final List<PokemonEntity> entities = new ArrayList<>();
        BattlePokemon fighting;
        int over;
    }

    private static final class Body {
        PokemonEntity entity;
        Set<UUID> sees = Set.of();
        PokemonEntity kneeling;                                           // for whoever has beaten it and has not been given its strength yet
        Set<UUID> seeKneeling = Set.of();
    }

    // ------------------------------------------------------------------ who sees what
    /**
     * Asked before a player is told about an entity. An NPC with a boss's post, and a Pokemon left over from an earlier run, must never be announced, not
     * even for the tick before they are taken care of: a client that is busy, as at login, puts Cobblemon's announcement after the game's removal
     * and shows them for good.
     */
    public static boolean hides(Entity entity, ServerPlayer player) {
        if (entity instanceof NPCEntity) return BODIES.containsKey(entity.getUUID()) || GarrisonRuntime.keepsBoss(entity);
        if (!(entity instanceof PokemonEntity) || !entity.getTags().contains(TAG)) return false;
        var owner = OWNERS.get(entity.getUUID());
        if (owner != null) return !owner.equals(player.getUUID());
        for (var body : BODIES.entrySet()) {
            if (body.getValue().entity == entity) return !shows(body.getKey(), player);
            if (body.getValue().kneeling == entity) return !kneels(body.getKey(), player);
        }
        return true;                                                      // left over: loaded() has it discarded
    }

    private static boolean shows(UUID npc, ServerPlayer player) {
        if (fights(player) || !GarrisonRuntime.bossStands(npc, player)) return false;
        var battle = BattleRegistry.getBattleByParticipatingPlayer(player);
        return battle == null || battle.getActor(npc) == null;
    }

    private static boolean kneels(UUID npc, ServerPlayer player) { return !fights(player) && GarrisonRuntime.bossKneels(npc, player); }

    /** Whether this player is in one of these fights, or has just come out of it. */
    public static boolean fights(ServerPlayer player) {
        for (var fight : FIGHTS.values()) if (fight.player.getUuid().equals(player.getUUID())) return true;
        return false;
    }

    /** Keeps the boss standing at this NPC's post, in sight of whoever has not beaten it and is not battling it. Called every now and then. */
    public static void stand(NPCEntity npc, Boss boss) {
        var level = (ServerLevel) npc.level();
        var body = BODIES.computeIfAbsent(npc.getUUID(), id -> new Body());
        if (body.entity == null || body.entity.isRemoved()) {
            body.entity = make(level, boss.pokemon(), npc, 0);
            body.entity.setInvulnerable(true);
            level.addFreshEntity(body.entity);
            retell(level, npc);
        }
        var sees = level.players().stream().filter(player -> player.distanceToSqr(npc) < 128 * 128 && shows(npc.getUUID(), player)).map(Entity::getUUID).collect(Collectors.toSet());
        if (!sees.equals(body.sees)) {
            body.sees = sees;
            retell(level, body.entity);
        }
        kneel(npc, boss, body, level);
    }

    private static void kneel(NPCEntity npc, Boss boss, Body body, ServerLevel level) {
        var sees = level.players().stream().filter(player -> player.distanceToSqr(npc) < 128 * 128 && kneels(npc.getUUID(), player)).map(Entity::getUUID).collect(Collectors.toSet());
        boolean there = body.kneeling != null && !body.kneeling.isRemoved();
        if (sees.isEmpty()) {
            if (there) body.kneeling.discard();
            body.kneeling = null;
            body.seeKneeling = Set.of();
            return;
        }
        if (!there) {
            body.kneeling = make(level, boss.pokemon(), npc, 0);
            body.kneeling.getPokemon().setForcedAspects(Set.of(KNEELS));
            body.kneeling.setInvulnerable(true);
            level.addFreshEntity(body.kneeling);
        } else if (!sees.equals(body.seeKneeling)) retell(level, body.kneeling);
        body.seeKneeling = sees;
    }

    /** Asks anew for every player whether they see this; the game itself only asks when they move. */
    private static void retell(ServerLevel level, Entity entity) {
        level.getChunkSource().removeEntity(entity);
        level.getChunkSource().addEntity(entity);
    }

    /** The NPC's part of the world is no longer loaded. */
    public static void unload(UUID npc) {
        var body = BODIES.remove(npc);
        if (body != null && body.entity != null) STRAYS.add(body.entity);
        if (body != null && body.kneeling != null) STRAYS.add(body.kneeling);
    }

    public static void loaded(Entity entity) {
        if (entity.getTags().contains(TAG) && !OWNERS.containsKey(entity.getUUID()) && BODIES.values().stream().noneMatch(body -> body.entity == entity || body.kneeling == entity)) STRAYS.add(entity);
    }

    public static void clear() {
        FIGHTS.clear();
        BODIES.clear();
        OWNERS.clear();
        STRAYS.clear();
    }

    /**
     * The ones that stand and kneel there can be battled as far as a client knows, or its send-out key would do nothing at them (BossChallengeMixin). An ordinary
     * wild battle with one must never begin.
     */
    public static void register() {
        com.cobblemon.mod.common.api.events.CobblemonEvents.BATTLE_STARTED_PRE.subscribe(com.cobblemon.mod.common.api.Priority.HIGHEST, event -> {
            for (var actor : event.getBattle().getActors())
                if (actor instanceof PokemonBattleActor wild && wild.getEntity() != null && clicked(wild.getEntity()) != null) event.cancel();
        });
    }

    /** The NPC whose boss this is, if a click landed on one that stands there. */
    public static UUID clicked(Entity entity) {
        for (var body : BODIES.entrySet()) if (body.getValue().entity == entity || body.getValue().kneeling == entity) return body.getKey();
        return null;
    }

    private static PokemonEntity make(ServerLevel level, String what, NPCEntity npc, double aside) {
        var entity = PokemonProperties.Companion.parse(what + " uncatchable=yes").createEntity(level);
        double yaw = Math.toRadians(npc.getYRot()), ahead = aside == 0 ? 0 : COMPANION_AHEAD;
        entity.moveTo(npc.getX() + Math.cos(yaw) * aside - Math.sin(yaw) * ahead, npc.getY(),
                npc.getZ() + Math.sin(yaw) * aside + Math.cos(yaw) * ahead, npc.getYRot(), 0.0f);
        entity.setYHeadRot(npc.getYRot());
        entity.setYBodyRot(npc.getYRot());
        entity.setDrops(new DropTable());
        entity.setPersistenceRequired();
        entity.setNoAi(true);                                             // or it walks about in the battle, and it is as big as a house
        entity.addTag(TAG);
        GarrisonRuntime.copyTier(npc, entity);                            // or its profile would be a plain wild one's
        return entity;
    }

    // ------------------------------------------------------------------ the fight
    public static boolean possible(ServerPlayer player) {
        return EngineGuard.ready() && ServerPlayNetworking.canSend(player, CLIENT_CHANNEL);
    }

    public static BattleStartResult start(ServerPlayer player, NPCEntity npc, Boss boss) throws ReflectiveOperationException {
        var fight = new Fight();
        fight.npc = npc;
        fight.boss = boss;
        var team = new ArrayList<>(PlayerExtensionsKt.party(player).toBattleTeam(false, false, null));
        team.sort(Comparator.comparing(mon -> mon.getHealth() <= 0));
        fight.player = new PlayerBattleActor(player.getUUID(), team);
        fight.waiting.addAll(boss.companions());
        boolean begun = false;
        try {
            fight.actor = join(fight, boss.pokemon(), 0);
            Class<?> participant = Class.forName(API + "BattleParticipant");
            var result = (BattleStartResult) Class.forName(API + "AsymmetricBattleBuilder").getMethod("multiBattle", participant, participant)
                    .invoke(null, giving(participant, fight.player), giving(participant, fight.actor));
            var battle = BattleRegistry.getBattleByParticipatingPlayer(player);
            if (battle != null && battle.getActor(fight.actor.getUuid()) == fight.actor) {
                FIGHTS.put(battle.getBattleId(), fight);
                begun = true;
                var body = BODIES.get(npc.getUUID());
                if (body != null && body.entity != null) retell(player.serverLevel(), body.entity);
            }
            return result;
        } finally {
            if (!begun) sendAway(fight);
        }
    }

    /** Puts one of the boss's side into the world, for this player only. */
    private static PokemonBattleActor join(Fight fight, String what, double aside) {
        var npc = fight.npc;
        var level = (ServerLevel) npc.level();
        var entity = make(level, what, npc, aside);
        OWNERS.put(entity.getUUID(), fight.player.getUuid());
        fight.entities.add(entity);
        level.addFreshEntity(entity);
        // Cobblemon ties the two together on the first tick; a battle that starts before that never shows this one to the client
        entity.getPokemon().setState(new SentOutState(entity));
        int skill = npc.getSkill() != null ? npc.getSkill() : npc.getNpc().getSkill();
        var pokemon = entity.getPokemon();
        return new PokemonBattleActor(pokemon.getUuid(), new BattlePokemon(pokemon, pokemon, mon -> Unit.INSTANCE), -1.0f, new StrongBattleAI(skill));
    }

    private static Object giving(Class<?> participant, BattleActor actor) {
        return Proxy.newProxyInstance(participant.getClassLoader(), new Class<?>[] {participant}, (self, method, args) -> actor);
    }

    /** The NPC whose boss this actor is, or null: a companion is not the boss. */
    public static UUID npcOf(PokemonBattle battle, BattleActor actor) {
        var fight = FIGHTS.get(battle.getBattleId());
        return fight != null && fight.actor == actor ? fight.npc.getUUID() : null;
    }

    /** Every tick, or a quick player's choice would be missed. A companion joins only while the player is choosing: no turn is running then. */
    public static void tick() {
        for (var stray = STRAYS.poll(); stray != null; stray = STRAYS.poll()) if (!stray.isRemoved()) stray.discard();
        if (FIGHTS.isEmpty()) return;
        FIGHTS.entrySet().removeIf(entry -> {
            var battle = BattleRegistry.getBattle(entry.getKey());
            var fight = entry.getValue();
            if (battle == null || battle.getEnded()) {
                if (fight.over++ < LINGER) return false;
                sendAway(fight);
                return true;
            }
            if (battle.getStarted()) keepItems(fight);
            try {
                advance(battle, fight);
            } catch (ReflectiveOperationException | RuntimeException failure) {
                LOG.error("A boss could not call its companion; the fight goes on without", failure);
                fight.waiting.clear();
            }
            return false;
        });
    }

    /** The engine knows what they hold by now. What the Pokemon itself still holds would lie on the floor for the taking once it falls. */
    private static void keepItems(Fight fight) {
        for (var entity : fight.entities) if (!entity.getPokemon().heldItem().isEmpty()) entity.getPokemon().swapHeldItem(ItemStack.EMPTY, false, false);
    }

    private static void advance(PokemonBattle battle, Fight fight) throws ReflectiveOperationException {
        if (fight.waiting.isEmpty() || !battle.getStarted() || !fight.player.getMustChoose()) return;
        var boss = fight.actor.getPokemon();
        if (boss.getHealth() <= 0) return;                                // it can call nobody any more
        if (fight.fighting == null ? boss.getHealth() >= boss.getMaxHealth() * CALLS_BELOW : fight.fighting.getHealth() > 0) return;
        int called = fight.boss.companions().size() - fight.waiting.size();
        var actor = join(fight, fight.waiting.poll(), called % 2 == 0 ? COMPANION_ASIDE : -COMPANION_ASIDE);
        fight.fighting = actor.getPokemon();
        Class.forName(API + "AsymmetricAPI").getMethod("setMultiBattleActor", BattleActor.class, PokemonBattle.class, int.class).invoke(null, actor, battle, BESIDE_BOSS);
        var player = fight.player.getEntity();
        if (player != null) {
            var at = fight.entities.getLast().position();
            player.serverLevel().sendParticles(player, ParticleTypes.EXPLOSION, true, at.x, at.y + 1.0, at.z, 6, 0.8, 0.8, 0.8, 0.0);
            player.playNotifySound(SoundEvents.IRON_GOLEM_REPAIR, SoundSource.HOSTILE, 1.5f, 0.6f);
        }
        battle.broadcastChatMessage(Component.translatable("%s calls %s to its side!", boss.getName(), fight.fighting.getName()).withStyle(ChatFormatting.GOLD));
    }

    private static void sendAway(Fight fight) {
        for (var entity : fight.entities) {
            OWNERS.remove(entity.getUUID());
            if (!entity.isRemoved()) entity.discard();
        }
        fight.entities.clear();
    }
}
