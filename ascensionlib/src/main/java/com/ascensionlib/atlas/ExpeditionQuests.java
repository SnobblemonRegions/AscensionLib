package com.ascensionlib.atlas;

import com.ascensionlib.atlas.AtlasMap.Contract;
import com.ascensionlib.atlas.AtlasMap.Habitat;
import com.ascensionlib.atlas.AtlasMap.Mechanic;
import com.ascensionlib.atlas.AtlasMap.Twist;
import com.ascensionlib.atlas.ExpeditionLayout.Placed;
import com.ascensionlib.atlas.ExpeditionPlaces.Place;
import com.ascensionlib.atlas.ExpeditionRun.How;
import com.ascensionlib.atlas.ExpeditionRun.Part;
import com.ascensionlib.atlas.ExpeditionRun.Role;
import com.ascensionlib.atlas.ExpeditionRun.Wild;
import com.ascensionlib.atlas.ExpeditionSites.Site;
import com.ascensionlib.atlas.HuntPanel.Row;
import com.cobblemon.mod.common.pokemon.Species;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RotationSegment;
import net.minecraft.world.phys.Vec3;

/**
 * What a run asks for. Every contract is some steps and then one prize Pokemon; the prize has a catch of its own, and catching or beating it charts
 * the star. Each can be done by one player on any map, in any order they walk it.
 */
final class ExpeditionQuests {
    private ExpeditionQuests() {}

    static Quest of(Contract contract) {
        return switch (contract) {
            case HUNT -> new Hunt();
            case CENSUS -> new Census();
            case BEACONS -> new Beacons();
            case MIGRATION -> new Migration();
            case GAUNTLET -> new Gauntlet();
            case SURVEY -> new Survey();
            case DEN -> new Den();
        };
    }

    static BlockState b(Block block) { return block.defaultBlockState(); }

    abstract static class Quest implements Part {
        final Contract contract;
        int done;
        Wild prize;
        /** Whether the prize has been told of by name. */
        boolean named;

        Quest(Contract contract) { this.contract = contract; }

        /** Steps before the prize is set down. */
        abstract int total();

        /** What the panel lists: at most four. */
        abstract List<Row> rows(ExpeditionRun run, ServerPlayer player);

        /** Something in the run found time or a way past a step: the next one is done, or what stands in its place is given. */
        abstract void skip(ExpeditionRun run);

        final void step(ExpeditionRun run) {
            if (done >= total()) return;
            done++;
            if (done == 1) run.tell("island.contract", null);
            for (var part : run.parts) part.stepped(run);
            if (done >= total()) reveal(run);
        }

        final void reveal(ExpeditionRun run) {
            if (run.outcome != HuntPanel.Outcome.HUNTING || run.known(prize)) return;
            named = true;
            run.waiting.add(0, prize);
        }

        /** The name's letters as far as the owner has earned them, blanks between; null for none. */
        List<String> letters(ExpeditionRun run) {
            if (!named || prize == null) return null;
            return prize.name().chars().limit(16).mapToObj(c -> String.valueOf((char) c)).toList();
        }

        /** Whether the contract still needs this wild, so that nothing takes it away. */
        boolean wants(ExpeditionRun run, Wild wild) { return false; }

        /** Where the prize is, for those who ask a shrine. */
        String secret(ExpeditionRun run) { return "The " + contract.prize + " waits on " + prize.isle.name() + "."; }

        /** Places the run leads to next: what an aurora leans toward. */
        Vec3 goal(ExpeditionRun run, Vec3 from) { return prize.at; }

        /** The finale, which every map has. */
        static Place finale(ExpeditionRun run) { return run.places.middle(run.layout().finale(run.plan.type())); }

        /** An isle among the furthest from the camp, and any place on it. */
        static Place lair(ExpeditionRun run) {
            var open = run.places.open();
            int furthest = open.stream().mapToInt(run.places::far).max().orElseThrow();
            var far = open.stream().filter(p -> run.places.far(p) >= Math.max(2, furthest - 1)).toList();
            return run.places.any(far.get(run.random.nextInt(far.size())));
        }

        static Row next(String title, String text) { return new Row(title, text, "next"); }

        static Row done(String title, String text) { return new Row(title, text, "done"); }

        static Row todo(String title, String text) { return new Row(title, text, "todo"); }

        static Site nearest(ServerPlayer player, List<Site> sites) {
            return sites.stream().filter(s -> !s.done).min(Comparator.comparingDouble(s -> s.at.distanceToSqr(player.position()))).orElse(null);
        }
    }

    /**
     * Something hidden that three signs lead to, each telling the next thing about it whatever order they are read in: how its name starts, which way it
     * lies, and the isle it is on.
     */
    private abstract static class Trail extends Quest {
        static final int SIGNS = 3;
        final List<Site> signs = new ArrayList<>();
        final List<String> clues = new ArrayList<>();

        Trail(Contract contract) { super(contract); }

        abstract String word();

        void lay(ExpeditionRun run, Placed hidden) {
            for (int i = 0; i < SIGNS; i++) {
                int step = i;
                var place = run.places.one(true, isle -> isle != hidden && run.openAt(isle, step));
                if (place == null) place = run.places.one(true, isle -> run.openAt(isle, step));
                if (place == null) throw new IllegalStateException("No room for a sign on " + run.plan.map().name());
                var at = place;
                var site = run.sites.at(place, ExpeditionMarks.GOLD, b(Blocks.CHISELED_STONE_BRICKS), () -> read(run, at.at(run.camp)));
                site.beam();
                // on a map of mirrors a sign shows only from its own half
                if (run.plan.has(Mechanic.MIRRORED)) site.when(() -> run.isle.cell().x() < 0 == at.isle().cell().x() < 0 || run.isle == at.isle());
                signs.add(site);
            }
        }

        abstract String clue(ExpeditionRun run, int n);

        private void read(ExpeditionRun run, Vec3 at) {
            int n = clues.size();
            var clue = clue(run, n);
            if (at != null && run.plan.has(Twist.SILENT_RUN)) {
                write(run, at, clue);
                clue = "It is written on the sign.";
            }
            clues.add(clue);
            var line = word() + " " + (n + 1) + " of " + SIGNS + ": " + clue;
            if (at != null) run.found(at, line);
            else run.say(line, ChatFormatting.AQUA);
            step(run);
        }

        /** The clue as a sign standing where it was read, for the run that tells nothing. */
        private static void write(ExpeditionRun run, Vec3 at, String clue) {
            var player = run.player();
            if (player == null) return;
            var level = player.serverLevel();
            var spot = BlockPos.containing(at);
            for (var way : Direction.Plane.HORIZONTAL) {
                var here = spot.relative(way);
                if (!level.getBlockState(here).isAir() || !level.getBlockState(here.below()).isCollisionShapeFullBlock(level, here.below())) continue;
                level.setBlock(here, b(Blocks.OAK_SIGN).setValue(StandingSignBlock.ROTATION,
                        RotationSegment.convertToSegment(way.getOpposite())), Block.UPDATE_ALL);
                if (!(level.getBlockEntity(here) instanceof SignBlockEntity sign)) return;
                var text = new SignText();
                var line = new StringBuilder();
                int row = 0;
                for (var word : clue.split(" ")) {
                    if (line.length() + word.length() > 15 && row < 3) {
                        text = text.setMessage(row++, Component.literal(line.toString().trim()));
                        line.setLength(0);
                    }
                    line.append(word).append(' ');
                }
                text = text.setMessage(row, Component.literal(line.toString().trim()));
                sign.setText(text, true);
                sign.setWaxed(true);
                sign.setChanged();
                level.sendBlockUpdated(here, sign.getBlockState(), sign.getBlockState(), Block.UPDATE_ALL);
                return;
            }
            run.say(clue, ChatFormatting.AQUA);                                       // nowhere to stand one: better told than lost
        }

        @Override void skip(ExpeditionRun run) {
            var sign = signs.stream().filter(s -> !s.done).findFirst().orElse(null);
            if (sign == null) return;
            sign.done = true;
            read(run, null);
        }

        static String starts(String name) { return "Its name begins with " + Character.toUpperCase(name.charAt(0)) + " and is " + name.length() + " letters long."; }

        static String lies(ExpeditionRun run, Place place) {
            double x = place.spot().x(), z = place.spot().z();
            return "It waits far to the " + run.way(x, z) + " of camp, about " + Math.max(10, Math.round(Math.hypot(x, z) / 10.0) * 10) + " blocks off.";
        }

        List<Row> signRows(ServerPlayer player, ExpeditionRun run) {
            var out = new ArrayList<Row>();
            for (int i = 0; i < SIGNS; i++) {
                var title = word() + " " + (i + 1);
                var near = i == clues.size() ? nearest(player, signs) : null;
                if (i < clues.size()) out.add(done(title, clues.get(i)));
                else if (near != null) out.add(next(title + " \u00b7 " + near.place.name(), run.toward(player, near.at)));
                else out.add(todo(title, "Unread"));
            }
            return out;
        }

        /** The first clue gives the first letter and the length, and nothing more of the name is ever sent before the end. */
        List<String> blanks(String name) {
            if (clues.isEmpty()) return null;
            var out = new ArrayList<String>();
            for (int i = 0; i < Math.min(16, name.length()); i++) out.add(i == 0 ? name.substring(0, 1).toUpperCase(Locale.ROOT) : "");
            return out;
        }
    }

    /** Three tracks, then the Quarry. */
    private static final class Hunt extends Trail {
        private Place den;

        Hunt() { super(Contract.HUNT); }

        @Override int total() { return SIGNS; }

        @Override String word() { return "Track"; }

        @Override public String told() { return "A Quarry hides on this map. Find its three tracks (gold beams) to learn where."; }

        @Override public void begin(ExpeditionRun run) {
            den = lair(run);
            lay(run, den.isle());
            prize = run.prize(den, run.habitats.prize(null, run.random).species(), 100);
        }

        @Override String clue(ExpeditionRun run, int n) {
            return n == 0 ? starts(prize.name()) : n == 1 ? lies(run, den) : "It waits on " + den.name() + ". Follow the red beam.";
        }

        @Override List<Row> rows(ExpeditionRun run, ServerPlayer player) { return signRows(player, run); }

        @Override List<String> letters(ExpeditionRun run) { return named ? super.letters(run) : blanks(prize.name()); }
    }

    /** Three claw marks lead to a den; its guardian is the last stage of a line, and the heir behind it the first. */
    private static final class Den extends Trail {
        private Place den;
        private Species elder;
        private Wild guardian;

        Den() { super(Contract.DEN); }

        @Override int total() { return SIGNS + 1; }

        @Override String word() { return "Claw mark"; }

        @Override public String told() { return "A den is hidden on this map. Find three claw marks (gold beams), beat what guards it, and its heir is yours to catch."; }

        @Override public void begin(ExpeditionRun run) {
            den = lair(run);
            lay(run, den.isle());
            var line = run.habitats.line(run.random);
            var young = line == null ? run.habitats.prize(Habitat.SPROUT, run.random).species() : line.species();
            elder = Habitats.last(young);
            prize = run.prize(den, young, 50);
        }

        @Override String clue(ExpeditionRun run, int n) {
            if (n == 0) return "Its guardian's name begins with " + Character.toUpperCase(elder.getName().charAt(0)) + ".";
            return n == 1 ? lies(run, den) : "The den is on " + den.name() + ".";
        }

        @Override public void stepped(ExpeditionRun run) {
            if (done != SIGNS) return;
            var beside = run.places.any(den.isle());
            guardian = run.add(beside == null ? den : beside, elder, Role.GUARDIAN, 95, null);
            guardian.glows = true;
            run.raise(guardian);
        }

        @Override public void gone(ExpeditionRun run, Wild wild, How how) {
            if (wild != guardian || !how.won()) return;
            run.found(prize.at, "The guardian has fallen, and the den's heir comes out.");
            step(run);
        }

        @Override void skip(ExpeditionRun run) {
            if (done < SIGNS) super.skip(run);
            else run.bonusCatch("Time to spare.");
        }

        @Override public void marks(ExpeditionRun run, ServerLevel level, ServerPlayer player, boolean calm) {
            if (guardian == null || !run.known(guardian)) return;
            var at = run.position(level, guardian);
            if (at.distanceTo(player.position()) <= run.sight()) ExpeditionMarks.beam(level, player, at, ExpeditionMarks.ORANGE, run.ticks, calm);
        }

        @Override List<Row> rows(ExpeditionRun run, ServerPlayer player) {
            var out = signRows(player, run);
            out.add(guardian == null ? todo("The guardian", "Find the den first") : run.known(guardian)
                    ? next("The guardian", run.toward(player, run.position(player.serverLevel(), guardian))) : done("The guardian", elder.getName() + " fell"));
            return out;
        }

    }

    /** So many different species of one habitat, caught or beaten; then a rare one of it. */
    private static final class Census extends Quest {
        private Habitat home;
        private int needed = 4;
        private final Map<Species, How> recorded = new HashMap<>();

        Census() { super(Contract.CENSUS); }

        @Override int total() { return needed; }

        @Override public String told() {
            return "The census wants " + needed + " different " + home.label + " species, caught or beaten. " + home.line + ". Then a rare one comes out.";
        }

        private static boolean lives(ExpeditionRun run, Species species, Habitat home) {
            var pick = run.habitats.find(species.getResourceIdentifier());
            return pick != null && pick.homes().contains(home);
        }

        private boolean counts(ExpeditionRun run, Species species) { return lives(run, species, home); }

        @Override boolean wants(ExpeditionRun run, Wild wild) { return done < needed && !recorded.containsKey(wild.species) && counts(run, wild.species); }

        /** The habitat with most to record is asked for, and never so many that losing two spoils it. */
        @Override public void settled(ExpeditionRun run) {
            var species = run.waiting.stream().filter(w -> w.role == Role.WILD && !run.layout().secret(w.isle.cell())).map(w -> w.species).collect(Collectors.toSet());
            long best = -1;
            for (var each : run.homes) {
                long here = species.stream().filter(s -> lives(run, s, each)).count();
                if (here > best) {
                    best = here;
                    home = each;
                }
            }
            // too few to ask for: more of the habitat come to stand in any free place
            for (var pick : run.habitats.in(home)) {
                if (best >= 4 || !counts(run, pick.species()) || species.contains(pick.species())) continue;
                var isle = run.places.open().stream().filter(p -> !run.layout().secret(p.cell())).skip(run.random.nextInt(5)).findFirst().orElse(null);
                var place = isle == null ? null : run.places.any(isle);
                if (place == null) continue;
                run.add(place, pick, Role.WILD);
                best++;
            }
            needed = (int) Math.max(1, Math.min(4, best - 2));
            prize = run.prize(finale(run), run.habitats.prize(home, run.random).species(), 100);
        }

        @Override public void gone(ExpeditionRun run, Wild wild, How how) {
            if (done >= needed || wild == prize || !counts(run, wild.species)) return;
            if (how.won() && !recorded.containsKey(wild.species)) {
                recorded.put(wild.species, how);
                run.say("Recorded: " + wild.name() + ", " + recorded.size() + " of " + needed + ".", ChatFormatting.AQUA);
                step(run);
                if (done >= needed) run.say("The census is full. A rare " + home.label + " has come out on " + prize.isle.name() + ".", ChatFormatting.AQUA);
                return;
            }
            var left = run.about().stream().map(w -> w.species).filter(s -> !recorded.containsKey(s) && counts(run, s)).distinct().count();
            if (recorded.size() + left < needed) run.lose("Too few " + home.label + " species are left to record.");
        }

        @Override void skip(ExpeditionRun run) {
            run.say("One entry of the census is waived.", ChatFormatting.AQUA);
            step(run);
        }

        @Override List<Row> rows(ExpeditionRun run, ServerPlayer player) {
            var out = new ArrayList<Row>();
            recorded.forEach((species, how) -> out.add(done(species.getName(), how == How.CAUGHT ? "Caught" : "Beaten")));
            while (out.size() < done) out.add(done("Waived", "One entry fewer"));
            if (done < needed) {
                var level = player.serverLevel();
                var near = run.about().stream().filter(w -> !run.layout().secret(w.isle.cell()) && !recorded.containsKey(w.species) && counts(run, w.species))
                        .min(Comparator.comparingDouble(w -> run.position(level, w).distanceToSqr(player.position()))).orElse(null);
                out.add(next(home.label + " species", near == null ? "None in the open. Look for a hidden isle" : near.name() + " \u00b7 " + run.toward(player, run.position(level, near))));
                while (out.size() < Math.min(4, needed)) out.add(todo(home.label + " species", "Not recorded"));
            }
            return out.subList(Math.max(0, out.size() - 4), out.size());
        }

        @Override Vec3 goal(ExpeditionRun run, Vec3 from) {
            if (done >= needed) return prize.at;
            return run.about().stream().filter(w -> !recorded.containsKey(w.species) && counts(run, w.species)).map(w -> w.at)
                    .min(Comparator.comparingDouble(from::distanceToSqr)).orElse(prize.at);
        }
    }

    /** A guardian at each of four landmarks; each that falls lights its beacon, and the last brings out the Warden. */
    private static final class Beacons extends Quest {
        private record Beacon(Wild guardian, Vec3 at) {}

        private final List<Beacon> beacons = new ArrayList<>();
        private final Set<Beacon> lit = new HashSet<>();

        Beacons() { super(Contract.BEACONS); }

        @Override int total() { return beacons.size(); }

        @Override public String told() { return beacons.size() + " beacons stand dark (gold beams), a guardian at each. Beat or catch all of them to wake the Warden."; }

        @Override public void begin(ExpeditionRun run) {
            var end = finale(run);
            for (int i = 0; i < 4; i++) {
                int step = i;
                var place = run.places.one(true, isle -> isle != end.isle() && run.openAt(isle, step));
                if (place == null) continue;
                run.sites.floor(place.at(run.camp), b(Blocks.POLISHED_DEEPSLATE));
                var guardian = run.add(place, run.habitats.prize(run.homes[place.isle().region()], run.random).species(), Role.GUARDIAN, 90, null);
                run.raise(guardian);
                beacons.add(new Beacon(guardian, place.at(run.camp)));
            }
            prize = run.prize(end, run.habitats.prize(run.homes[end.isle().region()], run.random).species(), 100);
        }

        @Override public void gone(ExpeditionRun run, Wild wild, How how) {
            var beacon = beacons.stream().filter(b -> b.guardian() == wild).findFirst().orElse(null);
            if (beacon != null && how.won()) light(run, beacon);
        }

        private void light(ExpeditionRun run, Beacon beacon) {
            if (!lit.add(beacon)) return;
            run.found(beacon.at(), "Beacon " + lit.size() + " of " + beacons.size() + " is lit." + (lit.size() == beacons.size() ? " The Warden wakes on " + prize.isle.name() + "." : ""));
            step(run);
        }

        @Override void skip(ExpeditionRun run) { beacons.stream().filter(b -> !lit.contains(b)).findFirst().ifPresent(b -> light(run, b)); }

        @Override public void marks(ExpeditionRun run, ServerLevel level, ServerPlayer player, boolean calm) {
            for (var beacon : beacons)
                if (beacon.at().distanceTo(player.position()) <= run.sight())
                    ExpeditionMarks.beam(level, player, beacon.at(), lit.contains(beacon) ? ExpeditionMarks.GREEN : ExpeditionMarks.GOLD, run.ticks, calm);
        }

        @Override List<Row> rows(ExpeditionRun run, ServerPlayer player) {
            var near = beacons.stream().filter(b -> !lit.contains(b)).min(Comparator.comparingDouble(b -> b.at().distanceToSqr(player.position()))).orElse(null);
            var out = new ArrayList<Row>();
            for (var beacon : beacons) {
                var name = ExpeditionRun.capital(beacon.guardian().isle.name().replaceFirst("^the ", ""));
                out.add(lit.contains(beacon) ? done(name, beacon.guardian().name() + " fell") : beacon == near
                        ? next(name, beacon.guardian().name() + " \u00b7 " + run.toward(player, beacon.at())) : todo(name, "Dark"));
            }
            return out;
        }

        @Override Vec3 goal(ExpeditionRun run, Vec3 from) {
            return beacons.stream().filter(b -> !lit.contains(b)).map(Beacon::at).min(Comparator.comparingDouble(from::distanceToSqr)).orElse(prize.at);
        }
    }

    /** A herd crosses the map isle by isle, and is gone at the end of it. */
    private static final class Migration extends Quest {
        private static final int STOPS = 8, FOLLOWERS = 4, CROSSING = 12000;

        private final List<Wild> herd = new ArrayList<>();
        private final List<Placed> route = new ArrayList<>();
        private int stop, stay, moves;

        Migration() { super(Contract.MIGRATION); }

        @Override int total() { return 0; }

        @Override public String told() {
            return "A herd is crossing this map, an isle at a time, and its leader is the one to catch or beat. It is on " + route.get(0).name() + " and leaves after "
                    + route.size() + " stops.";
        }

        @Override public void begin(ExpeditionRun run) {
            // from an isle near the camp toward the far end, never straight back
            var open = run.places.open();
            var starts = open.stream().filter(p -> run.places.far(p) >= 2 && run.places.far(p) <= 3).toList();
            for (int i = 0; i < 12 && route.size() < STOPS; i++) {                     // the longest road of a few tries
                var road = road(run, (starts.isEmpty() ? open : starts).get(run.random.nextInt((starts.isEmpty() ? open : starts).size())));
                if (road.size() <= route.size()) continue;
                route.clear();
                route.addAll(road);
            }
            moves = stay = CROSSING / route.size();                                    // a short road is walked slowly, so every herd is about as long
            var pick = run.habitats.prize(run.homes[route.get(0).region()], run.random);
            prize = run.prize(run.places.any(route.get(0)), pick.species(), 100);
            var family = run.habitats.family(pick.species());
            for (int i = 0; i < FOLLOWERS; i++) {
                var place = run.places.any(route.get(0));
                if (place == null) place = run.places.stop(route.get(0));
                herd.add(run.add(place, family.get(run.random.nextInt(family.size())), Role.HERD));
            }
            run.reserved += FOLLOWERS;
            reveal(run);
        }

        private static List<Placed> road(ExpeditionRun run, Placed start) {
            var road = new ArrayList<>(List.of(start));
            while (road.size() < STOPS) {
                var next = new ArrayList<>(run.places.beside(road.get(road.size() - 1)));
                next.removeIf(road::contains);
                if (next.isEmpty()) break;
                Collections.shuffle(next, run.random);
                next.sort(Comparator.comparingInt(p -> -run.places.far(p)));
                road.add(next.get(next.size() > 1 && run.random.nextInt(3) == 0 ? 1 : 0));
            }
            return road;
        }

        @Override public void tick(ExpeditionRun run, ServerLevel level, ServerPlayer player) {
            if (run.outcome != HuntPanel.Outcome.HUNTING || run.shutOff(route.get(stop)) || --moves > 0) return;      // it waits for whoever is still behind a gate
            if (run.engaged(level, prize)) { moves = 100; return; }                    // the herd does not leave its leader in a fight
            if (++stop >= route.size()) {
                for (var wild : herd) run.dismiss(level, wild, false);
                run.dismiss(level, prize, true);
                run.lose("The herd has left the map.");
                return;
            }
            moves = stay;
            var to = route.get(stop);
            run.move(level, prize, run.places.stop(to));
            for (var wild : herd) run.move(level, wild, run.places.stop(to));
            run.say("The herd moves on to " + to.name() + (stop == route.size() - 1 ? ", its last stop." : "."), ChatFormatting.AQUA);
            run.sound(SoundEvents.HORSE_GALLOP, 0.8f);
        }

        @Override void skip(ExpeditionRun run) {
            moves += stay;
            run.say("The herd rests here a while longer.", ChatFormatting.AQUA);
        }

        @Override String secret(ExpeditionRun run) {
            return stop + 1 < route.size() ? "The herd goes next to " + route.get(stop + 1).name() + "." : "This is the herd's last stop.";
        }

        @Override List<Row> rows(ExpeditionRun run, ServerPlayer player) {
            if (run.outcome != HuntPanel.Outcome.HUNTING) return List.of(done("The herd", route.size() + " stops"));
            return List.of(next("Stop " + (stop + 1) + " of " + route.size() + " \u00b7 " + route.get(stop).name(), run.toward(player, run.position(player.serverLevel(), prize))),
                    run.shutOff(route.get(stop)) ? todo("Behind a gate", "It waits until the way is open") : todo(stop + 1 < route.size() ? "Moves on in" : "Leaves the map in", HuntPanel.clock(Math.max(0, moves / 100 * 5))));
        }
    }

    /** The prize waits at the far end from the start; the clock and stronger wilds are what stands between. */
    private static final class Gauntlet extends Quest {
        Gauntlet() { super(Contract.GAUNTLET); }

        @Override int total() { return 0; }

        @Override public String told() { return "The Champion, " + prize.name() + ", waits on " + prize.isle.name() + ". Wilds are fewer and rarer, and the clock is short."; }

        @Override public void begin(ExpeditionRun run) {
            prize = run.prize(finale(run), run.habitats.prize(Habitat.ELDER, run.random).species(), 100);
            reveal(run);
        }

        @Override void skip(ExpeditionRun run) {
            run.extraTime += 3600;
            run.say("Three minutes are added to the clock.", ChatFormatting.AQUA);
        }

        @Override List<Row> rows(ExpeditionRun run, ServerPlayer player) {
            if (run.isle == prize.isle && run.outcome == HuntPanel.Outcome.HUNTING) return List.of(done("Reach " + prize.isle.name(), "Done"));
            return List.of(run.outcome == HuntPanel.Outcome.HUNTING ? next("Reach " + prize.isle.name(), run.toward(player, prize.at)) : done("Reach " + prize.isle.name(), "Done"));
        }
    }

    /** A landmark to stand at for a moment, eight times over: then the map gives up what it hides, and its mate. */
    private static final class Survey extends Quest {
        private final List<Site> points = new ArrayList<>();
        private Place den;

        Survey() { super(Contract.SURVEY); }

        @Override int total() { return points.size(); }

        @Override public String told() { return "Stand a moment at " + points.size() + " landmarks (gold beams) to chart the map. Then the Quarry shows itself, with its mate and a catch to spare."; }

        @Override public void begin(ExpeditionRun run) {
            den = lair(run);
            for (int i = 0; i < 8; i++) {
                int step = i / 3;
                var place = run.places.one(true, isle -> isle != den.isle() && run.openAt(isle, step) && points.stream().noneMatch(s -> s.place.isle() == isle));
                if (place == null) continue;
                points.add(run.sites.at(place, ExpeditionMarks.GOLD, b(Blocks.CHISELED_QUARTZ_BLOCK), () -> chart(run, place)).beam().dwell(50, "Charting"));
            }
            prize = run.prize(den, run.habitats.prize(run.homes[den.isle().region()], run.random).species(), 100);
        }

        private void chart(ExpeditionRun run, Place place) {
            run.found(place.at(run.camp), ExpeditionRun.capital(place.name()) + " is charted, " + (done + 1) + " of " + total() + ".");
            step(run);
            if (done < total()) return;
            run.say("The map is whole. The Quarry is on " + den.name() + ".", ChatFormatting.AQUA);
            var beside = run.places.any(den.isle());
            run.raise(run.add(beside == null ? den : beside, prize.species, Role.HERD, 80, null));
            run.bonusCatch("Its mate is with it.");
        }

        @Override void skip(ExpeditionRun run) {
            points.stream().filter(s -> !s.done).findFirst().ifPresent(site -> {
                site.done = true;
                chart(run, site.place);
            });
        }

        @Override List<Row> rows(ExpeditionRun run, ServerPlayer player) {
            var near = nearest(player, points);
            var out = new ArrayList<Row>();
            out.add(near == null ? done("Landmarks", total() + " of " + total() + " charted") : todo("Landmarks", done + " of " + total() + " charted"));
            if (near != null) out.add(next(ExpeditionRun.capital(near.place.name()), run.toward(player, near.at)));
            return out;
        }

        @Override Vec3 goal(ExpeditionRun run, Vec3 from) {
            return points.stream().filter(s -> !s.done).map(s -> s.at).min(Comparator.comparingDouble(from::distanceToSqr)).orElse(prize.at);
        }
    }
}
