package com.ascensionlib.arena;

import com.ascensionlib.signature.SignatureStage;
import com.ascensionlib.web.WebUi;
import com.cobblemon.mod.common.api.Priority;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.events.battles.BattleEndedEvent;
import com.cobblemon.mod.common.api.events.battles.BattleStartedEvent;
import com.cobblemon.mod.common.battles.actor.PlayerBattleActor;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.Base64;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Battles in The Arena are fought on a painted stage by players with the Snobblemon Client (2.28+): the gyms in their own stadium, players against each other in the
 * gym one of them built ({@link OwnGym}), or else the classic one. Everybody else sees Cobblemon's battle as always. The stages are pictures in the Snobblemon Server's pack, textures/battle/&lt;name&gt;.
 */
final class BattleStages {
    static final String CLASSIC = "classic";
    /** Whose battle is on a stage right now. */
    private static final Map<UUID, PokemonBattle> SHOWN = new ConcurrentHashMap<>();

    private BattleStages() {}

    static void register() {
        CobblemonEvents.BATTLE_STARTED_PRE.subscribe(Priority.LOWEST, (Consumer<BattleStartedEvent.Pre>) event -> players(event.getBattle()));
        CobblemonEvents.BATTLE_ENDED.subscribe((Consumer<BattleEndedEvent>) event -> SHOWN.values().removeIf(battle -> battle == event.getBattle()));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> SHOWN.remove(handler.getPlayer().getUUID()));
        SignatureStage.onStage(BattleStages::frame);
    }

    /** Two players in The Arena. */
    private static void players(PokemonBattle battle) {
        for (var side : battle.getSides()) if (side.getActors().length != 1 || !(side.getActors()[0] instanceof PlayerBattleActor)) return;
        var actors = new PlayerBattleActor[] {(PlayerBattleActor) battle.getSide1().getActors()[0], (PlayerBattleActor) battle.getSide2().getActors()[0]};
        for (var actor : actors) if (actor.getEntity() == null || !ArenaWorld.here(actor.getEntity().level())) return;
        // at home with the one who was challenged; without a gym of their own, with the challenger
        var home = GymEditor.of(actors[1].getUuid(), actors[1].getName().getString());
        if (home == null) home = GymEditor.of(actors[0].getUuid(), actors[0].getName().getString());
        for (int i = 0; i < 2; i++) show(actors[i].getEntity(), battle, CLASSIC, home, actors[1 - i].getPokemonList().size(), null);
    }

    /** @param skin the other side's skin as a png, null for a player's own */
    static void show(ServerPlayer player, PokemonBattle battle, String stage, int foes, byte[] skin) { show(player, battle, stage, null, foes, skin); }

    /** @param gym a player's own gym, which takes the place of the stadium; null for none */
    private static void show(ServerPlayer player, PokemonBattle battle, String stage, JsonObject gym, int foes, byte[] skin) {
        var o = new JsonObject();
        o.addProperty("stage", stage);
        if (gym != null) o.add("gym", gym);
        o.addProperty("team", foes);
        if (skin != null) o.addProperty("skin", Base64.getEncoder().encodeToString(skin));
        if (WebUi.battleStage(player, o.toString())) SHOWN.put(player.getUUID(), battle);
    }

    /** Shows a gym as a fight there looks, without a fight. */
    static boolean look(ServerPlayer player, JsonObject gym) {
        var o = new JsonObject();
        o.add("look", gym);
        return WebUi.battleStage(player, o.toString());
    }

    static String of(ArenaPitch.Place place) { return place.name().toLowerCase(Locale.ROOT); }

    /** A signature move starts: its own particles fly on the stage too, once the client knows where in the world they run. */
    private static void frame(ServerPlayer player, Vec3 user, Vec3 target) {
        if (!SHOWN.containsKey(player.getUUID())) return;
        var at = new JsonArray();
        for (double d : new double[] {user.x, user.y, user.z, target.x, target.y, target.z}) at.add(Math.round(d * 100) / 100.0);
        var o = new JsonObject();
        o.add("frame", at);
        WebUi.battleStage(player, o.toString());
    }
}
