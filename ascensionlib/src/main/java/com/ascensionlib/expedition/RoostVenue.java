package com.ascensionlib.expedition;

import com.ascensionlib.expedition.ExpeditionRecords.Visit;
import com.ascensionlib.expedition.Expeditions.Site;
import com.ascensionlib.expedition.Expeditions.Thing;
import com.ascensionlib.laboratory.GarrisonRuntime;
import com.cobbleascend.domain.v1.EmberwingRoost;
import com.cobbleascend.domain.v1.EmberwingRoost.Egg;
import com.cobbleascend.domain.v1.EmberwingRoost.Flow;
import com.cobbleascend.domain.v1.EmberwingRoost.Note;
import com.cobbleascend.domain.v1.EmberwingRoost.Warden;
import com.cobbleascend.domain.v1.Expedition;
import com.cobbleascend.domain.v1.Garrison.Marker;
import com.cobbleascend.domain.v1.Garrison.Rank;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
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

/** The Emberwing Roost: Fenn at the foot of the spire, three wardens on the way up, three cold eggs with four streams of lava to share out, and Keeper Solenne under the bird. */
final class RoostVenue extends Venue {
    private static final String PILGRIM = "fenn", FOLK = "folk_", NOTE = "note_", SLUICE = "sluice_", EGG = "egg_", ASKED = "asked_fenn", HEART = "heart";
    /** How far the Hatchery's channels and eggs reach from its middle, and the bird from the chest in its heart (tools/expeditions/emberwing_roost.py). */
    private static final int HALL = 13, EGG_UP = 5, WING = 40, BIRD_DOWN = 24, BIRD_UP = 32;

    RoostVenue() {
        super(EmberwingRoost.EXPEDITION, List.of(
                new Person(1, "", new Marker(Rank.GRUNT, false), "", "Wingguard", "roost_grunt", "roost_guard", false, false),
                new Person(5, "", new Marker(Rank.GRUNT, true), "", "Wingguard", "roost_grunt", "roost_guard", false, false),
                // all four look at whoever comes up the stair: for Corin and Isolde that is the shorter way out
                warden(2, Warden.LOWER, "roost_petra", false), warden(4, Warden.UPPER, "roost_corin", true), warden(6, Warden.HATCHERY, "roost_isolde", true),
                new Person(3, Expedition.LEAD, new Marker(Rank.HEAD, false), "", "Keeper Solenne", "roost_head", "roost_solenne", false, false),
                new Person(7, PILGRIM, new Marker(Rank.GRUNT, false), "Fenn", "Fenn", "roost_folk", "roost_fenn", true, false)));
    }

    private static Person warden(int level, Warden warden, String skin, boolean backToWay) {
        return new Person(level, warden.post(), new Marker(Rank.LIEUTENANT, false), "", warden.title(), skin, skin, false, backToWay);
    }

    @Override
    public String shout(Person person, int pick) {
        return switch (person.post()) {
            case "lower" -> new String[] {"Nobody climbs to the bird on tired legs! Show me yours!", "First terrace, first test. Wings out!"}[pick];
            case "upper" -> new String[] {"You got past Petra? Then let us turn up the heat!", "Half way up is where most of them fall. Ready?"}[pick];
            case "hatchery" -> new String[] {"Hands off the eggs! Me first!", "They are cold enough without strangers letting in a draught!"}[pick];
            case Expedition.LEAD -> new String[] {"The eggs are warm and the bird is awake. She wants to see who did it. So do I!", "Feel that? That is her fire. Now show me yours!"}[pick];
            default -> new String[] {"Stop right there! This stair is guarded!", "The spire tests everyone. Today I am the test!"}[pick];
        };
    }

    @Override public String waits(Person person) { return "Hush. She sleeps because her eggs are cold. Warm all three in the Hatchery, and I will battle you before her eyes."; }
    @Override public String tooEarly(Person person) { return "You fly well. But the bird has not opened an eye. Warm her eggs, and then we battle for real."; }

    @Override
    public String yields(Person person) {
        return switch (person.post()) {
            case "lower" -> "Strong legs, strong team. Go on up. And read the note beside me, you will need it.";
            case "upper" -> "Whew. You burn hotter than I do. There is a note here too. Mind the stair!";
            case "hatchery" -> "All right. Perhaps you are the one who can warm them. Turn the sluices, and be gentle.";
            default -> "She has chosen. The steps behind me lead down under her nest. What lies there is yours.";
        };
    }

    // ------------------------------------------------------------------ where a player is
    static Flow flow(Visit visit) { return Flow.load(visit.dials); }

    private boolean done(Visit visit, String step) { return expedition().finished(expedition().step(step), visit.progress); }

    @Override
    String tracker(Visit visit) {
        var step = expedition().current(visit.progress).map(Expedition.Step::id).orElse("");
        var left = Warden.left(visit.beaten);
        if (step.equals(EmberwingRoost.CLIMB) && !left.isEmpty()) return "Climb the spire: beat " + left.getFirst().title() + " " + (Warden.values().length - left.size()) + "/" + Warden.values().length;
        if (step.equals(EmberwingRoost.EGGS) && !visit.dials.isEmpty()) return "Warm the eggs: " + flow(visit).text();
        return super.tracker(visit);
    }

    @Override
    Optional<String[]> mark(String thing) {
        if (thing.startsWith(NOTE)) return Optional.of(new String[] {EmberwingRoost.NOTES, thing.substring(NOTE.length())});
        return thing.startsWith(SLUICE) ? Optional.of(new String[] {EmberwingRoost.EGGS, Expedition.DONE}) : Optional.empty();
    }

    @Override
    boolean wants(Visit visit, Thing thing) {
        if (thing.id().equals(FOLK + PILGRIM)) return visit.progress.marks().isEmpty() && !visit.notes.contains(ASKED);
        return super.wants(visit, thing) && (!thing.id().startsWith(SLUICE) || done(visit, EmberwingRoost.NOTES));
    }

    /** The bird's heart opens to nobody while she sleeps. */
    @Override
    Optional<String> shut(Visit visit, String secret) {
        return secret.equals(HEART) && !done(visit, EmberwingRoost.EGGS) ? Optional.of("The bird's heart is cold, and shut tight as a stone. It would open if she ever woke.") : Optional.empty();
    }

    // ------------------------------------------------------------------ doing things
    @Override
    void use(ServerPlayer player, ServerLevel level, BlockPos pos, Site site, Visit visit, Thing thing) {
        var id = thing.id();
        if (id.equals(FOLK + PILGRIM)) talk(player, level, site, visit);
        else if (id.startsWith(NOTE)) read(player, site, id.substring(NOTE.length()));
        else if (id.startsWith(SLUICE)) turn(player, level, pos, site, visit, Integer.parseInt(id.substring(SLUICE.length())));
        else if (id.startsWith(EGG)) Egg.of(id.substring(EGG.length())).ifPresent(egg -> feel(player, site, visit, egg));
    }

    /** Fenn knows what is left to do, and remembers every note this player has read. */
    private void talk(ServerPlayer player, ServerLevel level, Site site, Visit visit) {
        GarrisonRuntime.ensurePost(level, site.key(), PILGRIM);
        GarrisonRuntime.turnTo(site.key(), PILGRIM, player);
        var left = Warden.left(visit.beaten);
        if (visit.notes.add(ASKED)) {
            ExpeditionRecords.get(player.server).setDirty();
            speak(player, "See the gate? The real Emberwing sits up there in the smoke, a hundred times as big. She used to light this whole cavern. Then her three eggs went cold, and she has not opened an eye since.");
            aside(player, "Three wardens test whoever climbs. " + left.stream().map(warden -> warden.title() + " is " + warden.where()).collect(Collectors.joining("; ")) + ".");
            aside(player, "The keepers wrote down how much heat each egg needs. Read all three notes on your way up. I am too old for the stair, but I remember whatever you tell me.");
        } else if (expedition().complete(visit.progress)) speak(player, "I hear her sing at night now. I never thought I would hear that again. Thank you.");
        else if (visit.beaten.contains(Expedition.LEAD)) speak(player, "Solenne let you pass? Then go down the steps behind the nest. The vault is under the bird!");
        else if (done(visit, EmberwingRoost.EGGS)) speak(player, "That cry! She is awake! Go, go! Keeper Solenne waits for you in the nest, at the very top of the stair.");
        else {
            if (!left.isEmpty()) speak(player, "You still have to beat " + left.stream().map(warden -> warden.title() + ", " + warden.where()).collect(Collectors.joining("; and ")) + ".");
            else speak(player, "All three wardens! Now the sluices in the Hatchery. Every stream must run, and every egg must get exactly the heat it needs.");
            var notes = read(site, player.getUUID(), visit);
            if (notes.size() < 3) aside(player, "Note 1 is on the first terrace, note 2 on the second, note 3 in the Hatchery beside the door.");
            if (!notes.isEmpty()) {
                aside(player, "I remember what you read:");
                for (var note : notes) aside(player, "- " + note.text() + ".");
                if (notes.size() == 3) aside(player, "The streams have a heat of 1, 2, 3 and 4. That makes 10 in all, and none may be left over.");
            }
        }
        for (var warden : left) GarrisonRuntime.ensurePost(level, site.key(), warden.post());
        ExpeditionRuntime.sound(player, SoundEvents.VILLAGER_AMBIENT, 0.7f, 0.8f);
    }

    private static void speak(ServerPlayer player, String text) {
        player.sendSystemMessage(Component.literal("[Fenn] ").withStyle(ChatFormatting.AQUA).append(Component.literal(text).withStyle(ChatFormatting.WHITE)));
    }

    private static void aside(ServerPlayer player, String text) { player.sendSystemMessage(Component.literal(" " + text).withStyle(ChatFormatting.GRAY)); }

    private static List<Note> read(Site site, UUID player, Visit visit) {
        var notes = EmberwingRoost.notes(site.key(), player);
        var out = new ArrayList<Note>();
        for (int i = 0; i < notes.size(); i++) if (visit.progress.of(EmberwingRoost.NOTES).contains(String.valueOf(i + 1))) out.add(notes.get(i));
        return out;
    }

    private static void read(ServerPlayer player, Site site, String number) {
        var notes = EmberwingRoost.notes(site.key(), player.getUUID());
        for (int i = 0; i < notes.size(); i++) {
            if (!number.equals(String.valueOf(i + 1))) continue;
            ExpeditionRuntime.say(player, site, "Keepers' note " + number + ": " + notes.get(i).text() + ".");
            ExpeditionRuntime.sound(player, SoundEvents.BOOK_PAGE_TURN, 1.0f, 0.9f);
            ExpeditionRuntime.report(player, site, EmberwingRoost.NOTES, number);
        }
    }

    /** A hand on an egg: how warm it is now, and what this player has read about it. */
    private void feel(ServerPlayer player, Site site, Visit visit, Egg egg) {
        if (done(visit, EmberwingRoost.EGGS)) {
            ExpeditionRuntime.tell(player, "The " + egg.title() + " is warm. Something moves inside!", ChatFormatting.GOLD);
            return;
        }
        int heat = flow(visit).heat(egg);
        var known = read(site, player.getUUID(), visit).stream().filter(note -> note.egg() == egg || note.than().filter(other -> other == egg).isPresent())
                .map(Note::text).collect(Collectors.joining(", and "));
        ExpeditionRuntime.say(player, site, "The " + egg.title() + (heat == 0 ? " is stone cold." : " has a heat of " + heat + ".") + (known.isEmpty() ? "" : " You have read that " + known + "."));
    }

    private void turn(ServerPlayer player, ServerLevel level, BlockPos pos, Site site, Visit visit, int stream) {
        if (done(visit, EmberwingRoost.EGGS)) {
            if (!visit.beaten.contains(Expedition.LEAD)) GarrisonRuntime.ensurePost(level, site.key(), Expedition.LEAD);
            ExpeditionRuntime.tell(player, "The eggs are warm. Leave the streams as they are.", ChatFormatting.GRAY);
            return;
        }
        var left = Warden.left(visit.beaten);
        if (!left.isEmpty()) {
            ExpeditionRuntime.refuse(player, "The wardens let nobody touch the sluices before they have beaten " + left.stream().map(Warden::title).collect(Collectors.joining(" and ")) + ".");
            for (var warden : left) GarrisonRuntime.ensurePost(level, site.key(), warden.post());
            return;
        }
        var flow = flow(visit).turn(stream);
        visit.dials = new ArrayList<>(flow.save());
        ExpeditionRecords.get(player.server).setDirty();
        ExpeditionRuntime.moved(player);
        level.sendParticles(player, ParticleTypes.LAVA, true, pos.getX() + 0.5, pos.getY() + 1.2, pos.getZ() + 0.5, 8, 0.3, 0.2, 0.3, 0.1);
        if (flow.equals(EmberwingRoost.answer(site.key(), player.getUUID()))) {
            ExpeditionRuntime.say(player, site, "The eggs begin to glow, all three at once. High above you something stirs, and a great cry shakes the spire: the Emberwing is awake!");
            ExpeditionRuntime.sound(player, SoundEvents.ENDER_DRAGON_GROWL, 0.6f, 1.7f);
            ExpeditionRuntime.report(player, site, EmberwingRoost.EGGS, Expedition.DONE);
            draw(player, level, site, visit);
            for (var egg : eggs(player, site).values()) level.sendParticles(player, ParticleTypes.FLAME, true, egg.getX() + 0.5, egg.getY() + 2, egg.getZ() + 0.5, 60, 2.5, 2, 2.5, 0.05);
            return;
        }
        paint(player, level, site, flow, false);
        ExpeditionRuntime.sound(player, SoundEvents.IRON_TRAPDOOR_OPEN, 0.8f, 0.8f);
        ExpeditionRuntime.tell(player, "Stream " + stream + flow.of(stream).map(egg -> " runs to the " + egg.title()).orElse(" is shut") + ". " + flow.text()
                + (flow.full() ? ": not yet what the notes say." : "."), flow.full() ? ChatFormatting.YELLOW : ChatFormatting.GOLD);
    }

    @Override
    void beaten(ServerPlayer player, Site site, String post) {
        ExpeditionRuntime.report(player, site, EmberwingRoost.CLIMB, post);
        var left = Warden.left(ExpeditionRecords.get(player.server).visit(site.key(), player.getUUID()).beaten);
        if (!left.isEmpty()) ExpeditionRuntime.say(player, site, "Next: " + left.getFirst().title() + ", " + left.getFirst().where() + ".");
    }

    // ------------------------------------------------------------------ what only this player sees
    @Override
    void draw(ServerPlayer player, ServerLevel level, Site site, Visit visit) {
        boolean warm = done(visit, EmberwingRoost.EGGS);
        if (!warm && visit.dials.isEmpty()) return;
        paint(player, level, site, warm ? EmberwingRoost.answer(site.key(), player.getUUID()) : flow(visit), warm);
        if (warm) wake(player, level, site);
    }

    private static Map<Egg, BlockPos> eggs(ServerPlayer player, Site site) {
        var out = new EnumMap<Egg, BlockPos>(Egg.class);
        for (var fixture : ExpeditionRecords.get(player.server).fixtures(site.key()).values())
            for (var egg : Egg.values()) if (fixture.table().endsWith("/" + EGG + egg.id())) out.put(egg, fixture.pos());
        return out;
    }

    /** The Hatchery as this player sees it: lava under the grates wherever a stream of theirs runs, and light in every egg it reaches. */
    private static void paint(ServerPlayer player, ServerLevel level, Site site, Flow flow, boolean warm) {
        var eggs = eggs(player, site);
        if (eggs.size() < Egg.values().length) return;
        // the red and the pale egg face each other across the middle
        var red = eggs.get(Egg.RED);
        var pale = eggs.get(Egg.PALE);
        var middle = new BlockPos((red.getX() + pale.getX()) / 2, red.getY(), (red.getZ() + pale.getZ()) / 2);
        var packets = new ArrayList<Packet<? super ClientGamePacketListener>>();
        for (var at : BlockPos.betweenClosed(middle.offset(-HALL, -2, -HALL), middle.offset(HALL, EGG_UP, HALL))) {
            if (!level.isLoaded(at)) continue;
            var state = level.getBlockState(at);
            int stream = at.getY() == middle.getY() - 2 ? stream(state.getBlock()) : 0;
            var fleck = fleck(state.getBlock());
            Block seen = null;
            if (stream > 0) {
                int dx = Math.abs(at.getX() - middle.getX()), dz = Math.abs(at.getZ() - middle.getZ());
                boolean trunk = Math.abs(dx - dz) <= 1;                // from the sluice to the well; the lanes lie beside the eggs
                if (trunk ? flow.of(stream).isPresent() : flow.of(stream).filter(egg -> egg == nearest(eggs, at)).isPresent()) seen = Blocks.LAVA;
            } else if (fleck.isPresent()) {
                if (warm || flow.heat(fleck.get()) > 0) seen = glow(fleck.get());
            } else if (warm && state.is(Blocks.DEAD_TUBE_CORAL_BLOCK)) seen = shell(nearest(eggs, at));
            else continue;
            packets.add(new ClientboundBlockUpdatePacket(at.immutable(), seen == null ? state : seen.defaultBlockState()));
        }
        if (!packets.isEmpty()) player.connection.send(new ClientboundBundlePacket(packets));
    }

    private static Egg nearest(Map<Egg, BlockPos> eggs, BlockPos at) {
        return eggs.entrySet().stream().min(Comparator.comparingDouble(entry -> entry.getValue().distSqr(at))).orElseThrow().getKey();
    }

    /** Which stream the channel made of this carries, or 0. */
    private static int stream(Block bed) {
        if (bed == Blocks.DEEPSLATE) return 1;
        if (bed == Blocks.COBBLED_DEEPSLATE) return 2;
        if (bed == Blocks.POLISHED_DEEPSLATE) return 3;
        return bed == Blocks.CHISELED_DEEPSLATE ? 4 : 0;
    }

    private static Optional<Egg> fleck(Block block) {
        if (block == Blocks.RED_TERRACOTTA) return Optional.of(Egg.RED);
        if (block == Blocks.YELLOW_TERRACOTTA) return Optional.of(Egg.GOLD);
        return block == Blocks.WHITE_TERRACOTTA ? Optional.of(Egg.PALE) : Optional.empty();
    }

    private static Block glow(Egg egg) {
        return switch (egg) {
            case RED -> Blocks.MAGMA_BLOCK;
            case GOLD -> Blocks.OCHRE_FROGLIGHT;
            case PALE -> Blocks.PEARLESCENT_FROGLIGHT;
        };
    }

    private static Block shell(Egg egg) {
        return switch (egg) {
            case RED -> Blocks.RED_CONCRETE;
            case GOLD -> Blocks.YELLOW_CONCRETE;
            case PALE -> Blocks.WHITE_CONCRETE;
        };
    }

    /** The bird's crest, eyes and feathertips burn, for whoever woke her. */
    private static void wake(ServerPlayer player, ServerLevel level, Site site) {
        for (var fixture : ExpeditionRecords.get(player.server).fixtures(site.key()).values()) {
            if (!fixture.table().endsWith("/secret_" + HEART)) continue;
            var packets = new ArrayList<Packet<? super ClientGamePacketListener>>();
            for (var at : cells(level, fixture.pos().offset(-WING, -BIRD_DOWN, -WING), fixture.pos().offset(WING, BIRD_UP, WING), RoostVenue::cold))
                packets.add(new ClientboundBlockUpdatePacket(at, (level.getBlockState(at).is(Blocks.DEAD_FIRE_CORAL_BLOCK) ? Blocks.SHROOMLIGHT : Blocks.OCHRE_FROGLIGHT).defaultBlockState()));
            if (!packets.isEmpty()) player.connection.send(new ClientboundBundlePacket(packets));
        }
    }

    private static boolean cold(BlockState state) { return state.is(Blocks.DEAD_FIRE_CORAL_BLOCK) || state.is(Blocks.DEAD_HORN_CORAL_BLOCK); }

    @Override
    List<String> answer(String site, UUID player) { return EmberwingRoost.answer(site, player).save(); }
}
