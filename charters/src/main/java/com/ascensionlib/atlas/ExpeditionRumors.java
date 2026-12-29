package com.ascensionlib.atlas;

import static com.ascensionlib.atlas.ExpeditionQuests.b;

import com.ascensionlib.atlas.AtlasMap.Habitat;
import com.ascensionlib.atlas.AtlasMap.Rumor;
import com.ascensionlib.atlas.ExpeditionLayout.Placed;
import com.ascensionlib.atlas.ExpeditionPlaces.Place;
import com.ascensionlib.atlas.ExpeditionRun.How;
import com.ascensionlib.atlas.ExpeditionRun.Part;
import com.ascensionlib.atlas.ExpeditionRun.Role;
import com.ascensionlib.atlas.ExpeditionRun.Wild;
import com.ascensionlib.atlas.ExpeditionSites.Site;
import com.cobbleascend.domain.Rarity;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Side finds: two or three to a map. A rumor pays in information, in a rarer wild that takes one of the Charter's own catches, or in the run's one
 * extra catch, which all of them share ({@link ExpeditionRun#bonusCatch}).
 */
final class ExpeditionRumors {
    private ExpeditionRumors() {}

    abstract static class Find implements Part {
        final Rumor rumor;

        Find(Rumor rumor) { this.rumor = rumor; }

        @Override public String told() { return "Rumor: " + rumor.label + ". " + rumor.line + "."; }
    }

    static Part of(Rumor rumor) {
        return switch (rumor) {
            case CRYSTAL -> new Crystal();
            case DISTORTION -> new Distortion();
            case WANDERER -> new Wanderer();
            case SHRINE -> new Shrine();
            case LOST_CUB -> new LostCub();
            case HIDDEN_ISLE -> new HiddenIsle();
            case WATCHTOWER -> new Watchtower();
            case GLYPH_TRAIL -> new GlyphTrail();
            case ELDER_GUARDIAN -> new ElderGuardian();
            case WEATHER_VANE -> new WeatherVane();
        };
    }

    /** The bridge a rumor hides, or null when the map had no edge to hang one on. */
    private static ExpeditionLayout.Bridge secret(ExpeditionRun run, Rumor rumor) {
        return run.layout().secrets().stream().filter(s -> s.rumor() == rumor).map(ExpeditionLayout.Secret::bridge).findFirst().orElse(null);
    }

    static void open(ExpeditionRun run, ExpeditionLayout.Bridge bridge, String why) {
        run.spans.want(bridge, true);
        run.found(run.camp.offset(run.spans.get(bridge).landing(bridge.from())).getCenter(), why + " A bridge now leads from " + run.places.isle(bridge.from()).name() + " to "
                + run.places.isle(bridge.to()).name() + ".");
    }

    /** A guard, and behind it a crystal with a rarer wild inside. */
    private static final class Crystal extends Find {
        private Place place;
        private Wild guard;

        Crystal() { super(Rumor.CRYSTAL); }

        @Override public void begin(ExpeditionRun run) {
            place = run.places.one(true, p -> true);
            var beside = place == null ? null : run.places.any(place.isle());
            if (beside == null) return;
            var at = BlockPos.containing(place.at(run.camp));
            run.sites.set(at, b(Blocks.AMETHYST_BLOCK));
            run.sites.set(at.above(), b(Blocks.AMETHYST_BLOCK));
            run.sites.set(at.above(2), b(Blocks.AMETHYST_CLUSTER));
            guard = run.add(beside, run.habitats.prize(Habitat.BULWARK, run.random).species(), Role.GUARDIAN, 90, null);
        }

        @Override public void gone(ExpeditionRun run, Wild wild, How how) {
            if (wild != guard || !how.won()) return;
            var at = BlockPos.containing(place.at(run.camp));
            for (int y = 2; y >= 0; y--) run.sites.set(at.above(y), b(Blocks.AIR));
            var sealed = run.add(place, run.habitats.prize(run.homes[place.isle().region()], run.random), Role.CUB);
            run.floor(sealed, Rarity.RARE);
            run.raise(sealed);
            run.found(place.at(run.camp), "The crystal breaks, and a wild " + sealed.name() + " steps out.");
            run.sound(SoundEvents.AMETHYST_CLUSTER_BREAK, 0.8f);
            run.bonusCatch("The crystal's light stays with you.");
        }

        @Override public void marks(ExpeditionRun run, ServerLevel level, ServerPlayer player, boolean calm) {
            if (guard != null && run.known(guard) && place.at(run.camp).distanceTo(player.position()) < 64)
                ExpeditionMarks.ring(level, player, place.at(run.camp), ExpeditionMarks.VIOLET, run.ticks, 10, 1.6);
        }
    }

    /** Three wilds from elsewhere on the map are pulled here, each a tier rarer. */
    private static final class Distortion extends Find {
        private Place place;
        private int due;

        Distortion() { super(Rumor.DISTORTION); }

        @Override public void begin(ExpeditionRun run) {
            place = run.places.one(false, p -> true);
            if (place != null) run.sites.at(place, ExpeditionMarks.VIOLET, b(Blocks.CRYING_OBSIDIAN), () -> {
                due = run.ticks + 100;
                run.found(place.at(run.camp), "The ring bends the air. Something is coming.");
            }).dwell(40, "The ring hums");
        }

        @Override public void tick(ExpeditionRun run, ServerLevel level, ServerPlayer player) {
            if (due == 0 || run.ticks < due) return;
            due = 0;
            var from = place.at(run.camp);
            var far = run.about().stream().filter(w -> w.role == Role.WILD && w.isle != place.isle() && !run.layout().secret(w.isle.cell()))
                    .sorted(Comparator.comparingDouble(w -> -w.at.distanceToSqr(from))).toList();
            int moved = 0;
            for (var wild : far) {
                if (moved == 3) break;
                if (!run.move(level, wild, run.places.stop(place.isle()))) continue;
                run.raise(wild);
                moved++;
            }
            if (moved > 0) run.found(from, moved + " wild Pokemon have been pulled through, each rarer than before.");
        }
    }

    /** One strong wild that is never anywhere for long, and then nowhere. */
    private static final class Wanderer extends Find {
        private static final int COMES = 2400, STAYS = 400, HOPS = 5;

        private Wild wild;
        private int hops, next;

        Wanderer() { super(Rumor.WANDERER); }

        @Override public void tick(ExpeditionRun run, ServerLevel level, ServerPlayer player) {
            if (wild == null) {
                if (run.ticks < COMES || player == null) return;
                var place = run.places.stop(near(run));
                if (place == null) return;
                wild = run.add(place, run.habitats.prize(null, run.random), Role.CUB);
                run.floor(wild, Rarity.EPIC);
                wild.glows = true;
                next = run.ticks + STAYS;
                run.say("A Wanderer has come to " + wild.isle.name() + ", " + run.toward(player, wild.at) + ". It will not stay.", ChatFormatting.LIGHT_PURPLE);
                run.sound(SoundEvents.BELL_BLOCK, 1.2f);
                return;
            }
            if (run.ticks < next || !run.known(wild)) return;
            if (run.engaged(level, wild)) { next = run.ticks + 100; return; }
            if (++hops > HOPS) {
                run.dismiss(level, wild, false);
                run.say("The Wanderer has moved on.", ChatFormatting.LIGHT_PURPLE);
                return;
            }
            var beside = run.places.beside(wild.isle);
            if (!beside.isEmpty()) run.move(level, wild, run.places.stop(beside.get(run.random.nextInt(beside.size()))));
            next = run.ticks + STAYS;
            if (player != null) run.hint("The Wanderer: " + wild.isle.name() + ", " + run.toward(player, wild.at));
        }

        private static Placed near(ExpeditionRun run) {
            var beside = run.places.beside(run.isle);
            return beside.isEmpty() ? run.places.open().get(0) : beside.get(run.random.nextInt(beside.size()));
        }

        @Override public void marks(ExpeditionRun run, ServerLevel level, ServerPlayer player, boolean calm) {
            if (wild == null || !run.known(wild)) return;
            var at = run.position(level, wild);
            if (at.distanceTo(player.position()) <= run.sight()) ExpeditionMarks.beam(level, player, at, ExpeditionMarks.PINK, run.ticks, calm);
        }
    }

    /** A minute of standing still, for what it knows. */
    private static final class Shrine extends Find {
        Shrine() { super(Rumor.SHRINE); }

        @Override public void begin(ExpeditionRun run) {
            var place = run.places.one(true, p -> true);
            if (place != null) run.sites.at(place, ExpeditionMarks.WHITE, b(Blocks.CHISELED_TUFF_BRICKS),
                    () -> run.found(place.at(run.camp), "The shrine answers. " + run.quest.secret(run))).dwell(1200, "Listening");
        }
    }

    /** A young one that runs from a fight, and costs no catch. */
    private static final class LostCub extends Find {
        private Wild cub;

        LostCub() { super(Rumor.LOST_CUB); }

        @Override public void begin(ExpeditionRun run) {
            var place = run.places.one(false, p -> true);
            if (place == null) return;
            cub = run.add(place, run.habitats.prize(Habitat.SPROUT, run.random).species(), Role.CUB, 5 + run.random.nextInt(16), Rarity.RARE);
        }

        @Override public void tick(ExpeditionRun run, ServerLevel level, ServerPlayer player) {
            if (cub == null || run.ticks % 5 != 0 || !run.known(cub)) return;
            var body = run.body(level, cub);
            if (body != null && body.isBattling()) run.leave(level, cub);
        }

        @Override public void gone(ExpeditionRun run, Wild wild, How how) {
            if (wild == cub && how == How.CAUGHT) run.bonusCatch("The lost cub is safe with you.");
        }

        @Override public void marks(ExpeditionRun run, ServerLevel level, ServerPlayer player, boolean calm) {
            if (cub == null || !run.known(cub)) return;
            var at = run.position(level, cub);
            if (at.distanceTo(player.position()) < 48) ExpeditionMarks.ring(level, player, at, ExpeditionMarks.PINK, run.ticks, 8, 1.4);
        }
    }

    /** An isle nobody can reach until the contract is under way. */
    private static final class HiddenIsle extends Find {
        private boolean open;

        HiddenIsle() { super(Rumor.HIDDEN_ISLE); }

        @Override public void stepped(ExpeditionRun run) { if (run.quest.done * 2 >= run.quest.total()) show(run); }

        @Override public void tick(ExpeditionRun run, ServerLevel level, ServerPlayer player) {
            if (player != null && run.quest.total() == 0 && run.ticks >= 3600) show(run);       // nothing to step through: time does it
        }

        private void show(ExpeditionRun run) {
            var bridge = secret(run, rumor);
            if (open || bridge == null) return;
            open = true;
            open(run, bridge, "An isle comes out of the mist.");
        }
    }

    /** The whole map's sparkles for a minute. */
    private static final class Watchtower extends Find {
        Watchtower() { super(Rumor.WATCHTOWER); }

        @Override public void begin(ExpeditionRun run) {
            var place = run.places.one(true, p -> true);
            if (place != null) run.sites.at(place, ExpeditionMarks.BLUE, b(Blocks.SMOOTH_QUARTZ), () -> {
                run.found(place.at(run.camp), "You can see the whole map from here. Every rare wild shows for a minute.");
                run.reveal(1200);
            }).dwell(40, "Looking out");
        }
    }

    private static final class GlyphTrail extends Find {
        private int read;

        GlyphTrail() { super(Rumor.GLYPH_TRAIL); }

        @Override public void begin(ExpeditionRun run) {
            var bridge = secret(run, rumor);
            var glyphs = bridge == null ? List.<Place>of() : run.places.spread(3, false, p -> true);
            for (var place : glyphs)
                run.sites.at(place, ExpeditionMarks.TEAL, b(Blocks.CHISELED_DEEPSLATE), () -> {
                    read++;
                    run.found(place.at(run.camp), "Glyph " + read + " of " + glyphs.size() + " wakes.");
                    if (read == glyphs.size()) open(run, bridge, "The glyphs answer each other.");
                }).dwell(20, "The glyph glows");
        }
    }

    /** Old, strong, and worth one of the Charter's own catches. */
    private static final class ElderGuardian extends Find {
        private Wild elder;

        ElderGuardian() { super(Rumor.ELDER_GUARDIAN); }

        @Override public void begin(ExpeditionRun run) {
            var place = run.places.one(true, p -> run.places.far(p) >= 3);
            if (place == null) return;
            elder = run.add(place, run.habitats.prize(Habitat.ELDER, run.random).species(), Role.GUARDIAN, 100, Rarity.EPIC);
            elder.glows = true;
        }

        @Override public void entered(ExpeditionRun run, Placed isle) {
            if (elder != null && isle == elder.isle && run.known(elder)) run.hint("Something old is watching.");
        }
    }

    /** Three vanes and one storm: the first that is turned sends it over its own region. */
    private static final class WeatherVane extends Find {
        private final List<Site> vanes = new ArrayList<>();
        private int storm = -1;

        WeatherVane() { super(Rumor.WEATHER_VANE); }

        @Override public void begin(ExpeditionRun run) {
            for (int region = 0; region < 3; region++) {
                int here = region;
                var place = run.places.one(false, p -> p.region() == here);
                if (place == null) continue;
                var name = run.plan.map().regions().get(region).name();
                vanes.add(run.sites.at(place, ExpeditionMarks.WHITE, b(Blocks.WAXED_CUT_COPPER), () -> turn(run, here, name)).dwell(40, "Send the storm over " + name));
            }
        }

        private void turn(ExpeditionRun run, int region, String name) {
            storm = region;
            vanes.forEach(v -> v.done = true);
            run.about().stream().filter(w -> w.isle.region() == region && w.role != Role.PRIZE).forEach(run::raise);
            run.found(run.player() == null ? Vec3.ZERO : run.player().position(), "The storm breaks over " + name + ". Its wilds are rarer now, and harder to see.");
            run.sound(SoundEvents.LIGHTNING_BOLT_THUNDER, 1f);
        }

        @Override public void tick(ExpeditionRun run, ServerLevel level, ServerPlayer player) {
            if (storm < 0 || run.ticks % 10 != 0) return;
            boolean in = run.isle.region() == storm;
            run.sight(this, in ? 48 : 400);
            if (in && player != null) ExpeditionMechanics.weather(level, player, net.minecraft.core.particles.ParticleTypes.RAIN, 60, 0);
        }
    }
}
