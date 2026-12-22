package com.ascensionlib.atlas;

import static com.ascensionlib.atlas.ExpeditionQuests.b;

import com.ascensionlib.atlas.AtlasMap.Habitat;
import com.ascensionlib.atlas.AtlasMap.Mechanic;
import com.ascensionlib.atlas.ExpeditionLayout.Bridge;
import com.ascensionlib.atlas.ExpeditionLayout.Placed;
import com.ascensionlib.atlas.ExpeditionPlaces.Place;
import com.ascensionlib.atlas.ExpeditionRun.How;
import com.ascensionlib.atlas.ExpeditionRun.Part;
import com.ascensionlib.atlas.ExpeditionRun.Role;
import com.ascensionlib.atlas.ExpeditionRun.Wild;
import com.cobblemon.mod.common.Cobblemon;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Each map's own rule, one that no other map has. They come in families: bridges that open and shut, ways to be carried, gates that something opens,
 * weather, and changes to who lives where. Whatever a rule shuts, what opens it is on ground that can be reached before (docs/CHARTERS-DESIGN.md).
 */
final class ExpeditionMechanics {
    private ExpeditionMechanics() {}

    static Part of(Mechanic mechanic) {
        return switch (mechanic) {
            // bridges
            case PLATES -> new Grown("Many bridges here are out. Step on a glowing pad to pour one for 30 seconds.", 600, false);
            case VINES -> new Grown("Seed pads (small rings) grow a vine bridge to the next layer. It withers after a minute.", 1200, true);
            case TIDE -> new Tide();
            case ROCKFALL -> new Rockfall();
            case CRUMBLE -> new ExpeditionTwists.Crumbling("Each arch drops away behind you, and is back after 20 seconds.", 400);
            case SILK -> new ExpeditionTwists.Crumbling("A silk strand frays once you have crossed it, and is spun again after 45 seconds.", 900);
            case LANTERN_PATHS -> new LanternPaths();
            case SHIFTING_SANDS -> new Shuffle("Every 90 seconds a sandstorm moves the bridges.", "The sand shifts. Some bridges are gone and others are back.", 1800);
            case HEX_DOORS -> new Shuffle("Every two minutes the hive turns, and other ways open.", "The hive turns.", 2400);
            case DISSOLVE -> new Shuffle("Cloud bridges dissolve and form again elsewhere every two minutes.", "The clouds part and join again.", 2400);
            case SIGNALS -> new Signals();
            case RIBS -> told("Every bridge here is a rib of something very old.");
            // gates
            case THORNS -> new Thorns();
            case SIEGE_GATES -> new Guarded("Each ward's gate is shut until its guard falls (orange beam).", "The gate opens.", false);
            case MASTERS -> new Guarded("Each stair is sealed until its master falls (orange beam).", "The master bows, and the stair opens.", false);
            case BRACKET -> new Guarded("Four fighters stand between you and the last region (orange beams). Beat them in any order.", "The bracket is won, and the arena opens.", true);
            case CHARGE -> new Charge();
            case RAINBOW_STAIRS -> new Rings();
            case RIDDLES -> new Riddles();
            // carried
            case VENTS -> new Leaps("Heat vents (small rings) throw you across the lake. Each fires once a minute.", 5, 1200, false, ExpeditionMarks.ORANGE, Blocks.MAGMA_BLOCK, 16, SoundEvents.FIRECHARGE_USE);
            case LAUNCH_NESTS -> new Leaps("Launch nests (small rings) throw you across to another turn of the spiral.", 5, 200, true, ExpeditionMarks.WHITE, Blocks.HAY_BLOCK, 18, SoundEvents.PHANTOM_FLAP);
            case UPDRAFTS -> new Leaps("Updrafts (small rings) lift you from one layer to another.", 5, 100, false, ExpeditionMarks.WHITE, Blocks.CALCITE, 12, SoundEvents.PHANTOM_FLAP).across();
            case BUBBLES -> new Leaps("Bubble columns (small rings) carry you between the layers. The deeper, the rarer.", 5, 100, false, ExpeditionMarks.BLUE, Blocks.SOUL_SAND, 5, SoundEvents.BUBBLE_COLUMN_UPWARDS_INSIDE).across().deep();
            case WIND_LANES -> new WindLanes();
            case SLIDES -> new Lanes("Every bridge that leads down is a slide. Step on its ring to ride it.", 1.3, true);
            case CONVEYORS -> new Lanes("Every bridge is a conveyor. Step on its ring to ride it; a switch (blue ring) turns them all round.", 0.9, false);
            case CURRENTS -> new Circuit("Currents (small rings) carry you round a loop of isles, one stream blue and one green.", 2, 5, false);
            case RAILS -> new Circuit("Rail stops (small rings) take you to the next stop or the one after. Each switches over when it is used.", 1, 7, true);
            case BARGES -> new Shuttle("A barge runs a loop of docks. It waits 14 seconds at each: step on its ring to ride.", Blocks.SPRUCE_PLANKS);
            case CRANE -> new Shuttle("A crane platform goes from isle to isle. It waits 14 seconds at each: step on its ring to ride.", Blocks.IRON_BLOCK);
            case SHAFTS -> new Shafts();
            case FAIRY_RINGS -> new Twins("Step into a mushroom ring and wait to be carried to its twin.", 5, false);
            case MIND_PADS -> new Twins("Pads come in pairs of one colour. Stand on one to step out of the other.", 5, false);
            case DOORS -> new Twins("Doors (small rings) lead to each other, and change places after every step of your contract.", 5, true);
            // weather
            case ASHFALL -> new Ashfall();
            case STORM_FRONT -> new StormFront();
            case WHITEOUT -> new Whiteout();
            case GAS -> new Gas();
            case NIGHTFALL -> new Nightfall();
            case LIGHTS_OUT -> new LightsOut();
            // who lives where
            case HERDS -> new Living("Wilds here keep to herds of four.") {
                @Override public void rules(ExpeditionRun run) { run.herd = 4; }
            };
            case SEASONS -> new Living("Spring is crowded, summer less so, and the few wilds of autumn are a tier rarer.") {
                @Override public void rules(ExpeditionRun run) {
                    run.crowding[0] = 3;
                    run.crowding[1] = 2;
                    run.regionTier[2] = 1;
                }
            };
            case VATS -> new Vats();
            case SWARM -> new Swarm();
            case DIG_SITES -> new DigSites();
            case BOUNTIES -> new Bounties();
            case REST_STOPS -> new RestStops();
            case SEANCE -> new ExpeditionTwists.Echoes("What you beat here comes back once, elsewhere on the map: ten levels stronger and a tier rarer.");
            // told and seen
            case AURORA -> new Aurora();
            case GLOW_TRAIL -> new GlowTrail();
            case MIRRORED -> told("One half is the other's reflection: marks show only from their own half, and east is told as west.");
            case LOW_GRAVITY -> new LowGravity();
            case GREED_VAULT -> new GreedVault();
            case PAR_TIME -> new ParTime();
        };
    }

    // ------------------------------------------------------------------------------------------------------------------ what they share

    /** A rule that is explained on arrival. */
    private abstract static class Living implements Part {
        private final String told;

        Living(String told) { this.told = told; }

        @Override public String told() { return told; }
    }

    private static Part told(String line) { return new Living(line) {}; }

    /** What drifts in the air of a type's bad weather. */
    static ParticleOptions element(String type) {
        return switch (type) {
            case "fire" -> ParticleTypes.LAVA;
            case "water" -> ParticleTypes.RAIN;
            case "electric" -> ParticleTypes.ELECTRIC_SPARK;
            case "grass", "bug" -> ParticleTypes.SPORE_BLOSSOM_AIR;
            case "ice" -> ParticleTypes.SNOWFLAKE;
            case "poison" -> ParticleTypes.WARPED_SPORE;
            case "ghost", "dark" -> ParticleTypes.SOUL_FIRE_FLAME;
            case "dragon" -> ParticleTypes.DRAGON_BREATH;
            case "psychic", "fairy" -> ParticleTypes.ENCHANT;
            case "flying" -> ParticleTypes.CLOUD;
            default -> ParticleTypes.WHITE_ASH;
        };
    }

    /** Weather round the owner and nobody else: {@code count} specks, none nearer than {@code near}, so that it closes the view in and not the eyes. */
    static void weather(ServerLevel level, ServerPlayer player, ParticleOptions what, int count, int near) {
        if (com.ascensionlib.AscensionApi.calmEffects(player.getUUID())) count /= 3;
        if (near == 0) {
            level.sendParticles(player, what, false, player.getX(), player.getY() + 4, player.getZ(), count, 7, 3, 7, 0.01);
            return;
        }
        for (int i = 0; i < 6; i++) {
            double a = level.getRandom().nextDouble() * Math.PI * 2, d = near + level.getRandom().nextInt(8);
            level.sendParticles(player, what, true, player.getX() + Math.cos(a) * d, player.getY() + 1.5, player.getZ() + Math.sin(a) * d, Math.max(1, count / 6), 2, 1.5, 2, 0.01);
        }
    }

    /** An isle on the near side of a gate with room for {@code need} things, as near the gate as can be; null when there is none. */
    private static Placed doorstep(ExpeditionRun run, int gate, int need) {
        var reach = run.stages.reach(gate);
        var ways = run.stages.gate(gate);
        var open = new ArrayList<>(run.places.open().stream().filter(p -> reach.contains(p.cell()) && run.places.room(p) >= need).toList());
        Collections.shuffle(open, run.random);
        return open.stream().min(Comparator.comparingInt(p -> ways.stream().mapToInt(w -> Math.min(p.cell().steps(w.from()), p.cell().steps(w.to()))).min().orElse(9))).orElse(null);
    }

    private static String seconds(int ticks) { return Math.max(1, (ticks + 19) / 20) + " s"; }

    /** Gates between the regions, all shut at first. */
    private abstract static class Gates extends Living {
        Gates(String told) { super(told); }

        @Override public void rules(ExpeditionRun run) { for (int i = 0; i < run.stages.gates(); i++) if (shuts(run, i)) run.spans.want(run.stages.gate(i), link -> false); }

        boolean shuts(ExpeditionRun run, int gate) { return true; }

        @Override public String shut(ExpeditionRun run, Bridge link) {
            for (int i = 0; i < run.stages.gates(); i++) if (run.stages.gate(i).contains(link)) return "This way is still shut. " + super.told();
            return null;
        }

        static void open(ExpeditionRun run, int gate, String line) {
            run.spans.want(run.stages.gate(gate), link -> true);
            var name = run.plan.map().regions().get(run.stages.order.get(gate + 1)).name();
            run.say(line + " The way to " + name + " is open.", ChatFormatting.AQUA);
            run.sound(SoundEvents.IRON_DOOR_OPEN, 0.7f);
        }
    }

    // ------------------------------------------------------------------------------------------------------------------ bridges

    /** Bridges that are out until someone steps on the pad at either end, and go again after a time. */
    private static final class Grown extends Living {
        private final int stands;
        private final boolean crossings;
        private final Map<Bridge, Integer> until = new HashMap<>();

        Grown(String told, int stands, boolean crossings) {
            super(told);
            this.stands = stands;
            this.crossings = crossings;
        }

        @Override public void rules(ExpeditionRun run) {
            Collection<Bridge> links = crossings ? ExpeditionStages.crossings(run.layout()) : ExpeditionStages.loose(run.layout(), 1, run.random);
            for (var link : links) {
                run.spans.want(link, false);
                for (var cell : List.of(link.from(), link.to()))
                    run.sites.at(run.spans.pad(link, cell), crossings ? ExpeditionMarks.GREEN : ExpeditionMarks.ORANGE, b(crossings ? Blocks.MOSS_BLOCK : Blocks.POLISHED_BLACKSTONE), () -> {
                        run.spans.want(link, true);
                        until.put(link, run.ticks + stands);
                        run.hint("The bridge stands for " + stands / 20 + " seconds");
                    }).dwell(8, (String) null).stays().when(() -> !run.spans.up(link));
            }
        }

        @Override public void tick(ExpeditionRun run, ServerLevel level, ServerPlayer player) {
            until.entrySet().removeIf(each -> {
                if (each.getValue() > run.ticks) return false;
                run.spans.want(each.getKey(), false);
                return true;
            });
        }
    }

    /** Two minutes from one low water to the next; the sand bridges drown at high. */
    private static final class Tide extends Living {
        private static final int ROUND = 2400, HIGH = 1500;
        private final Set<Bridge> sand = new HashSet<>();

        Tide() { super("The tide turns every two minutes. At high water the sand bridges between the regions, and some others, are gone for 45 seconds."); }

        @Override public void rules(ExpeditionRun run) {
            sand.addAll(ExpeditionStages.crossings(run.layout()));
            sand.addAll(ExpeditionStages.loose(run.layout(), 0.5, run.random));
        }

        @Override public void tick(ExpeditionRun run, ServerLevel level, ServerPlayer player) {
            int at = run.ticks % ROUND;
            if (at == HIGH - 200) run.hint("The tide comes in in 10 seconds");
            if (at == HIGH) turn(run, false, "High water. The sand bridges are under.");
            if (at == 0) turn(run, true, "Low water. The sand bridges are clear.");
        }

        @Override public String shut(ExpeditionRun run, Bridge link) { return sand.contains(link) ? "Under water. The tide goes out in " + seconds(ROUND - run.ticks % ROUND) : null; }

        private void turn(ExpeditionRun run, boolean low, String line) {
            run.spans.want(sand, link -> low);
            run.hint(line);
            run.sound(SoundEvents.GENERIC_SPLASH, low ? 1.2f : 0.7f);
        }
    }

    /** Every 40 seconds rocks close half the ways for ten. */
    private static final class Rockfall extends Living {
        private Set<Bridge> shut = Set.of();

        @Override public String shut(ExpeditionRun run, Bridge link) { return shut.contains(link) ? "Blocked by rocks for " + seconds(200 - run.ticks % 800) : null; }

        Rockfall() { super("Rockfalls close about half the bridges for ten seconds, every forty."); }

        @Override public void tick(ExpeditionRun run, ServerLevel level, ServerPlayer player) {
            int at = run.ticks % 800;
            if (at == 700) run.hint("Rocks are loose. A fall is coming");
            if (at == 0 && run.ticks > 0) {
                var closed = new HashSet<Bridge>();
                for (var link : run.layout().bridges()) if (run.random.nextBoolean()) closed.add(link);
                shut = closed;
                run.spans.want(shut, link -> false);
                run.sound(SoundEvents.GENERIC_EXPLODE.value(), 0.6f);
            }
            if (at == 200 && !shut.isEmpty()) {
                run.spans.want(shut, link -> true);
                shut = Set.of();
            }
        }
    }

    /** Only the bridges round the owner are there. */
    private static final class LanternPaths extends Living {
        LanternPaths() { super("Bridges here are real only near you. They come as you reach an isle and go when you leave."); }

        @Override public void rules(ExpeditionRun run) { run.spans.want(run.layout().bridges(), link -> link.touches(run.isle.cell())); }

        @Override public void entered(ExpeditionRun run, Placed isle) { run.spans.want(run.layout().bridges(), link -> link.touches(isle.cell())); }
    }

    /** Some bridges are away, and every so often others are instead; there is always a way to everywhere. */
    private static final class Shuffle extends Living {
        private final String line;
        private final int every;

        Shuffle(String told, String line, int every) {
            super(told);
            this.line = line;
            this.every = every;
        }

        @Override public void rules(ExpeditionRun run) { shuffle(run); }

        @Override public void tick(ExpeditionRun run, ServerLevel level, ServerPlayer player) {
            if (run.ticks % every == every - 200) run.hint("The bridges move in 10 seconds");
            if (run.ticks % every != 0) return;
            shuffle(run);
            run.hint(line);
            run.sound(SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), 0.6f);
        }

        private static void shuffle(ExpeditionRun run) {
            var away = ExpeditionStages.loose(run.layout(), 0.9, run.random);
            // the ways off the isle the owner is on stay: one more bridge never shuts anyone out
            run.spans.want(run.layout().bridges(), link -> link.touches(run.isle.cell()) || !away.contains(link));
        }

        @Override public String shut(ExpeditionRun run, Bridge link) { return "No bridge here now. They move in " + seconds(every - run.ticks % every); }
    }

    /** Lanterns to light; each is answered from an isle nobody could reach. */
    private static final class Signals extends Living {
        Signals() { super("Light a signal lantern (blue ring) and another answers: a hidden bridge comes out."); }

        @Override public void begin(ExpeditionRun run) {
            for (var secret : run.layout().secrets()) {
                if (secret.rumor() != null) continue;
                var place = run.places.one(false, isle -> true);
                if (place == null) { run.spans.want(secret.bridge(), true); continue; }
                run.sites.at(place, ExpeditionMarks.BLUE, b(Blocks.SMOOTH_BASALT), () -> ExpeditionRumors.open(run, secret.bridge(), "The signal is answered.")).beam().dwell(40, "Signalling");
            }
        }
    }

    // ------------------------------------------------------------------------------------------------------------------ gates

    /** Gates that open as the contract goes on, or in time for a contract that has fewer steps than there are gates. */
    private static final class Thorns extends Gates {
        private static final int LATEST = 3600;
        private int opened;

        Thorns() { super("Thorns shut off two regions. One opens at each step of your contract, or after three minutes."); }

        @Override public void tick(ExpeditionRun run, ServerLevel level, ServerPlayer player) {
            if (opened < run.stages.gates() && (run.quest.done > opened || run.ticks >= LATEST * (opened + 1))) open(run, opened++, "The thorns draw back.");
        }
    }

    /** A guard before each gate; or four of them before the last alone. */
    private static final class Guarded extends Gates {
        private final String line;
        private final boolean last;
        private final Map<Wild, Integer> guards = new HashMap<>();

        Guarded(String told, String line, boolean last) {
            super(told);
            this.line = line;
            this.last = last;
        }

        @Override boolean shuts(ExpeditionRun run, int gate) { return !last || gate == run.stages.gates() - 1; }

        @Override public void begin(ExpeditionRun run) {
            for (int gate = 0; gate < run.stages.gates(); gate++) {
                if (!shuts(run, gate)) continue;
                var reach = run.stages.reach(gate);
                for (int i = 0; i < (last ? 4 : 1); i++) {
                    var place = last ? run.places.one(true, isle -> reach.contains(isle.cell())) : null;
                    var isle = place == null ? doorstep(run, gate, 1) : null;
                    if (isle != null) place = run.places.middle(isle);
                    if (place == null) continue;
                    var guard = run.add(place, run.habitats.prize(run.homes[place.isle().region()], run.random).species(), Role.GUARDIAN, 85 + run.random.nextInt(11), null);
                    run.raise(guard);
                    guards.put(guard, gate);
                }
                if (!guards.containsValue(gate)) run.spans.want(run.stages.gate(gate), link -> true);
            }
        }

        @Override public void gone(ExpeditionRun run, Wild wild, How how) {
            var gate = guards.remove(wild);
            if (gate == null) return;
            if (guards.containsValue(gate)) run.say(guards.size() + " more to beat.", ChatFormatting.AQUA);
            else open(run, gate, line);
        }

        @Override public void marks(ExpeditionRun run, ServerLevel level, ServerPlayer player, boolean calm) {
            for (var guard : guards.keySet()) {
                var at = run.position(level, guard);
                if (at.distanceTo(player.position()) <= run.sight()) ExpeditionMarks.beam(level, player, at, ExpeditionMarks.ORANGE, run.ticks, calm);
            }
        }
    }

    /** Charge gathers as the owner walks, and a coil takes it to open its gate. */
    private static final class Charge extends Gates {
        private static final double NEED = 150;
        private double charge;
        private Vec3 last;

        Charge() { super("Walking builds charge. Bring a full one to a coil (blue beam) to open the way on."); }

        @Override public void begin(ExpeditionRun run) {
            for (int i = 0; i < run.stages.gates(); i++) {
                int gate = i;
                var isle = doorstep(run, gate, 1);
                if (isle == null) { run.spans.want(run.stages.gate(gate), link -> true); continue; }
                run.sites.at(run.places.middle(isle), ExpeditionMarks.BLUE, b(Blocks.WAXED_COPPER_BLOCK), () -> {
                    charge = 0;
                    open(run, gate, "The coil takes your charge.");
                }).beam().dwell(20, "Discharging").when(() -> charge >= NEED);
            }
        }

        @Override public void tick(ExpeditionRun run, ServerLevel level, ServerPlayer player) {
            if (player == null) return;
            var at = player.position();
            double moved = last == null || run.rides.riding() ? 0 : Math.hypot(at.x - last.x, at.z - last.z);
            last = at;
            if (charge >= NEED || moved > 2) return;                                   // a leap that long is no step
            double before = charge;
            charge = Math.min(NEED, charge + moved);
            if (charge >= NEED) {
                run.hint("Fully charged. Find a coil");
                run.sound(SoundEvents.BEACON_ACTIVATE, 1.6f);
            } else if ((int) (before * 4 / NEED) != (int) (charge * 4 / NEED)) run.hint("Charge  " + ExpeditionSites.bar((int) charge, (int) NEED));
        }
    }

    /** A ring to light below each stair. */
    private static final class Rings extends Gates {
        Rings() { super("Light the ring at the foot of each rainbow stair (pink beam) and it builds itself."); }

        @Override public void begin(ExpeditionRun run) {
            for (int i = 0; i < run.stages.gates(); i++) {
                int gate = i;
                var isle = doorstep(run, gate, 1);
                if (isle == null) { run.spans.want(run.stages.gate(gate), link -> true); continue; }
                run.sites.at(run.places.middle(isle), ExpeditionMarks.PINK, b(Blocks.PEARLESCENT_FROGLIGHT), () -> open(run, gate, "The ring lights, and colour climbs from it.")).beam()
                        .dwell(60, "The ring is lighting");
            }
        }
    }

    /** Three stones on one isle, and a line that says which to trust. After a wrong one they rest a while, and the line is another. */
    private static final class Riddles extends Gates {
        private record Stone(String name, ExpeditionMarks.Look look, Block block, List<String> riddles) {}

        private static final List<Stone> STONES = List.of(
                new Stone("The red rose", ExpeditionMarks.RED, Blocks.RED_GLAZED_TERRACOTTA, List.of(
                        "Trust what pricks the hand that picks it.", "The sky will not catch you, nor the crown keep you. Go by the garden.", "One is worn, one is rung, one is grown. Take the one that is grown.")),
                new Stone("The blue bell", ExpeditionMarks.BLUE, Blocks.BLUE_GLAZED_TERRACOTTA, List.of(
                        "Trust what speaks when it is struck.", "Not the one with thorns, nor the one with points. Go by the sound.", "One is worn, one is rung, one is grown. Take the one that is rung.")),
                new Stone("The gold crown", ExpeditionMarks.GOLD, Blocks.YELLOW_GLAZED_TERRACOTTA, List.of(
                        "Trust what sits highest and works least.", "The flower fades and the chime dies away. Go by what lasts.", "One is worn, one is rung, one is grown. Take the one that is worn.")));

        private final Map<Placed, Integer> gates = new HashMap<>();
        private final Map<Integer, Integer> answers = new HashMap<>();
        private final Map<Integer, String> lines = new HashMap<>();
        private final Set<Integer> opened = new HashSet<>();
        private final Map<Integer, List<ExpeditionSites.Site>> stones = new HashMap<>();

        Riddles() { super("Riddle gates bar the way: three stones on one isle, and a line that tells you which to trust. A wrong one shuts all three for 30 seconds."); }

        @Override public void begin(ExpeditionRun run) {
            for (int i = 0; i < run.stages.gates(); i++) {
                int gate = i;
                var isle = doorstep(run, gate, 3);
                if (isle == null) { run.spans.want(run.stages.gate(gate), link -> true); opened.add(gate); continue; }
                gates.put(isle, gate);
                ask(run, gate);
                for (int s = 0; s < STONES.size(); s++) {
                    int stone = s;
                    stones.computeIfAbsent(gate, g -> new ArrayList<>()).add(run.sites.at(run.places.any(isle), STONES.get(s).look(), b(STONES.get(s).block()), () -> choose(run, gate, stone)).dwell(40, STONES.get(s).name()).stays()
                            .beam().when(() -> !opened.contains(gate)));
                }
            }
        }

        private void ask(ExpeditionRun run, int gate) {
            int answer = run.random.nextInt(STONES.size());
            answers.put(gate, answer);
            lines.put(gate, STONES.get(answer).riddles().get(run.random.nextInt(3)));
        }

        private void choose(ExpeditionRun run, int gate, int stone) {
            if (answers.get(gate) == stone) {
                opened.add(gate);
                open(run, gate, STONES.get(stone).name() + " was the one to trust.");
                return;
            }
            ask(run, gate);
            run.say(STONES.get(stone).name() + " was not to be trusted. The stones go quiet for 30 seconds, and the line has changed.", ChatFormatting.RED);
            run.sound(SoundEvents.BEACON_DEACTIVATE, 0.8f);
            for (var each : stones.get(gate)) each.readyAt = run.ticks + 600;
            read(run, gate);
        }

        private void read(ExpeditionRun run, int gate) { run.say("Three stones, and a line cut above them: \"" + lines.get(gate) + "\"", ChatFormatting.YELLOW); }

        @Override public void entered(ExpeditionRun run, Placed isle) {
            var gate = gates.get(isle);
            if (gate != null && !opened.contains(gate)) read(run, gate);
        }
    }

    // ------------------------------------------------------------------------------------------------------------------ carried

    private static final int BOARD = 25;                                               // long enough to walk over one without meaning to

    /** Pads in pairs far apart on foot and near by air. */
    private static final class Leaps extends Living {
        private final int pairs, recharge;
        private final boolean oneWay;
        private final ExpeditionMarks.Look look;
        private final Block floor;
        private final double rise;
        private final SoundEvent sound;
        private boolean across, deep;

        Leaps(String told, int pairs, int recharge, boolean oneWay, ExpeditionMarks.Look look, Block floor, double rise, SoundEvent sound) {
            super(told);
            this.pairs = pairs;
            this.recharge = recharge;
            this.oneWay = oneWay;
            this.look = look;
            this.floor = floor;
            this.rise = rise;
            this.sound = sound;
        }

        /** Only from one region to another. */
        Leaps across() { across = true; return this; }

        Leaps deep() { deep = true; return this; }

        @Override public void rules(ExpeditionRun run) { if (deep) run.regionTier[2] = 1; }

        @Override public void begin(ExpeditionRun run) {
            var used = new HashSet<Placed>();
            for (int i = 0; i < pairs; i++) {
                // the pair that saves most walking, of those within a leap of each other
                Placed from = null, to = null;
                int best = 0;
                for (var a : run.places.open()) {
                    if (used.contains(a) || run.places.room(a) == 0) continue;
                    var far = ExpeditionLayout.distances(a.cell(), run.layout().bridges());
                    for (var c : run.places.open()) {
                        int steps = a.cell().steps(c.cell());
                        if (used.contains(c) || c == a || steps < 2 || steps > 4 || across && a.region() == c.region() || run.places.far(c) < run.places.far(a)) continue;
                        int saved = (far.getOrDefault(c.cell(), 0) - steps) * 4 + run.random.nextInt(6) + 1;
                        if (saved > best) { best = saved; from = a; to = c; }
                    }
                }
                if (from == null) return;
                used.add(from);
                used.add(to);
                Place here = run.places.any(from), there = run.places.any(to);
                pad(run, here, there);
                if (!oneWay) pad(run, there, here);
            }
        }

        private void pad(ExpeditionRun run, Place here, Place there) {
            Vec3 from = here.at(run.camp), to = there.at(run.camp);
            var site = new ExpeditionSites.Site[1];
            site[0] = run.sites.at(here, look, b(floor), () -> {
                var player = run.player();
                if (player == null) return;
                site[0].readyAt = run.ticks + recharge;
                run.rides.go(player.serverLevel(), player, ExpeditionRides.arc(from, to, rise, 1.1), null, sound);
            }).dwell(BOARD, "To " + there.name()).stays();
        }
    }

    /** One way only, along a straight line, and down on any isle of it. */
    private static final class WindLanes extends Living {
        WindLanes() { super("Wind lanes (small rings) blow one way. You choose the lane; the wind chooses which isle along it."); }

        @Override public void begin(ExpeditionRun run) {
            int made = 0;
            var starts = new ArrayList<>(run.places.open());
            Collections.shuffle(starts, run.random);
            for (var start : starts) {
                if (made == 7) return;
                var ways = new ArrayList<List<Placed>>();
                for (int[] way : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    var line = new ArrayList<Placed>();
                    for (int k = 2; k <= 4; k++) {
                        var isle = run.places.isle(new ExpeditionLayout.Cell(start.cell().x() + way[0] * k, start.cell().z() + way[1] * k));
                        if (isle != null && !isle.camp() && !run.layout().secret(isle.cell()) && run.places.stop(isle) != null) line.add(isle);
                    }
                    if (line.size() > 1) ways.add(line);
                }
                if (ways.isEmpty()) continue;
                var line = ways.get(run.random.nextInt(ways.size()));
                var place = run.places.any(start);
                made++;
                var way = run.way(line.get(0).cell().x() - start.cell().x(), line.get(0).cell().z() - start.cell().z());
                run.sites.at(place, ExpeditionMarks.WHITE, b(Blocks.WHITE_GLAZED_TERRACOTTA), () -> {
                    var player = run.player();
                    if (player == null) return;
                    var to = run.places.stop(line.get(run.random.nextInt(line.size())));
                    run.rides.go(player.serverLevel(), player, ExpeditionRides.arc(place.at(run.camp), to.at(run.camp), 16, 1.2), null, SoundEvents.ELYTRA_FLYING);
                }).dwell(BOARD, "The wind blows " + way).stays();
            }
        }
    }

    /** Bridges that carry whoever steps on their near end: down only, or all one way until a switch turns them. */
    private static final class Lanes extends Living {
        private final double speed;
        private final boolean down;
        private boolean turned;

        Lanes(String told, double speed, boolean down) {
            super(told);
            this.speed = speed;
            this.down = down;
        }

        @Override public void rules(ExpeditionRun run) {
            for (var link : run.layout().bridges()) {
                int fall = run.layout().at(link.from()).height() - run.layout().at(link.to()).height();
                if (down && Math.abs(fall) < 2) continue;
                if (down) lane(run, link, fall > 0, () -> true);
                else {
                    lane(run, link, true, () -> !turned);
                    lane(run, link, false, () -> turned);
                }
            }
        }

        private void lane(ExpeditionRun run, Bridge link, boolean ahead, java.util.function.BooleanSupplier open) {
            var a = ahead ? link.from() : link.to();
            var c = link.other(a);
            Vec3 from = run.spans.pad(link, a), to = run.spans.pad(link, c);
            var bridge = run.spans.get(link);
            Vec3 on = run.camp.offset(bridge.landing(a)).getBottomCenter(), off = run.camp.offset(bridge.landing(c)).getBottomCenter();
            run.sites.at(from, down ? ExpeditionMarks.BLUE : ExpeditionMarks.ORANGE, null, () -> {
                var player = run.player();
                if (player != null && run.spans.up(link)) run.rides.go(player.serverLevel(), player, ExpeditionRides.line(List.of(from, on, off, to), 0.4, speed), null,
                        down ? SoundEvents.SNOW_GOLEM_AMBIENT : SoundEvents.PISTON_EXTEND);
            }).dwell(8, (String) null).stays().when(open);
        }

        @Override public void begin(ExpeditionRun run) {
            if (down) return;
            for (var place : run.places.spread(4, false, isle -> true))
                run.sites.at(place, ExpeditionMarks.BLUE, b(Blocks.REDSTONE_LAMP), () -> {
                    turned = !turned;
                    run.hint("Every line runs the other way now");
                    run.sound(SoundEvents.LEVER_CLICK, 0.8f);
                }).dwell(30, "Throwing the switch").stays();
        }
    }

    /** Stops in a loop, each leading to the next; with switches, to the next and the one after by turns. */
    private static final class Circuit extends Living {
        private final int loops, stops;
        private final boolean switches;

        Circuit(String told, int loops, int stops, boolean switches) {
            super(told);
            this.loops = loops;
            this.stops = stops;
            this.switches = switches;
        }

        /** Places round the map in the order of their bearing from its middle, so that a loop runs round and never doubles back. */
        static List<Place> round(ExpeditionRun run, int count) {
            var stops = new ArrayList<>(run.places.spread(count, false, isle -> true));
            double mx = stops.stream().mapToInt(p -> p.spot().x()).average().orElse(0), mz = stops.stream().mapToInt(p -> p.spot().z()).average().orElse(0);
            stops.sort(Comparator.comparingDouble(p -> Math.atan2(p.spot().z() - mz, p.spot().x() - mx)));
            return stops;
        }

        @Override public void begin(ExpeditionRun run) {
            for (int loop = 0; loop < loops; loop++) {
                var round = round(run, stops);
                if (round.size() < 3) return;
                var look = switches ? ExpeditionMarks.GOLD : loop == 0 ? ExpeditionMarks.BLUE : ExpeditionMarks.GREEN;
                for (int i = 0; i < round.size(); i++) {
                    int at = i;
                    var skip = new boolean[1];
                    java.util.function.Supplier<Place> next = () -> round.get((at + (skip[0] ? 2 : 1)) % round.size());
                    run.sites.at(round.get(i), look, b(switches ? Blocks.POLISHED_ANDESITE : Blocks.PRISMARINE_BRICKS), () -> {
                        var player = run.player();
                        if (player == null) return;
                        var to = next.get();
                        skip[0] = switches && !skip[0];
                        run.rides.go(player.serverLevel(), player, ExpeditionRides.line(List.of(round.get(at).at(run.camp), to.at(run.camp)), 12, 1.1),
                                b(switches ? Blocks.IRON_BLOCK : Blocks.DARK_PRISMARINE), switches ? SoundEvents.MINECART_RIDING : SoundEvents.BOAT_PADDLE_WATER);
                    }).dwell(BOARD, () -> "To " + next.get().name()).stays();
                }
            }
        }
    }

    /** One platform going round, whoever is on it or not. */
    private static final class Shuttle extends Living {
        private static final int WAITS = 280;
        private final Block block;
        private List<Place> stops = List.of();
        private int at, leaves = WAITS, step;
        private List<Vec3> path = List.of();
        private net.minecraft.world.entity.Display platform;

        Shuttle(String told, Block block) {
            super(told);
            this.block = block;
        }

        private boolean docked() { return path.isEmpty(); }

        @Override public void begin(ExpeditionRun run) {
            stops = Circuit.round(run, 6);
            for (int i = 0; i < stops.size(); i++) {
                int stop = i;
                run.sites.at(stops.get(i), ExpeditionMarks.GOLD, b(Blocks.POLISHED_DEEPSLATE), () -> {
                    var player = run.player();
                    if (player == null) return;
                    depart(run);
                    drop();
                    run.rides.go(player.serverLevel(), player, path, b(block), SoundEvents.PISTON_EXTEND);
                }).beam().dwell(15, () -> "To " + stops.get((stop + 1) % stops.size()).name()).stays().when(() -> docked() && at == stop);
            }
        }

        private void depart(ExpeditionRun run) {
            int next = (at + 1) % stops.size();
            path = ExpeditionRides.line(List.of(stops.get(at).at(run.camp), stops.get(next).at(run.camp)), 13, 0.9);
            at = next;
            step = 0;
        }

        private void drop() {
            if (platform != null) platform.discard();
            platform = null;
        }

        @Override public void tick(ExpeditionRun run, ServerLevel level, ServerPlayer player) {
            if (stops.size() < 2) return;
            if (docked()) {
                if (--leaves <= 0) depart(run);
            } else if (++step >= path.size()) {
                path = List.of();
                leaves = WAITS;
            }
            // seen going by from anywhere near, unless the owner is on it and has their own
            var here = docked() ? stops.get(at).at(run.camp) : path.get(step);
            boolean seen = player != null && !run.rides.riding() && here.distanceToSqr(player.position()) < 90 * 90 && level.isLoaded(net.minecraft.core.BlockPos.containing(here));
            if (!seen) { drop(); return; }
            if (platform == null || platform.isRemoved()) platform = run.rides.display(level, here, b(block));
            else platform.setPos(here.x, here.y, here.z);
        }

        @Override public void entered(ExpeditionRun run, Placed isle) {
            for (int i = 0; i < stops.size(); i++) {
                if (stops.get(i).isle() != isle || docked() && at == i) continue;
                int away = Math.floorMod(i - at, stops.size());
                run.hint("The platform is " + (away == 0 ? "coming in now" : away == 1 ? "one stop away" : away + " stops away"));
            }
        }

        @Override public void end(ExpeditionRun run, ServerPlayer player) { drop(); }
    }

    /** Holes that lead a layer down. */
    private static final class Shafts extends Living {
        Shafts() { super("Shafts (small rings) drop you to the layer below. There is no shaft back up."); }

        @Override public void rules(ExpeditionRun run) { run.regionTier[2] = 1; }

        @Override public void begin(ExpeditionRun run) {
            for (int layer = 0; layer < 2; layer++)
                for (int i = 0; i < 3; i++) {
                    int here = layer;
                    var top = run.places.one(false, isle -> isle.region() == here);
                    var under = top == null ? null : run.places.open().stream().filter(p -> p.region() == here + 1).min(Comparator.comparingInt(p -> p.cell().steps(top.isle().cell()))).orElse(null);
                    var foot = under == null ? null : run.places.stop(under);
                    if (foot == null) continue;
                    run.sites.at(top, ExpeditionMarks.ORANGE, b(Blocks.COARSE_DIRT), () -> {
                        var player = run.player();
                        if (player != null) run.rides.step(player.serverLevel(), player, foot.at(run.camp));
                    }).dwell(BOARD, "Down to " + foot.name()).stays();
                }
        }
    }

    /** Pairs that lead to each other; as doors they change partners now and then. */
    private static final class Twins extends Living {
        private static final List<ExpeditionMarks.Look> LOOKS = List.of(ExpeditionMarks.RED, ExpeditionMarks.BLUE, ExpeditionMarks.GREEN, ExpeditionMarks.VIOLET, ExpeditionMarks.ORANGE);
        private static final List<Block> FLOORS = List.of(Blocks.RED_WOOL, Blocks.BLUE_WOOL, Blocks.LIME_WOOL, Blocks.PURPLE_WOOL, Blocks.ORANGE_WOOL);

        private final int pairs;
        private final boolean change;
        private final List<Place> pads = new ArrayList<>();
        private final List<Integer> partner = new ArrayList<>();

        Twins(String told, int pairs, boolean change) {
            super(told);
            this.pairs = pairs;
            this.change = change;
        }

        @Override public void begin(ExpeditionRun run) {
            // near the camp with far from it, so that every pair is a journey
            pads.addAll(run.places.spread(pairs * 2, false, isle -> true));
            if (pads.size() % 2 != 0) pads.remove(pads.size() - 1);
            pads.sort(Comparator.comparingInt(p -> run.places.far(p.isle())));
            int half = pads.size() / 2;
            for (int i = 0; i < pads.size(); i++) partner.add((i + half) % pads.size());
            for (int i = 0; i < pads.size(); i++) {
                int here = i;
                run.sites.at(pads.get(i), change ? ExpeditionMarks.VIOLET : LOOKS.get(i % half % LOOKS.size()), b(change ? Blocks.CHISELED_BOOKSHELF : FLOORS.get(i % half % FLOORS.size())), () -> {
                    var player = run.player();
                    if (player != null) run.rides.step(player.serverLevel(), player, pads.get(partner.get(here)).at(run.camp));
                }).dwell(BOARD, () -> "To " + pads.get(partner.get(here)).name()).stays();
            }
        }

        private void change(ExpeditionRun run) {
            var order = new ArrayList<Integer>();
            for (int i = 0; i < pads.size(); i++) order.add(i);
            Collections.shuffle(order, run.random);
            for (int i = 0; i + 1 < order.size(); i += 2) {
                partner.set(order.get(i), order.get(i + 1));
                partner.set(order.get(i + 1), order.get(i));
            }
            run.say("Every door has changed places.", ChatFormatting.YELLOW);
            run.sound(SoundEvents.WOODEN_DOOR_CLOSE, 0.7f);
        }

        @Override public void stepped(ExpeditionRun run) { if (change) change(run); }

        @Override public void tick(ExpeditionRun run, ServerLevel level, ServerPlayer player) { if (change && run.quest.total() == 0 && run.ticks % 2400 == 0) change(run); }
    }

    // ------------------------------------------------------------------------------------------------------------------ weather

    /** Ash for a minute in every four: some wilds move and rarer ones come out. */
    private static final class Ashfall extends Living {
        private static final int ROUND = 4800, CLEAR = 3600;

        Ashfall() { super("Every few minutes ash falls for a minute. Wilds turn restless in it and rarer ones step out, but you see less far."); }

        @Override public void tick(ExpeditionRun run, ServerLevel level, ServerPlayer player) {
            int at = run.ticks % ROUND;
            if (at == CLEAR) {
                for (var wild : run.about()) {
                    if (wild.role != Role.WILD || run.random.nextInt(3) != 0) continue;
                    run.raise(wild);
                    var beside = run.places.beside(wild.isle);
                    if (!beside.isEmpty() && !run.layout().secret(wild.isle.cell())) run.move(level, wild, run.places.stop(beside.get(run.random.nextInt(beside.size()))));
                }
                run.say("Ash begins to fall. Rarer wilds are stirring.", ChatFormatting.YELLOW);
                run.sound(SoundEvents.FIRE_AMBIENT, 0.6f);
            }
            if (run.ticks % 10 != 0) return;
            run.sight(this, at >= CLEAR ? 48 : 400);
            if (at >= CLEAR && player != null) {
                weather(level, player, ParticleTypes.WHITE_ASH, 60, 0);
                weather(level, player, ParticleTypes.CAMPFIRE_COSY_SMOKE, 6, 12);
            }
        }
    }

    /** Over one region at a time, and round again. */
    private static final class StormFront extends Living {
        private static final int STAYS = 1800;
        private int region = -1;

        StormFront() { super("A storm front crosses the map, 90 seconds to a region. Under it wilds are a tier rarer, but no Scouter works."); }

        @Override public void tick(ExpeditionRun run, ServerLevel level, ServerPlayer player) {
            if (run.ticks % STAYS == 600) {
                region = (region + 1) % 3;
                int here = region;
                run.unscoutable.clear();
                run.unscoutable.add(here);
                run.about().stream().filter(w -> w.isle.region() == here && w.role == Role.WILD).forEach(run::raise);
                run.say("The front is over " + run.plan.map().regions().get(here).name() + ".", ChatFormatting.YELLOW);
                run.sound(SoundEvents.LIGHTNING_BOLT_THUNDER, 0.9f);
            }
            if (player != null && run.ticks % 10 == 0 && run.isle.region() == region) {
                weather(level, player, ParticleTypes.RAIN, 80, 0);
                weather(level, player, ParticleTypes.ELECTRIC_SPARK, 6, 5);
            }
        }
    }

    /** In for a minute and a half, out for two. */
    private static final class Whiteout extends Living {
        Whiteout() { super("The whiteout rolls in and out. Inside it you see no further than a lantern's light, so take your bearings while it is clear."); }

        @Override public void tick(ExpeditionRun run, ServerLevel level, ServerPlayer player) {
            int at = run.ticks % 4200;
            if (at == 2400) run.say("The whiteout rolls in.", ChatFormatting.YELLOW);
            if (at == 0 && run.ticks > 0) run.say("The sky clears.", ChatFormatting.YELLOW);
            if (run.ticks % 5 != 0) return;
            boolean in = at >= 2400;
            run.sight(this, in ? 18 : 400);
            if (!in || player == null) return;
            weather(level, player, ParticleTypes.SNOWFLAKE, 70, 0);
            weather(level, player, ParticleTypes.CLOUD, 24, 10);
        }
    }

    /** A bank of gas that goes with the wind; the owner has breath for 40 seconds in it, a little longer than it takes to pass someone who stands still. */
    private static final class Gas extends Living {
        private static final int BREATH = 800, CROSSES = 4800;
        private static final double DEEP = 78;
        private int breath = BREATH;
        private int dx, dz;

        Gas() { super("Gas drifts across the marsh with the wind. You have breath for 40 seconds in it, then you wake at camp. Its wilds are a tier rarer."); }

        @Override public void rules(ExpeditionRun run) {
            int[] way = new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}[run.random.nextInt(4)];
            dx = way[0];
            dz = way[1];
        }

        @Override public String told() { return super.told() + " The wind blows " + ExpeditionHunt.compass(dx, dz) + "."; }

        /** How far into the bank a place is; 0 outside it. */
        private boolean in(ExpeditionRun run, double x, double z) {
            double wide = ExpeditionLayout.WIDE * AtlasExpedition.SPACING + 30, deep = ExpeditionLayout.DEEP * AtlasExpedition.SPACING + 60;
            double length = dx != 0 ? wide * 2 : deep, along = dx != 0 ? x * dx + wide : dz < 0 ? 30 - z : z + deep - 30;
            double front = (run.ticks % CROSSES) / (double) CROSSES * (length + DEEP);
            return along <= front && along >= front - DEEP;
        }

        @Override public void tick(ExpeditionRun run, ServerLevel level, ServerPlayer player) {
            if (run.ticks % 20 == 0) for (var wild : run.about())
                if (wild.role == Role.WILD && !wild.raised && in(run, wild.at.x - run.camp.getX(), wild.at.z - run.camp.getZ())) run.raise(wild);
            if (player == null) return;
            boolean in = in(run, player.getX() - run.camp.getX(), player.getZ() - run.camp.getZ()) && !run.isle.camp();
            if (run.ticks % 5 == 0) {
                run.sight(this, in ? 32 : 400);
                if (in) weather(level, player, ParticleTypes.WARPED_SPORE, 60, 0);
                if (in) weather(level, player, ParticleTypes.SNEEZE, 12, 6);
            }
            if (run.busy(player)) return;                                              // a fight is no time to choke
            breath = in ? breath - 1 : Math.min(BREATH, breath + 3);
            if (in && run.ticks % 10 == 0) run.hint("Breath  " + ExpeditionSites.bar(breath, BREATH));
            if (breath > 0) return;
            breath = BREATH;
            run.say("You ran out of breath, and wake at camp.", ChatFormatting.RED);
            run.rides.step(level, player, run.camp.getBottomCenter().add(0, 1, 0));
        }
    }

    /** Each region higher is darker and rarer. */
    private static final class Nightfall extends Living {
        private static final double[] SIGHT = {400, 64, 28};

        Nightfall() { super("It darkens as you climb: each layer's wilds are a tier rarer, and you see less far."); }

        @Override public void rules(ExpeditionRun run) {
            run.regionTier[1] = 1;
            run.regionTier[2] = 2;
        }

        @Override public void tick(ExpeditionRun run, ServerLevel level, ServerPlayer player) {
            if (run.ticks % 10 != 0) return;
            int here = run.isle.region();
            run.sight(this, SIGHT[here]);
            if (here > 0 && player != null) weather(level, player, ParticleTypes.SQUID_INK, here * 8, 11);
        }
    }

    /** The regions go dark one by one, the one the prize is in last. */
    private static final class LightsOut extends Living {
        private static final int EACH = 4800;
        private final List<Integer> order = new ArrayList<>();
        private int out;

        LightsOut() { super("Every four minutes a region's lights go out. Its wilds are rarer in the dark and harder to find. The prize is in the last light."); }

        @Override public void settled(ExpeditionRun run) {
            for (int i = 0; i < 3; i++) if (i != run.quest.prize.isle.region()) order.add(i);
        }

        @Override public void tick(ExpeditionRun run, ServerLevel level, ServerPlayer player) {
            if (out < order.size() && run.ticks >= EACH * (out + 1)) {
                int region = order.get(out++);
                run.about().stream().filter(w -> w.isle.region() == region && w.role == Role.WILD).forEach(run::raise);
                run.say("The lights go out over " + run.plan.map().regions().get(region).name() + ".", ChatFormatting.YELLOW);
                run.sound(SoundEvents.BEACON_DEACTIVATE, 0.7f);
            }
            if (run.ticks % 10 != 0) return;
            boolean dark = order.subList(0, out).contains(run.isle.region());
            run.sight(this, dark ? 28 : 400);
            if (dark && player != null) weather(level, player, ParticleTypes.SQUID_INK, 14, 11);
        }
    }

    // ------------------------------------------------------------------------------------------------------------------ who lives where

    /** Two vats to a floor, and one choice: which habitat its wilds are of. */
    private static final class Vats extends Living {
        private final Set<Integer> chosen = new HashSet<>();

        Vats() { super("Each floor has two vats (small rings). Stand at one to choose which wilds fill that floor; the choice is made once."); }

        @Override public void begin(ExpeditionRun run) {
            for (int region = 0; region < 3; region++) {
                int here = region;
                var others = new ArrayList<>(List.of(Habitat.SWIFT, Habitat.BULWARK, Habitat.STRIKER, Habitat.SAGE, Habitat.HYBRID));
                others.remove(run.homes[region]);
                Collections.shuffle(others, run.random);
                for (int i = 0; i < 2; i++) {
                    var home = others.get(i);
                    var place = run.places.one(false, isle -> isle.region() == here);
                    if (place == null) continue;
                    run.sites.at(place, ExpeditionMarks.VIOLET, b(Blocks.CUT_COPPER), () -> fill(run, here, home)).dwell(60, "Fill this floor with " + home.label + " wilds").when(() -> !chosen.contains(here));
                }
            }
        }

        private void fill(ExpeditionRun run, int region, Habitat home) {
            var player = run.player();
            if (player == null) return;
            chosen.add(region);
            run.homes[region] = home;
            int changed = 0;
            for (var wild : run.about()) {
                if (wild.isle.region() != region || wild.role != Role.WILD || run.quest.wants(run, wild) || !run.dismiss(player.serverLevel(), wild, false)) continue;
                var next = run.make(run.draw(region).species(), wild.level, Role.WILD, wild.tier, null);
                next.at = wild.at;
                next.isle = wild.isle;
                next.raised = wild.raised;
                run.waiting.add(next);
                changed++;
            }
            run.found(player.position(), "The gas spreads. " + changed + " wilds of " + run.plan.map().regions().get(region).name() + " give way to " + home.label + " ones. " + home.line + ".");
            run.sound(SoundEvents.BREWING_STAND_BREW, 0.7f);
        }
    }

    /** A cloud of six that never settles. */
    private static final class Swarm extends Living {
        private static final int STAYS = 800;
        private final List<Wild> swarm = new ArrayList<>();
        private Placed on;

        Swarm() { super("A swarm of six (violet beam) crosses the map, an isle every 40 seconds. Its wilds are a tier rarer."); }

        @Override public void begin(ExpeditionRun run) {
            var open = run.places.open();
            on = open.get(run.random.nextInt(open.size()));
            for (int i = 0; i < 6; i++) {
                var wild = run.add(run.places.stop(on), run.habitats.prize(run.homes[2], run.random), Role.HERD);
                run.raise(wild);
                swarm.add(wild);
            }
            run.reserved += 6;
        }

        @Override public void gone(ExpeditionRun run, Wild wild, How how) { swarm.remove(wild); }

        @Override public void tick(ExpeditionRun run, ServerLevel level, ServerPlayer player) {
            if (swarm.isEmpty() || run.ticks % STAYS != 0) return;
            var beside = run.places.beside(on);
            if (beside.isEmpty()) return;
            on = beside.get(run.random.nextInt(beside.size()));
            for (var wild : swarm) run.move(level, wild, run.places.stop(on));
            run.hint("The swarm moves on to " + on.name());
        }

        @Override public void marks(ExpeditionRun run, ServerLevel level, ServerPlayer player, boolean calm) {
            if (swarm.isEmpty()) return;
            var at = swarm.get(0).at;
            if (at.distanceTo(player.position()) <= run.sight()) ExpeditionMarks.beam(level, player, at, ExpeditionMarks.VIOLET, run.ticks, calm);
        }
    }

    /** Five places to dig, each holding one old species: rarer in the deeper layers. */
    private static final class DigSites extends Living {
        DigSites() { super("Five dig sites (small rings) each hide an old species. The deeper the layer, the rarer."); }

        @Override public void begin(ExpeditionRun run) {
            for (int i = 0; i < 5; i++) {
                int region = i % 3;
                var place = run.places.one(false, isle -> isle.region() == region);
                if (place == null) continue;
                run.reserved++;
                run.sites.at(place, ExpeditionMarks.WHITE, b(Blocks.GRAVEL), () -> {
                    var wild = run.add(place, run.habitats.prize(region == 0 ? Habitat.LONE : Habitat.ELDER, run.random), Role.CUB);
                    wild.tier = Math.min(wild.tier + region, com.ascensionlib.battle.ProfileZones.MAX_TIER);
                    run.found(place.at(run.camp), "You uncover a " + wild.name() + ".");
                }).dwell(80, "Digging");
            }
        }
    }

    /** Three boards, each asking for one species that is somewhere on the map. */
    private static final class Bounties extends Living {
        private final Map<Integer, Wild> asked = new HashMap<>();
        private int paid, boards;

        Bounties() { super("Three boards (small rings) each post a bounty on one wild. Each you fill makes three wilds rarer, and all three earn a catch."); }

        @Override public void begin(ExpeditionRun run) {
            for (var place : run.places.spread(3, true, isle -> true)) {
                int board = boards++;
                run.sites.at(place, ExpeditionMarks.GOLD, b(Blocks.STRIPPED_OAK_WOOD), () -> post(run, board)).dwell(20, "Reading the board");
            }
        }

        private void post(ExpeditionRun run, int board) {
            var open = run.about().stream().filter(w -> w.role == Role.WILD && !asked.containsValue(w) && !run.layout().secret(w.isle.cell())).toList();
            if (open.isEmpty()) { pay(run); return; }
            var wild = open.get(run.random.nextInt(open.size()));
            asked.put(board, wild);
            run.say("Bounty: the " + wild.name() + " on " + wild.isle.name() + ", caught or beaten.", ChatFormatting.LIGHT_PURPLE);
        }

        private void pay(ExpeditionRun run) {
            paid++;
            var others = new ArrayList<>(run.about().stream().filter(w -> w.role == Role.WILD && !w.raised).toList());
            Collections.shuffle(others, run.random);
            others.stream().limit(3).forEach(run::raise);
            run.say("Bounty " + paid + " of " + boards + " filled. Three wilds are rarer for it.", ChatFormatting.LIGHT_PURPLE);
            if (paid == boards) run.bonusCatch("Every bounty is filled.");
        }

        @Override public void gone(ExpeditionRun run, Wild wild, How how) {
            for (var each : asked.entrySet()) {
                if (each.getValue() != wild) continue;
                asked.remove(each.getKey());
                if (how.won()) pay(run);
                else post(run, each.getKey());                                          // it ran, so the board asks for another
                return;
            }
        }

        @Override public void marks(ExpeditionRun run, ServerLevel level, ServerPlayer player, boolean calm) {
            for (var wild : asked.values()) {
                var at = run.position(level, wild);
                if (at.distanceTo(player.position()) <= Math.min(80, run.sight())) ExpeditionMarks.ring(level, player, at, ExpeditionMarks.GOLD, run.ticks, 8, 1.4);
            }
        }
    }

    /** Four benches on the long road: the party is healed and every wild's patience begins again. */
    private static final class RestStops extends Living {
        RestStops() { super("Four rest stops (small rings) heal your party, once each, and wilds you have tired start afresh. Wilds here travel in threes."); }

        @Override public void rules(ExpeditionRun run) { run.herd = 3; }

        @Override public void begin(ExpeditionRun run) {
            for (var place : run.places.spread(4, false, isle -> true))
                run.sites.at(place, ExpeditionMarks.PINK, b(Blocks.PINK_WOOL), () -> {
                    var player = run.player();
                    if (player == null) return;
                    Cobblemon.INSTANCE.getStorage().getParty(player).heal();
                    run.out.values().forEach(wild -> wild.turns.clear());
                    run.found(place.at(run.camp), "You rest a moment. Your party is healed.");
                }).dwell(60, "Resting");
        }
    }

    // ------------------------------------------------------------------------------------------------------------------ told and seen

    /** Every two minutes a ribbon leans toward the prize for ten seconds. */
    private static final class Aurora extends Living {
        private static final int ROUND = 2400, SHOWS = 200;

        Aurora() { super("Every two minutes the aurora peaks for ten seconds and leans toward what you are looking for."); }

        @Override public void tick(ExpeditionRun run, ServerLevel level, ServerPlayer player) {
            if (run.ticks % ROUND == ROUND - SHOWS) {
                run.hint("The aurora peaks. Look up");
                run.sound(SoundEvents.BEACON_AMBIENT, 1.8f);
            }
        }

        @Override public void marks(ExpeditionRun run, ServerLevel level, ServerPlayer player, boolean calm) {
            if (run.ticks % ROUND < ROUND - SHOWS || run.ticks % 8 != 0 || run.outcome != HuntPanel.Outcome.HUNTING) return;
            var from = player.position().add(0, 22, 0);
            var goal = run.quest.goal(run, player.position());
            ExpeditionMarks.ribbon(level, player, from, new Vec3(goal.x, from.y, goal.z), 60, List.of(ExpeditionMarks.GREEN, ExpeditionMarks.TEAL, ExpeditionMarks.VIOLET));
        }
    }

    /** Ways already walked glow at both ends. */
    private static final class GlowTrail extends Living {
        private final Set<Bridge> walked = new HashSet<>();

        GlowTrail() { super("The galleries all look alike. A green glow marks the head of every bridge you have already crossed."); }

        @Override public void tick(ExpeditionRun run, ServerLevel level, ServerPlayer player) {
            if (player == null || run.ticks % 10 != 0) return;
            var on = run.spans.under(player);
            if (on != null) walked.add(on.link);
        }

        @Override public void marks(ExpeditionRun run, ServerLevel level, ServerPlayer player, boolean calm) {
            if (run.ticks % 8 != 0) return;
            for (var link : walked)
                if (link.touches(run.isle.cell())) ExpeditionMarks.ring(level, player, run.spans.pad(link, run.isle.cell()), ExpeditionMarks.GREEN, run.ticks, 10, 1.3);
        }
    }

    /** The owner is light here, and only here: the change lasts no longer than the run and is never saved. */
    private static final class LowGravity extends Living {
        LowGravity() { super("You weigh next to nothing here: long jumps, slow falls."); }

        @Override public void tick(ExpeditionRun run, ServerLevel level, ServerPlayer player) { if (player != null && run.ticks % 20 == 1) lighten(player); }

        @Override public void end(ExpeditionRun run, ServerPlayer player) { if (player != null) ground(player); }
    }

    private static final ResourceLocation LIGHT = AtlasIsland.id("atlas_low_gravity");

    private static void lighten(ServerPlayer player) {
        player.getAttribute(Attributes.GRAVITY).addOrUpdateTransientModifier(new AttributeModifier(LIGHT, -0.65, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        player.getAttribute(Attributes.JUMP_STRENGTH).addOrUpdateTransientModifier(new AttributeModifier(LIGHT, 0.12, AttributeModifier.Operation.ADD_VALUE));
    }

    private static final ResourceLocation BRISK = AtlasIsland.id("atlas_bridge_speed");

    /** Quicker over the bridges, which are long and have nothing on them. */
    static void brisk(ServerPlayer player, boolean on) {
        var speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (on == speed.hasModifier(BRISK)) return;
        if (on) speed.addTransientModifier(new AttributeModifier(BRISK, 0.4, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        else speed.removeModifier(BRISK);
    }

    /** Back to their usual weight and pace: at the end of a run, and whenever someone arrives in a world. */
    static void ground(ServerPlayer player) {
        player.getAttribute(Attributes.GRAVITY).removeModifier(LIGHT);
        player.getAttribute(Attributes.JUMP_STRENGTH).removeModifier(LIGHT);
        brisk(player, false);
    }

    /** Leave it shut, or wake what sleeps on it for a catch more. */
    private static final class GreedVault extends Living {
        private Wild keeper;

        GreedVault() { super("A vault stands on one isle (gold ring). Open it and its keeper wakes: level 100, and an extra catch if you win."); }

        @Override public void begin(ExpeditionRun run) {
            var place = run.places.one(true, isle -> run.places.far(isle) >= 2);
            if (place == null) return;
            run.sites.at(place, ExpeditionMarks.GOLD, b(Blocks.GOLD_BLOCK), () -> {
                var beside = run.places.stop(place.isle());
                keeper = run.add(beside, run.habitats.prize(Habitat.ELDER, run.random).species(), Role.GUARDIAN, 100, com.cobbleascend.domain.Rarity.EPIC);
                keeper.glows = true;
                run.raise(keeper);
                run.found(place.at(run.camp), "The vault opens, and its keeper, " + keeper.name() + ", wakes.");
                run.sound(SoundEvents.ENDER_DRAGON_GROWL, 0.7f);
            }).dwell(80, "Opening the vault");
        }

        @Override public void gone(ExpeditionRun run, Wild wild, How how) { if (wild == keeper && how.won()) run.bonusCatch("The hoard is yours."); }
    }

    /** A course from one isle to another, against the clock; a good time is worth a step of the contract. */
    private static final class ParTime extends Living {
        private Place start, finish;
        private int since, par;
        private boolean won;

        ParTime() { super("One course is marked out (white ring to green beam). Run it under par, as often as you like, and a step of your contract is done."); }

        @Override public void begin(ExpeditionRun run) {
            start = run.places.one(false, isle -> run.places.far(isle) <= 3);
            if (start == null) return;
            var far = ExpeditionLayout.distances(start.isle().cell(), run.layout().bridges());
            finish = run.places.one(false, isle -> far.getOrDefault(isle.cell(), 0) >= 3 && far.get(isle.cell()) <= 4);
            if (finish == null) return;
            par = far.get(finish.isle().cell()) * 240 + 100;                             // twelve seconds a bridge and its isle, and five to turn round in
            run.sites.at(start, ExpeditionMarks.WHITE, b(Blocks.WHITE_CONCRETE), () -> {
                since = run.ticks;
                run.say("Go! " + ExpeditionRun.capital(finish.name()) + ", in " + par / 20 + " seconds.", ChatFormatting.YELLOW);
                run.sound(SoundEvents.NOTE_BLOCK_BELL.value(), 1.4f);
            }).dwell(40, "On your marks").stays().when(() -> !won);
            run.sites.at(finish, ExpeditionMarks.GREEN, b(Blocks.LIME_CONCRETE), () -> {
                won = true;
                run.found(finish.at(run.camp), "Course run in " + (run.ticks - since) / 20 + " seconds, under par.");
                run.quest.skip(run);
            }).beam().when(() -> since > 0);
        }

        @Override public void tick(ExpeditionRun run, ServerLevel level, ServerPlayer player) {
            if (since == 0 || won) return;
            int left = par - (run.ticks - since);
            if (left > 0) { if (run.ticks % 10 == 0) run.hint("Par in " + (left / 20 + 1) + " s"); return; }
            since = 0;
            run.say("Over par. The course is still there to try again.", ChatFormatting.RED);
        }
    }
}
