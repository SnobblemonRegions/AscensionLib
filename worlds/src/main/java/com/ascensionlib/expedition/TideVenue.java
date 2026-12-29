package com.ascensionlib.expedition;

import com.ascensionlib.expedition.ExpeditionRecords.Visit;
import com.ascensionlib.expedition.Expeditions.Site;
import com.ascensionlib.expedition.Expeditions.Thing;
import com.ascensionlib.expedition.Props.Shape;
import com.ascensionlib.laboratory.GarrisonRuntime;
import com.cobbleascend.domain.v1.Expedition;
import com.cobbleascend.domain.v1.Garrison.Marker;
import com.cobbleascend.domain.v1.Garrison.Rank;
import com.cobbleascend.domain.v1.Tidelight;
import com.cobbleascend.domain.v1.Tidelight.Beam;
import com.cobbleascend.domain.v1.Tidelight.End;
import com.cobbleascend.domain.v1.Tidelight.Line;
import com.cobbleascend.domain.v1.Tidelight.Mate;
import com.cobbleascend.domain.v1.Tidelight.Mirrors;
import com.cobbleascend.domain.v1.Tidelight.Spot;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The Tidelight: three stolen lenses, a great lamp, and four mirrors that carry its light through a drowned hall to a pearl. */
final class TideVenue extends Venue {
    private static final String KEEPER = "cora", FOLK = "folk_", ASKED = "asked_cora", RULES = "rules", LAMP = "lamp", MIRROR = "mirror_", LIT = "lit:";
    // the plan, from the hall's middle on its floor (tools/expeditions/tidelight.py)
    private static final int RULES_X = 5, RULES_Z = 21, BEAM = 6, TOWER = 46, PRISM = 20, LIGHT = 79, SEA = 23, SHELL = -14, SHELL_WIDE = 9, SHELL_HIGH = 12;
    /** The light levels that mark the two halves of the shut shell's lid, and the lamp's real glass, which is dark. */
    private static final int PINK = 9, PALE = 10, LAMP_WIDE = 6;
    /** Ticks between two moves of the lighthouse's beam, how far it moves, and how far it reaches. */
    private static final int SWEEP = 20, DEGREES = 18, REACH = 80;

    private static final class Sight {
        final Props props = new Props();
        Map<String, Shape> hall = Map.of();
        BlockPos middle;
    }

    private final Map<UUID, Sight> sights = new HashMap<>();

    TideVenue() {
        super(Tidelight.EXPEDITION, List.of(
                new Person(1, "", new Marker(Rank.GRUNT, false), "", "Wrecker", "tide_grunt", "tide_wrecker", false, false),
                new Person(5, "", new Marker(Rank.GRUNT, true), "", "Wrecker", "tide_grunt", "tide_wrecker", false, false),
                mate(2, Mate.GANNET, "tide_gannet", Direction.NORTH), mate(4, Mate.HOLLIS, "tide_hollis", Direction.NORTH), mate(6, Mate.DREDGE, "tide_dredge", Direction.SOUTH),
                new Person(3, Expedition.LEAD, new Marker(Rank.HEAD, false), "", "Captain Morwen", "tide_head", "tide_morwen", false, false).looking(Direction.SOUTH),
                new Person(7, KEEPER, new Marker(Rank.GRUNT, false), "Cora", "Cora", "tide_folk", "tide_cora", true, false).looking(Direction.NORTH)));
    }

    private static Person mate(int level, Mate who, String skin, Direction look) {
        return new Person(level, who.post(), new Marker(Rank.LIEUTENANT, false), "", who.title(), skin, skin, false, false).looking(look);
    }

    @Override
    public String shout(Person person, int pick) {
        return switch (person.post()) {
            case "gannet" -> new String[] {"Private jetty! The toll is one battle, payable now!", "Nobody goes up to that lamp. Nobody without feathers!"}[pick];
            case "hollis" -> new String[] {"Wipe your feet! This is my house now!", "I just got this bed warm. You will regret waking me!"}[pick];
            case "dredge" -> new String[] {"All those stairs for nothing! The lens stays in my pocket!", "Mind the railing. It is a long way down to my anchor!"}[pick];
            case Expedition.LEAD -> new String[] {"You woke her. Good. Now I only have to take the pearl from you!", "Ten ships I led onto these rocks for that pearl. You will not be in my way!"}[pick];
            default -> new String[] {"Stranger on the rocks! All hands!", "Dark nights are good business. Do not spoil them!"}[pick];
        };
    }

    @Override public String waits(Person person) { return "The shell is shut, and it will not open for me. If you want to try the mirrors, go ahead. I will be right here when it opens."; }
    @Override public String tooEarly(Person person) { return "You can fight! But the shell is still shut, and I am not leaving without the pearl. Carry the light to it, and we settle this."; }

    @Override
    public String yields(Person person) {
        return switch (person.post()) {
            case "gannet" -> "Plucked! Take your lens. It is too shiny for me anyway.";
            case "hollis" -> "Fine, fine! The lens was under the pillow. Can I keep the slippers?";
            case "dredge" -> "Sunk. Here is the lens. You can put them back in right there, at the lamp.";
            default -> "So the light wins after all. The pearl's chest is yours. Strange, I had forgotten how beautiful it is down here.";
        };
    }

    // ------------------------------------------------------------------ where a player is
    private boolean done(Visit visit, String step) { return expedition().finished(expedition().step(step), visit.progress); }

    private static Mirrors mirrors(String site, UUID player, Visit visit) { return Mirrors.load(visit.dials, Tidelight.start(site, player)); }

    /** What is saved of the mirrors, and how many of them the light goes through, for the tracker. */
    private static List<String> save(Mirrors mirrors, Beam beam) {
        var out = new ArrayList<>(mirrors.save());
        out.add(LIT + beam.through().size());
        return out;
    }

    @Override
    String tracker(Visit visit) {
        var step = expedition().current(visit.progress).map(Expedition.Step::id).orElse("");
        var left = Mate.left(visit.beaten);
        if (step.equals(Tidelight.LENSES) && !left.isEmpty())
            return "Get the lens from " + left.getFirst().title() + ", " + left.getFirst().where() + " " + (Mate.values().length - left.size()) + "/" + Mate.values().length;
        if (step.equals(Tidelight.PEARL))
            for (var line : visit.dials) if (line.startsWith(LIT)) {
                var through = line.substring(LIT.length());
                return super.tracker(visit) + (through.equals("4") ? ": turn the last mirror to it" : ": through " + through + " of " + Spot.MIRRORS.size() + " mirrors");
            }
        return super.tracker(visit);
    }

    @Override
    Optional<String[]> mark(String thing) {
        if (thing.equals(LAMP)) return Optional.of(new String[] {Tidelight.LAMP, Expedition.DONE});
        return thing.startsWith(MIRROR) ? Optional.of(new String[] {Tidelight.PEARL, Expedition.DONE}) : Optional.empty();
    }

    @Override
    boolean wants(Visit visit, Thing thing) {
        if (thing.id().equals(FOLK + KEEPER)) return visit.progress.marks().isEmpty() && !visit.notes.contains(ASKED);
        return super.wants(visit, thing);
    }

    // ------------------------------------------------------------------ doing things
    @Override
    void use(ServerPlayer player, ServerLevel level, BlockPos pos, Site site, Visit visit, Thing thing) {
        var id = thing.id();
        if (id.equals(FOLK + KEEPER)) talk(player, level, site, visit);
        else if (id.equals(RULES)) rules(player, site, visit);
        else if (id.equals(LAMP)) light(player, level, pos, site, visit);
        else if (id.startsWith(MIRROR)) Spot.of(id.substring(MIRROR.length())).ifPresent(mirror -> turn(player, level, pos, site, visit, mirror));
    }

    private void talk(ServerPlayer player, ServerLevel level, Site site, Visit visit) {
        GarrisonRuntime.ensurePost(level, site.key(), KEEPER);
        GarrisonRuntime.turnTo(site.key(), KEEPER, player);
        var left = Mate.left(visit.beaten);
        if (visit.notes.add(ASKED)) {
            ExpeditionRecords.get(player.server).setDirty();
            speak(player, "At last, somebody who is not a wrecker! I am Cora, and I keep this light. Or I did, until they took the lenses out of my lamp.");
            aside(player, "Three mates have one lens each: " + left.stream().map(who -> who.title() + ", " + who.where()).collect(Collectors.joining("; ")) + ".");
            aside(player, "The lamp is not only for ships. Under us, on the sea bed, a pearl sleeps in its shell. Bring it the light, and it wakes.");
        } else if (expedition().complete(visit.progress)) speak(player, "Look at her turn! Every ship for miles can see us again. Thank you.");
        else if (visit.beaten.contains(Expedition.LEAD)) speak(player, "Morwen gave up? Then go back down. The pearl's chest lies in the open shell.");
        else if (done(visit, Tidelight.PEARL)) speak(player, "The whole sea is glowing! But Captain Morwen is still down there, in front of the shell. Rest your team, then send them packing.");
        else if (done(visit, Tidelight.LAMP)) {
            speak(player, "She shines! Now follow the light down: into the tower, and take the stair that goes below. The hall is at the end of the tunnel.");
            aside(player, "Turn the mirrors so that the light goes through all four and then to the pearl. It cannot pass the black sails.");
        } else if (left.isEmpty()) speak(player, "You have all three lenses! Take them up to the lamp, at the very top of the tower.");
        else speak(player, "You still need a lens from " + left.stream().map(who -> who.title() + ", " + who.where()).collect(Collectors.joining("; and from ")) + ".");
        for (var who : left) GarrisonRuntime.ensurePost(level, site.key(), who.post());
        ExpeditionRuntime.sound(player, SoundEvents.NOTE_BLOCK_BELL.value(), 0.7f, 0.8f);
    }

    private static void speak(ServerPlayer player, String text) {
        player.sendSystemMessage(Component.literal("[Cora] ").withStyle(ChatFormatting.AQUA).append(Component.literal(text).withStyle(ChatFormatting.WHITE)));
    }

    private static void aside(ServerPlayer player, String text) { player.sendSystemMessage(Component.literal(" " + text).withStyle(ChatFormatting.GRAY)); }

    private void rules(ServerPlayer player, Site site, Visit visit) {
        ExpeditionRuntime.say(player, site, "The keeper's notes: The pearl wakes only to light that has been through all four mirrors. Right-click a mirror's console to turn it to the next one.");
        if (done(visit, Tidelight.PEARL)) {
            aside(player, "The pearl is awake.");
            return;
        }
        aside(player, "Somebody has added: No light gets past our black sails! They hang between "
                + Tidelight.hall(site.key(), player.getUUID()).sails().stream().map(line -> "the " + line.one().title() + " and the " + line.other().title()).collect(Collectors.joining("; ")) + ".");
        if (!done(visit, Tidelight.LAMP)) aside(player, "No light comes down from the tower yet. The great lamp has to be lit first.");
        else aside(player, "The light comes in at the " + Tidelight.hall(site.key(), player.getUUID()).first().title() + ".");
    }

    private void light(ServerPlayer player, ServerLevel level, BlockPos pos, Site site, Visit visit) {
        if (done(visit, Tidelight.LAMP)) {
            ExpeditionRuntime.tell(player, "The great lamp is burning. Its light falls down the glass pipe to the hall on the sea bed.", ChatFormatting.GRAY);
            return;
        }
        var left = Mate.left(visit.beaten);
        if (!left.isEmpty()) {
            ExpeditionRuntime.refuse(player, "The lamp has no lenses. Still to get: " + left.stream().map(who -> who.title() + "'s, " + who.where()).collect(Collectors.joining("; ")) + ".");
            for (var who : left) GarrisonRuntime.ensurePost(level, site.key(), who.post());
            return;
        }
        var mirrors = mirrors(site.key(), player.getUUID(), visit);
        visit.dials = save(mirrors, Tidelight.shine(Tidelight.hall(site.key(), player.getUUID()), mirrors));
        ExpeditionRecords.get(player.server).setDirty();
        ExpeditionRuntime.say(player, site, "The lenses click into place, and the great lamp bursts into light! One beam sweeps out over the sea, and one falls down the glass pipe to the hall below.");
        ExpeditionRuntime.sound(player, SoundEvents.BEACON_ACTIVATE, 1.0f, 1.0f);
        level.sendParticles(player, ParticleTypes.END_ROD, true, pos.getX() + 0.5, pos.getY() + 4, pos.getZ() + 0.5, 60, 2.5, 2.5, 2.5, 0.08);
        ExpeditionRuntime.report(player, site, Tidelight.LAMP, Expedition.DONE);
        draw(player, level, site, visit);
    }

    private void turn(ServerPlayer player, ServerLevel level, BlockPos pos, Site site, Visit visit, Spot mirror) {
        if (done(visit, Tidelight.PEARL)) {
            if (!visit.beaten.contains(Expedition.LEAD)) GarrisonRuntime.ensurePost(level, site.key(), Expedition.LEAD);
            ExpeditionRuntime.tell(player, "The light has found its way. Leave the mirrors as they are.", ChatFormatting.GRAY);
            return;
        }
        if (!done(visit, Tidelight.LAMP)) {
            ExpeditionRuntime.refuse(player, "There is no light to turn. Light the great lamp at the top of the tower first.");
            return;
        }
        var hall = Tidelight.hall(site.key(), player.getUUID());
        var now = mirrors(site.key(), player.getUUID(), visit).turn(mirror);
        var beam = Tidelight.shine(hall, now);
        visit.dials = save(now, beam);
        ExpeditionRecords.get(player.server).setDirty();
        ExpeditionRuntime.moved(player);
        ExpeditionRuntime.sound(player, SoundEvents.AMETHYST_BLOCK_CHIME, 1.0f, 0.7f + 0.2f * beam.through().size());
        if (beam.end() == End.AWAKE) {
            ExpeditionRuntime.say(player, site, "The light runs from mirror to mirror and falls on the shell. Slowly it opens, and the pearl inside begins to shine!");
            ExpeditionRuntime.sound(player, SoundEvents.CONDUIT_ACTIVATE, 1.0f, 1.0f);
            middle(player, level, site).ifPresent(middle -> {
                var pearl = middle.point(0, BEAM, SHELL + 6);
                level.sendParticles(player, ParticleTypes.GLOW, true, pearl.x, pearl.y, pearl.z, 120, 3.5, 3, 2, 0.1);
            });
            ExpeditionRuntime.report(player, site, Tidelight.PEARL, Expedition.DONE);
        } else ExpeditionRuntime.tell(player, tell(mirror, now, beam), beam.through().contains(mirror) ? ChatFormatting.GOLD : ChatFormatting.WHITE);
        draw(player, level, site, visit);
    }

    /** Which way the mirror looks now, and what becomes of the light. */
    private static String tell(Spot mirror, Mirrors now, Beam beam) {
        return mirror.title() + " to the " + now.of(mirror).title() + ". " + switch (beam.end()) {
            case SAIL -> "The light stops at a black sail after " + count(beam) + ".";
            case ROUND -> "The light runs in a circle after " + count(beam) + ".";
            default -> "The light reaches the pearl after only " + count(beam) + ". It needs all four.";
        };
    }

    private static String count(Beam beam) { return beam.through().size() + (beam.through().size() == 1 ? " mirror" : " mirrors"); }

    @Override
    void beaten(ServerPlayer player, Site site, String post) {
        ExpeditionRuntime.report(player, site, Tidelight.LENSES, post);
        var left = Mate.left(ExpeditionRecords.get(player.server).visit(site.key(), player.getUUID()).beaten);
        if (!left.isEmpty()) ExpeditionRuntime.say(player, site, "A lens! Next: " + left.getFirst().title() + ", " + left.getFirst().where() + ".");
    }

    // ------------------------------------------------------------------ what only this player sees
    /** The middle of the hall's floor and which way the plan's south points: a structure may stand turned. */
    private record Middle(BlockPos at, Direction south) {
        BlockPos cell(int x, int y, int z) { return at.relative(south.getCounterClockWise(), x).relative(south, z).above(y); }

        /** The middle of the block at these plan coordinates; parts of a block count too. */
        Vec3 point(double x, double y, double z) {
            var east = south.getCounterClockWise();
            return at.getCenter().add(east.getStepX() * x + south.getStepX() * z, y, east.getStepZ() * x + south.getStepZ() * z);
        }

        Vec3 way(double x, double y, double z) { return point(x, y, z).subtract(at.getCenter()); }
    }

    private static Optional<Middle> middle(ServerPlayer player, ServerLevel level, Site site) {
        for (var fixture : ExpeditionRecords.get(player.server).fixtures(site.key()).values())
            if (fixture.table().endsWith("/" + RULES)) return front(level, fixture.pos()).map(south ->
                    new Middle(fixture.pos().below().relative(south.getOpposite(), RULES_Z).relative(south.getClockWise(), RULES_X), south));
        return Optional.empty();
    }

    /** Where a mirror hangs, or the pearl shines, on the plan. */
    private static Vec3 spot(Spot spot) {
        return switch (spot) {
            case CORAL -> new Vec3(-18, BEAM, 9);
            case AMBER -> new Vec3(18, BEAM, 9);
            case KELP -> new Vec3(-17, BEAM, -3);
            case TIDE -> new Vec3(17, BEAM, -3);
            case PEARL -> new Vec3(0, BEAM, SHELL);
        };
    }

    /** How far along a line its sail hangs: where it is furthest from every other line, or it would seem to block two. */
    private static double hangs(Line line) {
        if (line.other() == Spot.PEARL) return line.one() == Spot.CORAL || line.one() == Spot.AMBER ? 0.66 : 0.38;
        if (line.equals(new Line(Spot.CORAL, Spot.TIDE)) || line.equals(new Line(Spot.AMBER, Spot.KELP))) return 0.34;
        return line.equals(new Line(Spot.CORAL, Spot.KELP)) || line.equals(new Line(Spot.AMBER, Spot.TIDE)) ? 0.54 : 0.5;
    }

    private static Vec3 sail(Line line) { return spot(line.one()).lerp(spot(line.other()), hangs(line)); }

    private static Block paint(Spot mirror) {
        return switch (mirror) { case CORAL -> Blocks.PINK_CONCRETE; case AMBER -> Blocks.YELLOW_CONCRETE; case KELP -> Blocks.LIME_CONCRETE; default -> Blocks.LIGHT_BLUE_CONCRETE; };
    }

    private static Block tint(Spot mirror) {
        return switch (mirror) { case CORAL -> Blocks.PINK_STAINED_GLASS; case AMBER -> Blocks.YELLOW_STAINED_GLASS; case KELP -> Blocks.LIME_STAINED_GLASS; default -> Blocks.LIGHT_BLUE_STAINED_GLASS; };
    }

    /** Two points on the plan joined by light. */
    private static void ray(Map<String, Shape> out, Middle middle, String name, Vec3 from, Vec3 to, Block colour, float wide) {
        var one = middle.point(from.x, from.y, from.z);
        var other = middle.point(to.x, to.y, to.z);
        out.put(name, Shape.bar(Blocks.PEARLESCENT_FROGLIGHT, one, other, wide * 0.4f, 6));
        out.put(name + "_glow", Shape.bar(colour, one, other, wide, 6));
    }

    /** Everything that hangs in this player's hall: mirrors, sails and the light. */
    private static Map<String, Shape> hang(Middle middle, Tidelight.Hall hall, Mirrors mirrors, boolean lamp, boolean awake) {
        var out = new LinkedHashMap<String, Shape>();
        for (var mirror : Spot.MIRRORS) {
            var at = spot(mirror);
            var to = spot(mirrors.of(mirror)).subtract(at);
            var here = middle.point(at.x, at.y, at.z);
            var way = middle.way(to.x, 0, to.z);
            out.put(mirror.id() + "_rim", Shape.plate(Blocks.WAXED_CUT_COPPER, here, way, 2.7f, 2.7f, 0.3f, 0, 0, 8));
            out.put(mirror.id() + "_rim2", Shape.plate(Blocks.WAXED_CUT_COPPER, here, way, 2.7f, 2.7f, 0.28f, 45, 0, 8));
            out.put(mirror.id() + "_face", Shape.plate(Blocks.QUARTZ_BLOCK, here, way, 2.1f, 2.1f, 0.34f, 0, 0.04f, 8));
            out.put(mirror.id() + "_face2", Shape.plate(Blocks.QUARTZ_BLOCK, here, way, 2.1f, 2.1f, 0.33f, 45, 0.04f, 8));
            out.put(mirror.id() + "_eye", Shape.plate(paint(mirror), here, way, 0.8f, 0.8f, 0.4f, 45, 0.06f, 8));
        }
        for (var line : hall.sails()) {
            var at = sail(line);
            var along = spot(line.other()).subtract(spot(line.one()));
            var way = middle.way(along.x, 0, along.z);
            var name = "sail_" + line.one().id() + "_" + line.other().id();
            var here = middle.point(at.x, at.y, at.z);
            out.put(name, Shape.plate(Blocks.BLACK_WOOL, here, way, 3.0f, 3.4f, 0.12f, 0, 0, 0));
            out.put(name + "_band", Shape.plate(Blocks.GRAY_WOOL, here, way, 3.0f, 0.5f, 0.16f, 0, 0, 0));
            out.put(name + "_yard", Shape.plate(Blocks.STRIPPED_DARK_OAK_WOOD, here.add(0, 1.8, 0), way, 3.9f, 0.25f, 0.25f, 0, 0, 0));
            var side = new Vec3(way.z, 0, -way.x).normalize().scale(1.75);
            for (int s = -1; s <= 1; s += 2) out.put(name + "_pole" + s, Shape.bar(Blocks.STRIPPED_DARK_OAK_WOOD, here.add(side.scale(s)).add(0, 0.5 - BEAM, 0), here.add(side.scale(s)).add(0, 1.8, 0), 0.2f, 0));
        }
        var foot = new Vec3(0, BEAM, TOWER);
        var prism = new Vec3(0, BEAM, PRISM);
        for (var where : List.of(foot, prism)) {
            var here = middle.point(where.x, where.y, where.z);
            var name = where == foot ? "foot" : "prism";
            out.put(name, Shape.plate(Blocks.LIGHT_BLUE_STAINED_GLASS, here, new Vec3(1, 0, 1), 1.1f, 1.1f, 1.1f, 45, 0, 0));
            out.put(name + "_heart", Shape.plate(lamp ? Blocks.SEA_LANTERN : Blocks.QUARTZ_BLOCK, here, new Vec3(1, 0, 1), 0.6f, 0.6f, 0.6f, 45, 0, 0));
        }
        if (!lamp) return out;
        ray(out, middle, "fall", new Vec3(0, LIGHT, TOWER), foot, Blocks.WHITE_STAINED_GLASS, 0.8f);
        ray(out, middle, "pass", foot, prism, Blocks.WHITE_STAINED_GLASS, 0.6f);
        var beam = Tidelight.shine(hall, mirrors);
        ray(out, middle, "enter", prism, spot(hall.first()), Blocks.WHITE_STAINED_GLASS, 0.6f);
        for (int i = 0; i < beam.through().size(); i++) {
            var from = beam.through().get(i);
            boolean last = i + 1 == beam.through().size();
            var to = last ? beam.to() : beam.through().get(i + 1);
            var end = last && beam.end() == End.SAIL ? sail(new Line(from, to)) : to == Spot.PEARL && !awake ? lid(spot(from)) : spot(to);
            ray(out, middle, "ray_" + from.id(), spot(from), end, tint(from), 0.6f);
        }
        return out;
    }

    /** Where light from here meets the shut shell. */
    private static Vec3 lid(Vec3 from) {
        var pearl = spot(Spot.PEARL);
        for (double t = 0; t < 1; t += 0.01) {
            var at = from.lerp(pearl, t);
            if (Math.hypot(at.x / 7.4, (at.z - SHELL + 1) / 6.9) <= 0.92) return at;      // shell() in the generator, at the beam's height
        }
        return pearl;
    }

    @Override
    void draw(ServerPlayer player, ServerLevel level, Site site, Visit visit) {
        var found = middle(player, level, site);
        if (found.isEmpty()) return;
        var middle = found.get();
        boolean lamp = done(visit, Tidelight.LAMP), awake = done(visit, Tidelight.PEARL);
        var hall = Tidelight.hall(site.key(), player.getUUID());
        var sight = sights.computeIfAbsent(player.getUUID(), key -> new Sight());
        sight.middle = middle.at();
        sight.hall = hang(middle, hall, awake ? Tidelight.answer(site.key(), player.getUUID()) : mirrors(site.key(), player.getUUID(), visit), lamp, awake);
        show(player, level, sight, lamp);

        var seen = new LinkedHashMap<BlockPos, BlockState>();
        if (lamp) {
            var one = middle.cell(-LAMP_WIDE, LIGHT - LAMP_WIDE, TOWER - LAMP_WIDE);
            var two = middle.cell(LAMP_WIDE, LIGHT + LAMP_WIDE, TOWER + LAMP_WIDE);
            for (var cell : cells(level, min(one, two), max(one, two), state -> state.is(Blocks.QUARTZ_BRICKS) || state.is(Blocks.CHISELED_QUARTZ_BLOCK)))
                seen.put(cell, (level.getBlockState(cell).is(Blocks.QUARTZ_BRICKS) ? Blocks.PEARLESCENT_FROGLIGHT : Blocks.OCHRE_FROGLIGHT).defaultBlockState());
        }
        shell(player, level, middle, awake, seen);
        send(player, seen);
    }

    /** The shell is really open, and whoever has not woken the pearl is shown its lid: their own game does not walk through it. */
    private static void shell(ServerPlayer player, ServerLevel level, Middle middle, boolean open, Map<BlockPos, BlockState> seen) {
        var one = middle.cell(-SHELL_WIDE, 1, SHELL - 3);
        var two = middle.cell(SHELL_WIDE, SHELL_HIGH, SHELL + 8);
        var body = player.getBoundingBox().inflate(0.5);
        var lid = new LinkedHashMap<BlockPos, BlockState>();
        for (int half : new int[] {PINK, PALE}) for (var cell : lights(level, min(one, two), max(one, two), half)) lid.put(cell, (half == PINK ? Blocks.PINK_CONCRETE : Blocks.WHITE_CONCRETE).defaultBlockState());
        if (!open && lid.keySet().stream().anyMatch(cell -> body.intersects(new AABB(cell)))) return;       // never inside somebody
        lid.forEach((cell, state) -> seen.put(cell, open ? level.getBlockState(cell) : state));
    }

    private static BlockPos min(BlockPos one, BlockPos two) { return BlockPos.min(one, two); }

    private static BlockPos max(BlockPos one, BlockPos two) { return BlockPos.max(one, two); }

    /** The hall, and over the water the two arms of the lighthouse's own light. */
    private static void show(ServerPlayer player, ServerLevel level, Sight sight, boolean lamp) {
        var all = new LinkedHashMap<>(sight.hall);
        if (lamp && player.getY() > sight.middle.getY() + SEA) {
            double angle = Math.toRadians(level.getGameTime() / SWEEP * DEGREES % 360);
            for (int arm = 0; arm < 2; arm++) {
                var way = new Vec3(Math.cos(angle + arm * Math.PI), -0.06, Math.sin(angle + arm * Math.PI));
                var from = sight.hall.get("fall").at();
                all.put("arm" + arm, Shape.bar(Blocks.PEARLESCENT_FROGLIGHT, from, from.add(way.scale(REACH)), 0.35f, SWEEP));
                all.put("arm" + arm + "_glow", Shape.bar(Blocks.WHITE_STAINED_GLASS, from, from.add(way.scale(REACH)), 1.3f, SWEEP));
            }
        }
        sight.props.show(player, all);
    }

    @Override
    void tick(ServerPlayer player, ServerLevel level, Site site, Visit visit) {
        var sight = sights.get(player.getUUID());
        if (sight != null && sight.middle != null) show(player, level, sight, sight.hall.containsKey("fall"));
    }

    @Override
    void left(UUID player) {
        var sight = sights.remove(player);
        if (sight != null) sight.props.clear();
    }

    @Override
    List<String> answer(String site, UUID player) {
        var out = new ArrayList<>(Tidelight.answer(site, player).save());
        out.add("first " + Tidelight.hall(site, player).first().id());
        return out;
    }
}
