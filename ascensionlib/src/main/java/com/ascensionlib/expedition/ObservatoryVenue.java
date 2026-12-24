package com.ascensionlib.expedition;

import com.ascensionlib.expedition.ExpeditionRecords.Visit;
import com.ascensionlib.expedition.Expeditions.Site;
import com.ascensionlib.expedition.Expeditions.Thing;
import com.ascensionlib.laboratory.GarrisonRuntime;
import com.cobbleascend.domain.v1.Expedition;
import com.cobbleascend.domain.v1.Garrison.Marker;
import com.cobbleascend.domain.v1.Garrison.Rank;
import com.cobbleascend.domain.v1.StarfallObservatory;
import com.cobbleascend.domain.v1.StarfallObservatory.Astronomer;
import com.cobbleascend.domain.v1.StarfallObservatory.Chart;
import com.cobbleascend.domain.v1.StarfallObservatory.House;
import com.cobbleascend.domain.v1.StarfallObservatory.Planet;
import com.cobbleascend.domain.v1.StarfallObservatory.Sky;
import java.util.ArrayList;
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
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** The Starfall Observatory: Tycho by the road, an astronomer at each of three pylons, a little orrery to set by three star charts, and Head Astronomer Altair under the dome. */
final class ObservatoryVenue extends Venue {
    private static final String STUDENT = "student", FOLK = "folk_", CHART = "chart_", GEAR = "gear_", ASKED = "asked_student";
    /** The middle of the orrery is this far before the middle gear, at its height (tools/expeditions/starfall_observatory.py). */
    private static final int MIDDLE = 14;
    /** How far the constellations' wall, the sun and the great orbits reach from there. */
    private static final int WALL = 20, WALL_FROM = 17, SUN = 6, SUN_UP = 24, ORBIT = 56, ORBIT_DOWN = 12, ORBIT_UP = 46;
    /** Bundles hold at most 4096 packets. */
    private static final int BUNDLE = 4000;

    ObservatoryVenue() {
        super(StarfallObservatory.EXPEDITION, List.of(
                new Person(1, "", new Marker(Rank.GRUNT, false), "", "Stargazer", "observatory_grunt", "observatory_stargazer", false, false),
                new Person(5, "", new Marker(Rank.GRUNT, true), "", "Stargazer", "observatory_grunt", "observatory_stargazer", false, false),
                // each looks along the ring road to where the tracker sends the players from: the entrance, Lyra, Castor
                astronomer(2, Astronomer.EAST, "observatory_lyra", Direction.NORTH), astronomer(4, Astronomer.SOUTH, "observatory_castor", Direction.EAST),
                astronomer(6, Astronomer.WEST, "observatory_mira", Direction.SOUTH),
                new Person(3, Expedition.LEAD, new Marker(Rank.HEAD, false), "", "Head Astronomer Altair", "observatory_head", "observatory_altair", false, false).looking(Direction.NORTH),
                new Person(7, STUDENT, new Marker(Rank.GRUNT, false), "Tycho", "Tycho", "observatory_folk", "observatory_tycho", true, false)));
    }

    private static Person astronomer(int level, Astronomer who, String skin, Direction look) {
        return new Person(level, who.post(), new Marker(Rank.LIEUTENANT, false), "", who.title(), skin, skin, false, false).looking(look);
    }

    @Override
    public String shout(Person person, int pick) {
        return switch (person.post()) {
            case "east" -> new String[] {"You want my pylon lit? Then shine for me!", "The stars said somebody would come. They did not say you would win!"}[pick];
            case "south" -> new String[] {"I have predicted this battle. You lose in chapter three.", "Mind over meteor! Show me what you think with!"}[pick];
            case "west" -> new String[] {"Power needs a source. Let us see how much of it you have!", "Do not touch the coils. Touch your Poke Balls!"}[pick];
            case Expedition.LEAD -> new String[] {"You woke the sun! Now show me that it was no accident.", "Every planet in its place, and you before me. Just as I calculated!"}[pick];
            default -> new String[] {"Shh, we are observing. All right, now we are battling!", "Visitors? At this hour? It is always this hour here!"}[pick];
        };
    }

    @Override public String waits(Person person) { return "I have no time for battles while my sun is dark. Set the planets as the star charts show, and then I will gladly face you."; }
    @Override public String tooEarly(Person person) { return "Well fought. But look up: the sun is still dark. Set the planets, and then we battle for real."; }

    @Override
    public String yields(Person person) {
        return switch (person.post()) {
            case "east" -> "Bright as a nova! My pylon is yours. See it glow?";
            case "south" -> "I did not foresee that. I will light the pylon and then correct my book.";
            case "west" -> "That is plenty of power! There, the pylon is running again.";
            default -> "The sun shines, and I have met my match. The door of the telescope's tower stands open to you.";
        };
    }

    // ------------------------------------------------------------------ where a player is
    static Sky sky(Visit visit) { return Sky.load(visit.dials); }

    private boolean done(Visit visit, String step) { return expedition().finished(expedition().step(step), visit.progress); }

    @Override
    String tracker(Visit visit) {
        var left = Astronomer.left(visit.beaten);
        boolean first = expedition().current(visit.progress).filter(step -> step.id().equals(StarfallObservatory.POWER)).isPresent();
        if (first && !left.isEmpty()) return "Power the dome: beat " + left.getFirst().title() + " " + (Astronomer.values().length - left.size()) + "/" + Astronomer.values().length;
        return super.tracker(visit);
    }

    @Override
    Optional<String[]> mark(String thing) {
        if (thing.startsWith(CHART)) return Optional.of(new String[] {StarfallObservatory.CHARTS, thing.substring(CHART.length())});
        return thing.startsWith(GEAR) ? Optional.of(new String[] {StarfallObservatory.PLANETS, Expedition.DONE}) : Optional.empty();
    }

    @Override
    boolean wants(Visit visit, Thing thing) {
        if (thing.id().equals(FOLK + STUDENT)) return visit.progress.marks().isEmpty() && !visit.notes.contains(ASKED);
        return super.wants(visit, thing) && (!thing.id().startsWith(GEAR) || done(visit, StarfallObservatory.CHARTS));
    }

    // ------------------------------------------------------------------ doing things
    @Override
    void use(ServerPlayer player, ServerLevel level, BlockPos pos, Site site, Visit visit, Thing thing) {
        var id = thing.id();
        if (id.equals(FOLK + STUDENT)) talk(player, level, site, visit);
        else if (id.startsWith(CHART)) read(player, level, site, visit, id.substring(CHART.length()));
        else if (id.startsWith(GEAR)) Planet.of(id.substring(GEAR.length())).ifPresent(planet -> turn(player, level, pos, site, visit, planet));
    }

    /** Tycho knows what is left to do, and remembers every chart this player has studied. */
    private void talk(ServerPlayer player, ServerLevel level, Site site, Visit visit) {
        GarrisonRuntime.ensurePost(level, site.key(), STUDENT);
        GarrisonRuntime.turnTo(site.key(), STUDENT, player);
        var left = Astronomer.left(visit.beaten);
        if (visit.notes.add(ASKED)) {
            ExpeditionRecords.get(player.server).setDirty();
            speak(player, "Do you see the big ball in the dome? That is our sun! It used to shine all the way to the End Cities. Then the planets jammed, and it went out.");
            aside(player, "The three pylons need power first. " + left.stream().map(who -> who.title() + " is " + who.where()).collect(Collectors.joining("; ")) + ".");
            aside(player, "Then find the three star charts. They show which constellation each planet belongs to. Study them all, and I will remember them for you.");
        } else if (expedition().complete(visit.progress)) speak(player, "I can do my homework by sunlight now! Well. Thanks, I suppose.");
        else if (visit.beaten.contains(Expedition.LEAD)) speak(player, "You beat Altair? Then the vault is yours: through the door of the round tower, right under the telescope!");
        else if (done(visit, StarfallObservatory.PLANETS)) speak(player, "It shines! It shines! Altair will want to meet you, up under the dome. Take the outside stairs from the back of the gallery.");
        else {
            if (!left.isEmpty()) speak(player, "You still have to beat " + left.stream().map(who -> who.title() + ", " + who.where()).collect(Collectors.joining("; and ")) + ".");
            else speak(player, "All three pylons glow! Now the gears, on the gallery over the hall. Set the Ultra Planet first and the Poke Planet last, because every gear drags the next ring inside it along.");
            var charts = read(site, player.getUUID(), visit);
            if (charts.size() < 3) aside(player, "Chart 1 hangs in the hall beside the door, chart 2 in the round library behind the dome, chart 3 on the gallery.");
            if (!charts.isEmpty()) {
                aside(player, "I remember what you read:");
                for (var chart : charts) aside(player, "- " + chart.text() + ".");
            }
        }
        for (var who : left) GarrisonRuntime.ensurePost(level, site.key(), who.post());
        ExpeditionRuntime.sound(player, SoundEvents.VILLAGER_AMBIENT, 0.7f, 1.4f);
    }

    private static void speak(ServerPlayer player, String text) {
        player.sendSystemMessage(Component.literal("[Tycho] ").withStyle(ChatFormatting.AQUA).append(Component.literal(text).withStyle(ChatFormatting.WHITE)));
    }

    private static void aside(ServerPlayer player, String text) { player.sendSystemMessage(Component.literal(" " + text).withStyle(ChatFormatting.GRAY)); }

    private static List<Chart> read(Site site, UUID player, Visit visit) {
        var charts = StarfallObservatory.charts(site.key(), player);
        var out = new ArrayList<Chart>();
        for (int i = 0; i < charts.size(); i++) if (visit.progress.of(StarfallObservatory.CHARTS).contains(String.valueOf(i + 1))) out.add(charts.get(i));
        return out;
    }

    private void read(ServerPlayer player, ServerLevel level, Site site, Visit visit, String number) {
        var charts = StarfallObservatory.charts(site.key(), player.getUUID());
        for (int i = 0; i < charts.size(); i++) {
            if (!number.equals(String.valueOf(i + 1))) continue;
            ExpeditionRuntime.say(player, site, "Star chart " + number + ": " + charts.get(i).text() + ".");
            ExpeditionRuntime.sound(player, SoundEvents.BOOK_PAGE_TURN, 1.0f, 0.9f);
            ExpeditionRuntime.report(player, site, StarfallObservatory.CHARTS, number);
            draw(player, level, site, visit);
        }
    }

    private void turn(ServerPlayer player, ServerLevel level, BlockPos pos, Site site, Visit visit, Planet planet) {
        if (done(visit, StarfallObservatory.PLANETS)) {
            if (!visit.beaten.contains(Expedition.LEAD)) GarrisonRuntime.ensurePost(level, site.key(), Expedition.LEAD);
            ExpeditionRuntime.tell(player, "The planets stand where they belong. Leave them there.", ChatFormatting.GRAY);
            return;
        }
        var left = Astronomer.left(visit.beaten);
        if (!left.isEmpty()) {
            ExpeditionRuntime.refuse(player, "The gears have no power. Beat " + left.stream().map(Astronomer::title).collect(Collectors.joining(" and ")) + " to light the pylons.");
            for (var who : left) GarrisonRuntime.ensurePost(level, site.key(), who.post());
            return;
        }
        var before = sky(visit);
        var now = before.turn(planet);
        visit.dials = new ArrayList<>(now.save());
        ExpeditionRecords.get(player.server).setDirty();
        ExpeditionRuntime.moved(player);
        level.sendParticles(player, ParticleTypes.END_ROD, true, pos.getX() + 0.5, pos.getY() + 1.4, pos.getZ() + 0.5, 6, 0.3, 0.2, 0.3, 0.02);
        var answer = StarfallObservatory.answer(site.key(), player.getUUID());
        if (now.equals(answer)) {
            ExpeditionRuntime.say(player, site, "The rings lock into place. High above you something hums, and light pours down through the dome: the sun shines again!");
            ExpeditionRuntime.sound(player, SoundEvents.BEACON_ACTIVATE, 1.0f, 0.8f);
            ExpeditionRuntime.report(player, site, StarfallObservatory.PLANETS, Expedition.DONE);
            middle(player, level, site).ifPresent(at -> paint(player, level, at, before, now));
            draw(player, level, site, visit);
            return;
        }
        middle(player, level, site).ifPresent(at -> paint(player, level, at, before, now));
        ExpeditionRuntime.sound(player, SoundEvents.IRON_TRAPDOOR_OPEN, 0.8f, 0.7f);
        // only what the player has read about is counted: the rest would be guessing
        var known = read(site, player.getUUID(), visit).stream().map(Chart::planet).toList();
        long right = now.right(answer).stream().filter(known::contains).count();
        ExpeditionRuntime.tell(player, planet.title() + " to " + now.of(planet).title() + (planet == Planet.INNER ? "" : ", " + Planet.values()[planet.ordinal() - 1].title() + " to " + now.of(Planet.values()[planet.ordinal() - 1]).title())
                + (known.isEmpty() ? "." : ". In place: " + right + "/" + Planet.values().length), right > 0 ? ChatFormatting.GOLD : ChatFormatting.WHITE);
    }

    @Override
    void beaten(ServerPlayer player, Site site, String post) {
        ExpeditionRuntime.report(player, site, StarfallObservatory.POWER, post);
        var visit = ExpeditionRecords.get(player.server).visit(site.key(), player.getUUID());
        var left = Astronomer.left(visit.beaten);
        if (!left.isEmpty()) ExpeditionRuntime.say(player, site, "Next: " + left.getFirst().title() + ", " + left.getFirst().where() + ".");
        draw(player, player.serverLevel(), site, visit);
    }

    // ------------------------------------------------------------------ what only this player sees
    /** The middle of the little orrery and which way the plan's south points: a structure may stand turned. */
    private record Middle(BlockPos at, Direction south) {
        /** A cell by the plan's own axes. */
        BlockPos cell(int x, int y, int z) { return at.relative(south.getCounterClockWise(), x).relative(south, z).above(y); }

        /** The direction of a block in the plan's degrees, clockwise seen from above; 90 is south. */
        double degrees(BlockPos block) {
            var east = south.getCounterClockWise();
            int dx = block.getX() - at.getX(), dz = block.getZ() - at.getZ();
            double degrees = Math.toDegrees(Math.atan2(dx * south.getStepX() + dz * south.getStepZ(), dx * east.getStepX() + dz * east.getStepZ()));
            return (degrees + 360) % 360;
        }

        double away(BlockPos block) { return Math.hypot(block.getX() - at.getX(), block.getZ() - at.getZ()); }
    }

    private static Optional<Middle> middle(ServerPlayer player, ServerLevel level, Site site) {
        for (var fixture : ExpeditionRecords.get(player.server).fixtures(site.key()).values())
            if (fixture.table().endsWith("/" + GEAR + Planet.MIDDLE.id())) return front(level, fixture.pos()).map(front -> new Middle(fixture.pos().relative(front.getOpposite(), MIDDLE), front));
        return Optional.empty();
    }

    @Override
    void draw(ServerPlayer player, ServerLevel level, Site site, Visit visit) {
        var middle = middle(player, level, site);
        if (middle.isEmpty()) return;
        boolean shines = done(visit, StarfallObservatory.PLANETS);
        paint(player, level, middle.get(), Sky.STOPPED, shines ? StarfallObservatory.answer(site.key(), player.getUUID()) : sky(visit));
        var at = middle.get().at();
        var seen = new LinkedHashMap<BlockPos, BlockState>();
        var houses = read(site, player.getUUID(), visit).stream().map(Chart::house).toList();
        if (!houses.isEmpty())
            for (var cell : cells(level, at.offset(-WALL, 0, -WALL), at.offset(WALL, 9, WALL), ObservatoryVenue::star))
                if (middle.get().away(cell) > WALL_FROM && houses.contains(house(middle.get().degrees(cell))))
                    seen.put(cell, (level.getBlockState(cell).is(Blocks.LIGHT_BLUE_CONCRETE) ? Blocks.PEARLESCENT_FROGLIGHT : Blocks.LIGHT_BLUE_CONCRETE).defaultBlockState());
        var lit = visit.progress.of(StarfallObservatory.POWER);
        if (!lit.isEmpty())
            for (var cell : cells(level, at.offset(-ORBIT, -ORBIT_DOWN, -ORBIT), at.offset(ORBIT, ORBIT_UP, ORBIT), state -> bulb(state).filter(who -> lit.contains(who.post())).isPresent()))
                seen.put(cell, level.getBlockState(cell).setValue(BlockStateProperties.LIT, true));
        if (shines)
            for (var cell : cells(level, at.offset(-SUN, -3, -SUN), at.offset(SUN, SUN_UP, SUN), state -> state.is(Blocks.YELLOW_TERRACOTTA)))
                seen.put(cell, (Math.floorMod(cell.hashCode(), 5) == 0 ? Blocks.SHROOMLIGHT : Blocks.OCHRE_FROGLIGHT).defaultBlockState());
        send(player, seen);
    }

    private static boolean star(BlockState state) { return state.is(Blocks.LIGHT_BLUE_CONCRETE) || state.is(Blocks.BLUE_CONCRETE); }

    private static House house(double degrees) { return House.values()[(int) (degrees / 45) % House.values().length]; }

    /** Whose pylon and orbit this lamp belongs to. */
    private static Optional<Astronomer> bulb(BlockState state) {
        if (state.is(Blocks.WAXED_COPPER_BULB)) return Optional.of(Astronomer.EAST);
        if (state.is(Blocks.WAXED_EXPOSED_COPPER_BULB)) return Optional.of(Astronomer.SOUTH);
        return state.is(Blocks.WAXED_WEATHERED_COPPER_BULB) ? Optional.of(Astronomer.WEST) : Optional.empty();
    }

    /** The planets of the little orrery as this player set them. The world itself holds none, only the rings: what a planet leaves behind is what is really there. */
    private static void paint(ServerPlayer player, ServerLevel level, Middle middle, Sky before, Sky now) {
        var seen = new LinkedHashMap<BlockPos, BlockState>();
        for (var planet : Planet.values()) for (var cell : cells(middle, planet, before.of(planet)).keySet()) if (level.isLoaded(cell)) seen.put(cell, level.getBlockState(cell));
        for (var planet : Planet.values()) cells(middle, planet, now.of(planet)).forEach((cell, block) -> { if (level.isLoaded(cell)) seen.put(cell, block.defaultBlockState()); });
        send(player, seen);
    }

    /** A planet at a constellation, as a small ball. {@code planet()} and {@code RINGS} in tools/expeditions/starfall_observatory.py are the same rule, and check that no two ever touch. */
    private static Map<BlockPos, Block> cells(Middle middle, Planet planet, House house) {
        double out = switch (planet) { case INNER -> 3.6; case MIDDLE -> 7.0; case OUTER -> 10.6; }, size = planet == Planet.OUTER ? 2.0 : 1.5;
        double angle = Math.toRadians(22.5 + 45 * house.ordinal());
        int x = (int) Math.round(out * Math.cos(angle)), z = (int) Math.round(out * Math.sin(angle)), reach = (int) size;
        var top = switch (planet) { case INNER -> Blocks.RED_CONCRETE; case MIDDLE -> Blocks.BLUE_CONCRETE; case OUTER -> Blocks.BLACK_CONCRETE; };
        var cells = new LinkedHashMap<BlockPos, Block>();
        for (int dx = -reach; dx <= reach; dx++) for (int dy = -reach; dy <= reach; dy++) for (int dz = -reach; dz <= reach; dz++)
            if (dx * dx + dy * dy + dz * dz <= size * size)
                cells.put(middle.cell(x + dx, dy, z + dz), dy > 0 ? top : dy < 0 ? Blocks.WHITE_CONCRETE : planet == Planet.OUTER ? Blocks.YELLOW_CONCRETE : Blocks.GRAY_CONCRETE);
        return cells;
    }

    private static void send(ServerPlayer player, Map<BlockPos, BlockState> seen) {
        var packets = new ArrayList<Packet<? super ClientGamePacketListener>>();
        seen.forEach((cell, state) -> packets.add(new ClientboundBlockUpdatePacket(cell, state)));
        for (int from = 0; from < packets.size(); from += BUNDLE) player.connection.send(new ClientboundBundlePacket(packets.subList(from, Math.min(packets.size(), from + BUNDLE))));
    }

    @Override
    List<String> answer(String site, UUID player) { return StarfallObservatory.answer(site, player).save(); }
}
