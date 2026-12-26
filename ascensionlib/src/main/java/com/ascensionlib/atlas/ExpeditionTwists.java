package com.ascensionlib.atlas;

import com.ascensionlib.atlas.AtlasMap.Twist;
import com.ascensionlib.atlas.ExpeditionRun.How;
import com.ascensionlib.atlas.ExpeditionRun.Part;
import com.ascensionlib.atlas.ExpeditionRun.Role;
import com.ascensionlib.atlas.ExpeditionRun.Wild;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;

/**
 * One rule that changes how the whole map plays. Mirror and Silent run are only what the run tells ({@link ExpeditionRun#way}, the clues), and the
 * Longest day only its terms ({@link AtlasDirector#terms}).
 */
final class ExpeditionTwists {
    private ExpeditionTwists() {}

    static Part of(Twist twist) {
        return switch (twist) {
            case MOONLESS -> new Moonless();
            case STAMPEDE -> new Stampede();
            case FOG_OF_WAR -> new Fog();
            case ECHOES -> new Echoes("Twist: " + Twist.ECHOES.label + ". " + Twist.ECHOES.line + ".");
            case RISING_FRONT -> new RisingFront();
            case WILD_WEATHER -> new WildWeather();
            case GLASS_BRIDGES -> new Crumbling("Twist: " + Twist.GLASS_BRIDGES.label + ". " + Twist.GLASS_BRIDGES.line + ".", 2400);
            case LONGEST_DAY, MIRROR, SILENT_RUN -> new Turn(twist) {};
        };
    }

    private abstract static class Turn implements Part {
        private final Twist twist;

        Turn(Twist twist) { this.twist = twist; }

        @Override public String told() { return "Twist: " + twist.label + ". " + twist.line + "."; }
    }

    /** A wild's body is not drawn until the owner is close; what it is worth sparkles in the dark (ExpeditionRun draws that). */
    private static final class Moonless extends Turn {
        Moonless() { super(Twist.MOONLESS); }

        @Override public void tick(ExpeditionRun run, ServerLevel level, ServerPlayer player) {
            if (run.ticks % 10 != 0) return;
            for (var wild : run.out.values()) {
                var body = run.body(level, wild);
                if (body == null) continue;
                boolean hide = player != null && wild.role != Role.PRIZE && !body.isBattling() && body.distanceToSqr(player) > 12 * 12;
                if (body.isInvisible() != hide) body.setInvisible(hide);
            }
        }
    }

    private static final class Stampede extends Turn {
        Stampede() { super(Twist.STAMPEDE); }

        @Override public void tick(ExpeditionRun run, ServerLevel level, ServerPlayer player) {
            if (run.ticks % 900 != 0) return;
            int moved = 0;
            for (var wild : run.about()) {
                if (wild.role != Role.WILD || run.random.nextInt(3) == 0 || run.layout().secret(wild.isle.cell())) continue;
                // one that is being looked at stays: it would only be taken from under a ball
                var body = run.body(level, wild);
                if (body != null && player != null && body.distanceToSqr(player) < 10 * 10) continue;
                var beside = run.places.beside(wild.isle);
                if (!beside.isEmpty() && run.move(level, wild, run.places.stop(beside.get(run.random.nextInt(beside.size()))))) moved++;
            }
            if (moved > 0) run.hint("The wilds are on the move.");
            run.sound(SoundEvents.HORSE_GALLOP, 0.7f);
        }
    }

    private static final class Fog extends Turn {
        Fog() { super(Twist.FOG_OF_WAR); }

        @Override public void begin(ExpeditionRun run) { run.sight(this, 48); }

        @Override public void tick(ExpeditionRun run, ServerLevel level, ServerPlayer player) {
            if (player != null && run.ticks % 10 == 0) ExpeditionMechanics.weather(level, player, ParticleTypes.CLOUD, 14, 14);
        }
    }

    /** What is beaten comes back once, somewhere else, stronger and a tier rarer: worth a catch it did not have before. */
    static final class Echoes implements Part {
        private final String told;
        private final Set<Wild> echoes = new HashSet<>();

        Echoes(String told) { this.told = told; }

        @Override public String told() { return told; }

        @Override public void gone(ExpeditionRun run, Wild wild, How how) {
            if (how != How.BEATEN || wild.role != Role.WILD || echoes.contains(wild)) return;
            var open = run.places.open().stream().filter(p -> p != wild.isle).toList();
            var place = open.isEmpty() ? null : run.places.stop(open.get(run.random.nextInt(open.size())));
            if (place == null) return;
            var echo = run.add(place, wild.species, Role.WILD, Math.min(100, wild.level + 10), null);
            run.raise(echo);
            echoes.add(echo);
            run.say("An echo of " + wild.name() + " wakes on " + place.name() + ".", ChatFormatting.LIGHT_PURPLE);
        }
    }

    /** One region after another: rare wilds and short sight while it lasts. */
    private static final class RisingFront extends Turn {
        private static final int SWEEP = 3600;
        private int region = -1;

        RisingFront() { super(Twist.RISING_FRONT); }

        @Override public void tick(ExpeditionRun run, ServerLevel level, ServerPlayer player) {
            if (run.ticks % SWEEP == 600) {
                region = (region + 1) % 3;
                int here = region;
                run.about().stream().filter(w -> w.isle.region() == here && w.role == Role.WILD).forEach(run::raise);
                run.say("The front rolls over " + run.plan.map().regions().get(region).name() + ". Rarer wilds come out in it.", ChatFormatting.YELLOW);
                run.sound(SoundEvents.ELDER_GUARDIAN_AMBIENT, 0.6f);
            }
            if (region < 0 || run.ticks % 10 != 0) return;
            boolean in = run.isle.region() == region;
            run.sight(this, in ? 40 : 400);
            if (in && player != null) ExpeditionMechanics.weather(level, player, ExpeditionMechanics.element(run.plan.type()), 40, 0);
        }
    }

    /** Storms over the whole map, two minutes in every five. */
    private static final class WildWeather extends Turn {
        private static final int ROUND = 6000, CALM = 3600;

        WildWeather() { super(Twist.WILD_WEATHER); }

        @Override public void tick(ExpeditionRun run, ServerLevel level, ServerPlayer player) {
            int at = run.ticks % ROUND;
            if (at == CALM) {
                // each storm brings out one in three of those it has not touched
                run.about().stream().filter(w -> w.role == Role.WILD && !w.raised && run.random.nextInt(3) == 0).forEach(run::raise);
                run.say("A storm comes in. Rarer wilds are out in it.", ChatFormatting.YELLOW);
                run.sound(SoundEvents.LIGHTNING_BOLT_THUNDER, 1f);
            }
            if (at == 0 && run.ticks > 0) run.say("The storm passes.", ChatFormatting.YELLOW);
            if (run.ticks % 10 != 0) return;
            boolean storm = at >= CALM;
            run.sight(this, storm ? 32 : 400);
            if (storm && player != null) ExpeditionMechanics.weather(level, player, ParticleTypes.RAIN, 90, 0);
        }
    }

    /**
     * A bridge goes once the owner has crossed it, and comes back after {@code mends} ticks. One that is the only way off the isle they are now on
     * stays, so nobody is ever left waiting on a dead end.
     */
    static final class Crumbling implements Part {
        private final String told;
        private final int mends;
        private ExpeditionBridge on;
        private final java.util.Map<ExpeditionBridge, Integer> back = new java.util.HashMap<>();

        Crumbling(String told, int mends) {
            this.told = told;
            this.mends = mends;
        }

        @Override public String told() { return told; }

        @Override public void tick(ExpeditionRun run, ServerLevel level, ServerPlayer player) {
            back.entrySet().removeIf(each -> {
                if (each.getValue() > run.ticks) return false;
                run.spans.want(each.getKey().link, true);
                return true;
            });
            if (player == null || run.rides.riding()) return;
            var now = run.spans.under(player);
            var left = on;
            on = now;
            if (left == null || now != null || !left.up || back.containsKey(left)) return;
            var isle = run.places.under(player.getX() - run.camp.getX(), player.getZ() - run.camp.getZ());
            if (isle == null || !left.link.touches(isle.cell()) || !run.spans.otherWay(isle.cell(), left.link)) return;
            run.spans.want(left.link, false);
            back.put(left, run.ticks + mends);
        }
    }
}
