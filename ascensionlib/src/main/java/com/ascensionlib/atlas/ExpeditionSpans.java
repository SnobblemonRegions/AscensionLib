package com.ascensionlib.atlas;

import com.ascensionlib.atlas.ExpeditionLayout.Bridge;
import com.ascensionlib.atlas.ExpeditionLayout.Cell;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/**
 * The bridges of a running expedition, and which should stand. A rule only says what it wants; the change is made when the ground is loaded, a few a
 * tick, and never takes a bridge from under anyone. A player cut off for a while can always drop into the void: that leads back to the isle they were on only
 * while standing bridges join it to the camp ({@link #home}), and to the camp otherwise.
 */
final class ExpeditionSpans {
    private static final int PER_TICK = 2;

    private final ExpeditionRun run;
    private final Map<Bridge, ExpeditionBridge> all = new LinkedHashMap<>();
    /** Bridges that are not as they should be yet. */
    private final Map<ExpeditionBridge, Boolean> wanted = new LinkedHashMap<>();

    ExpeditionSpans(ExpeditionRun run) {
        this.run = run;
        all.putAll(run.ground.bridges());
        for (var secret : run.layout().secrets()) all.put(secret.bridge(), run.ground.secrets().get(secret.bridge()));
        // a run on ground another has just been on finds every bridge as the Charter first had it
        run.ground.bridges().values().forEach(b -> want(b.link, true));
        run.layout().secrets().forEach(s -> want(s.bridge(), false));
    }

    ExpeditionBridge get(Bridge link) { return all.get(link); }

    Collection<ExpeditionBridge> every() { return all.values(); }

    void want(Bridge link, boolean up) {
        var bridge = all.get(link);
        wanted.remove(bridge);
        if (bridge.up != up) wanted.put(bridge, up);
    }

    void want(Collection<Bridge> links, Predicate<Bridge> up) { for (var link : links) want(link, up.test(link)); }

    boolean up(Bridge link) {
        var bridge = all.get(link);
        return wanted.getOrDefault(bridge, bridge.up);
    }

    /** Whether someone standing on {@code cell} would still have a way off it without this bridge. */
    boolean otherWay(Cell cell, Bridge but) { return all.keySet().stream().anyMatch(l -> !l.equals(but) && l.touches(cell) && up(l)); }

    /** Whether standing bridges join an isle to the camp, so that nobody put down there is stuck. */
    boolean home(Cell cell) {
        return ExpeditionLayout.distances(new Cell(0, 0), all.keySet().stream().filter(this::up).toList()).containsKey(cell);
    }

    /** The bridge the player is on, or null. */
    ExpeditionBridge under(ServerPlayer player) {
        for (var bridge : all.values()) if (holds(bridge, player)) return bridge;
        return null;
    }

    private boolean holds(ExpeditionBridge bridge, ServerPlayer player) {
        return bridge.holds(player.getX() - run.camp.getX(), player.getY() - run.camp.getY(), player.getZ() - run.camp.getZ());
    }

    void tick(ServerLevel level) {
        int done = 0;
        for (var each = wanted.entrySet().iterator(); each.hasNext() && done < PER_TICK; ) {
            var entry = each.next();
            var bridge = entry.getKey();
            boolean up = entry.getValue();
            if (!loaded(level, bridge) || !up && level.players().stream().anyMatch(p -> holds(bridge, p))) continue;
            AtlasExpedition.set(level, run.camp, up ? bridge.build() : bridge.remove());
            bridge.up = up;
            each.remove();
            done++;
            var at = run.camp.offset(bridge.middle());
            var owner = run.owner(level);
            if (owner != null && run.ticks > 40 && owner.distanceToSqr(at.getX(), at.getY(), at.getZ()) < 60 * 60) {
                level.playSound(null, at, up ? SoundEvents.AMETHYST_BLOCK_CHIME : SoundEvents.DECORATED_POT_SHATTER, SoundSource.BLOCKS, 1.2f, up ? 0.8f : 0.6f);
                ExpeditionMarks.puff(level, owner, at.getCenter());
            }
        }
    }

    private boolean loaded(ServerLevel level, ExpeditionBridge bridge) {
        for (var at : List.of(bridge.landing(bridge.link.from()), bridge.middle(), bridge.landing(bridge.link.to())))
            if (!level.isLoaded(run.camp.offset(at))) return false;
        return true;
    }

    /** Where to stand on an isle, just before its end of a bridge. */
    net.minecraft.world.phys.Vec3 pad(Bridge link, Cell cell) {
        BlockPos at = run.camp.offset(all.get(link).before(cell));
        return new net.minecraft.world.phys.Vec3(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
    }

    String state() { return all.values().stream().filter(b -> b.up).count() + " of " + all.size() + " bridges up"; }
}
