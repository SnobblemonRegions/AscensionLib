package com.ascensionlib.expedition;

import com.ascensionlib.expedition.ExpeditionRecords.Visit;
import com.ascensionlib.expedition.Expeditions.Site;
import com.ascensionlib.expedition.Expeditions.Thing;
import com.ascensionlib.laboratory.GarrisonRuntime;
import com.cobbleascend.domain.v1.CinderColosseum;
import com.cobbleascend.domain.v1.CinderColosseum.Flame;
import com.cobbleascend.domain.v1.CinderColosseum.HandOff;
import com.cobbleascend.domain.v1.CinderColosseum.Round;
import com.cobbleascend.domain.v1.Expedition;
import com.cobbleascend.domain.v1.Garrison.Marker;
import com.cobbleascend.domain.v1.Garrison.Rank;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** The Cinder Colosseum: a herald, three duelists who battle in order, three carvings, four braziers, and Champion Vesna. */
final class ColosseumVenue extends Venue {
    private static final String HERALD = "herald", FOLK = "folk_", CARVING = "carving_", BRAZIER = "brazier_", ASKED = "asked_herald";
    /** Where a brazier's bowl is from its console: this far behind it, and its flames this far up (tools/expeditions/cinder_colosseum.py). */
    private static final int BOWL_AWAY = 5, BOWL_UP = 21, BOWL = 2;

    ColosseumVenue() {
        super(CinderColosseum.EXPEDITION, List.of(
                new Person(1, "", new Marker(Rank.GRUNT, false), "", "Arena Fighter", "cup_grunt", "cup_fighter", false, false),
                new Person(5, "", new Marker(Rank.GRUNT, true), "", "Arena Fighter", "cup_grunt", "cup_fighter", false, false),
                duelist(2, Round.FIRST, "cup_kell"), duelist(4, Round.SECOND, "cup_amara"), duelist(6, Round.THIRD, "cup_rusk"),
                new Person(3, Expedition.LEAD, new Marker(Rank.HEAD, false), "", "Champion Vesna", "cup_head", "cup_champion", false, true),
                new Person(7, HERALD, new Marker(Rank.GRUNT, false), "Pip", "Pip", "cup_folk", "cup_herald", true, false)));
    }

    private static Person duelist(int level, Round round, String skin) {
        return new Person(level, round.post(), new Marker(Rank.LIEUTENANT, false), "", round.duelist(), skin, skin, false, false);
    }

    @Override
    public String shout(Person person, int pick) {
        return switch (person.post()) {
            case "round_1" -> new String[] {"Round one! Try to last a minute, will you?", "New blood! The cup starts with me."}[pick];
            case "round_2" -> new String[] {"You beat Kell? Kell never warms up. Round two!", "Mind the lava, mind your team. Round two."}[pick];
            case "round_3" -> new String[] {"The final round. I have not lost one in this arena.", "Two down. I am not like the other two."}[pick];
            case Expedition.LEAD -> new String[] {"Three rounds won and four flames burning. The cup is ours to settle.", "The arena is warm again. Show it a battle worth remembering."}[pick];
            default -> new String[] {"Hey, you! Practice match, right now!", "Nobody walks through my arena without a battle!"}[pick];
        };
    }

    @Override
    public String waits(Person person) {
        return person.post().equals(Expedition.LEAD) ? "I battle whoever wins the Ember Cup, under four burning braziers. You are not there yet."
                : "It is not our round yet. The bracket decides, not you.";
    }

    @Override
    public String tooEarly(Person person) {
        return person.post().equals(Expedition.LEAD) ? "Well fought. But the cup is not won, or the braziers are cold. Finish that, and we battle for real."
                : "Good practice. It counts when the bracket brings you to me.";
    }

    @Override
    public String yields(Person person) {
        return switch (person.post()) {
            case "round_1" -> "All right, all right. Amara will wipe that smile off your face.";
            case "round_2" -> "Clean win. Rusk is next, and Rusk does not smile.";
            case "round_3" -> "So this is what losing is like. The cup round is yours.";
            default -> "The cup has a new champion. The trophy hall is open to you.";
        };
    }

    // ------------------------------------------------------------------ the bracket
    /** The rounds are fought in order: a duelist whose round has not come waits for it. */
    @Override
    boolean notYet(Visit visit, Person person) {
        var round = Round.ofPost(person.post());
        return round.isPresent() ? !visit.beaten.contains(person.post()) && !Round.next(visit.beaten).equals(round) : super.notYet(visit, person);
    }

    @Override
    void beaten(ServerPlayer player, Site site, String post) {
        var round = Round.ofPost(post);
        if (round.isEmpty()) return;
        var visit = ExpeditionRecords.get(player.server).visit(site.key(), player.getUUID());
        Round.next(visit.beaten).ifPresent(next -> ExpeditionRuntime.say(player, site, "Round " + round.get().mark() + " is yours. Next: " + next.duelist() + ", " + next.where() + "."));
        ExpeditionRuntime.report(player, site, CinderColosseum.ROUNDS, round.get().mark());
    }

    @Override
    String tracker(Visit visit) {
        var step = expedition().current(visit.progress).map(Expedition.Step::id).orElse("");
        if (step.equals(CinderColosseum.ROUNDS)) {
            var next = Round.next(visit.beaten);
            if (next.isPresent()) return "Round " + next.get().mark() + " of 3: beat " + next.get().duelist();
        }
        if (step.equals(CinderColosseum.FLAMES)) return super.tracker(visit) + " " + lit(visit).size() + "/" + Flame.values().length;
        return super.tracker(visit);
    }

    @Override
    Optional<String[]> mark(String thing) {
        if (thing.startsWith(CARVING)) return Optional.of(new String[] {CinderColosseum.CARVINGS, thing.substring(CARVING.length())});
        return thing.startsWith(BRAZIER) ? Optional.of(new String[] {CinderColosseum.FLAMES, Expedition.DONE}) : Optional.empty();
    }

    @Override
    boolean wants(Visit visit, Thing thing) {
        if (thing.id().equals(FOLK + HERALD)) return visit.progress.marks().isEmpty() && !visit.notes.contains(ASKED);
        if (!thing.id().startsWith(BRAZIER)) return super.wants(visit, thing);
        // cold braziers call for attention once every carving is read
        return super.wants(visit, thing) && expedition().finished(expedition().step(CinderColosseum.CARVINGS), visit.progress)
                && lit(visit).stream().noneMatch(flame -> thing.id().equals(BRAZIER + flame.id()));
    }

    // ------------------------------------------------------------------ doing things
    @Override
    void use(ServerPlayer player, ServerLevel level, BlockPos pos, Site site, Visit visit, Thing thing) {
        if (thing.id().equals(FOLK + HERALD)) announce(player, level, site, visit);
        else if (thing.id().startsWith(CARVING)) read(player, level, pos, site, visit, thing.id().substring(CARVING.length()));
        else if (thing.id().startsWith(BRAZIER))
            for (var flame : Flame.values()) if (thing.id().equals(BRAZIER + flame.id())) kindle(player, level, pos, site, visit, flame);
    }

    /** Pip knows the bracket: who is next, where they stand, and what the Champion asks for. */
    private void announce(ServerPlayer player, ServerLevel level, Site site, Visit visit) {
        GarrisonRuntime.ensurePost(level, site.key(), HERALD);
        GarrisonRuntime.turnTo(site.key(), HERALD, player);
        boolean first = visit.notes.add(ASKED);
        if (first) ExpeditionRecords.get(player.server).setDirty();
        var next = Round.next(visit.beaten);
        if (next.isPresent()) {
            var round = next.get();
            GarrisonRuntime.ensurePost(level, site.key(), round.post());
            speak(player, (first ? "Welcome to the Ember Cup! You are on the list. " : "") + "Round " + round.mark() + ": " + round.duelist() + ", " + round.where() + ". Good luck!");
            if (first) player.sendSystemMessage(Component.literal(" Win three rounds and rekindle the four braziers, and the Champion will battle you.").withStyle(ChatFormatting.GRAY));
        } else if (expedition().complete(visit.progress)) speak(player, "Make some noise for the new champion!");
        else if (visit.beaten.contains(Expedition.LEAD)) speak(player, "You beat Vesna! The trophy hall is behind the Champion's box. Go, go!");
        else if (expedition().finished(expedition().step(CinderColosseum.FLAMES), visit.progress)) speak(player, "Three rounds won, four flames burning! Vesna waits in the box under the great Poke Ball.");
        else speak(player, "The cup is yours! But the braziers burn cold, and Vesna only battles by firelight. The old carvings in the stands show the order.");
        ExpeditionRuntime.sound(player, SoundEvents.NOTE_BLOCK_BELL.value(), 0.8f, 1.3f);
    }

    private static void speak(ServerPlayer player, String text) {
        player.sendSystemMessage(Component.literal("[Pip] ").withStyle(ChatFormatting.AQUA).append(Component.literal(text).withStyle(ChatFormatting.WHITE)));
    }

    private void read(ServerPlayer player, ServerLevel level, BlockPos pos, Site site, Visit visit, String number) {
        var shown = shown(site, player, number);
        if (shown.isEmpty()) return;
        ExpeditionRuntime.say(player, site, "Old carving: the " + shown.get().from().title() + " flame passes its fire to the " + shown.get().to().title() + " flame.");
        if (ExpeditionRuntime.report(player, site, CinderColosseum.CARVINGS, number)) ExpeditionRuntime.sound(player, SoundEvents.CHISELED_BOOKSHELF_INSERT, 1.0f, 0.8f);
        showCarving(player, level, pos, shown.get());
    }

    private static Optional<HandOff> shown(Site site, ServerPlayer player, String number) {
        var carvings = CinderColosseum.carvings(site.key(), player.getUUID());
        for (int i = 0; i < carvings.size(); i++) if (number.equals(String.valueOf(i + 1))) return Optional.of(carvings.get(i));
        return Optional.empty();
    }

    /** The braziers this player has lit, in the order they lit them. */
    static List<Flame> lit(Visit visit) {
        var out = new ArrayList<Flame>();
        for (var name : visit.dials)
            for (var flame : Flame.values()) if (flame.name().equals(name) && !out.contains(flame)) out.add(flame);
        return out;
    }

    private void kindle(ServerPlayer player, ServerLevel level, BlockPos pos, Site site, Visit visit, Flame flame) {
        if (expedition().finished(expedition().step(CinderColosseum.FLAMES), visit.progress)) {
            if (!visit.beaten.contains(Expedition.LEAD)) GarrisonRuntime.ensurePost(level, site.key(), Expedition.LEAD);
            ExpeditionRuntime.tell(player, "The " + flame.title() + " flame burns bright.", ChatFormatting.GRAY);
            return;
        }
        var lit = lit(visit);
        if (lit.contains(flame)) {
            ExpeditionRuntime.tell(player, "The " + flame.title() + " flame burns already. Go on to the next one.", ChatFormatting.GRAY);
            return;
        }
        lit.add(flame);
        // judged only when all four burn: a verdict on each would give the order away in a few tries
        boolean all = lit.size() == Flame.values().length, right = lit.equals(CinderColosseum.order(site.key(), player.getUUID()));
        visit.dials = all && !right ? new ArrayList<>() : new ArrayList<>(lit.stream().map(Enum::name).toList());
        ExpeditionRecords.get(player.server).setDirty();
        ExpeditionRuntime.moved(player);
        if (all && !right) {
            for (var fixture : ExpeditionRecords.get(player.server).fixtures(site.key()).values())
                if (fixture.table().contains("/" + BRAZIER)) showBowl(player, level, fixture.pos(), false);
            ExpeditionRuntime.say(player, site, "The four flames turn on each other and go cold. That was not the order on the carvings.");
            ExpeditionRuntime.sound(player, SoundEvents.FIRE_EXTINGUISH, 1.0f, 0.7f);
            return;
        }
        showBowl(player, level, pos, true);
        bowl(level, pos).ifPresent(at -> level.sendParticles(player, ParticleTypes.LAVA, true, at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, 30, 1.5, 0.5, 1.5, 0.0));
        ExpeditionRuntime.sound(player, SoundEvents.FIRECHARGE_USE, 1.0f, 0.7f + lit.size() * 0.15f);
        if (all) {
            ExpeditionRuntime.sound(player, SoundEvents.BLAZE_SHOOT, 1.0f, 0.6f);
            ExpeditionRuntime.report(player, site, CinderColosseum.FLAMES, Expedition.DONE);
        } else ExpeditionRuntime.tell(player, "The " + flame.title() + " flame burns. " + lit.size() + " of " + Flame.values().length + ".", ChatFormatting.GOLD);
    }

    // ------------------------------------------------------------------ what only this player sees
    @Override
    void draw(ServerPlayer player, ServerLevel level, Site site, Visit visit) {
        var lit = lit(visit);
        var read = visit.progress.of(CinderColosseum.CARVINGS);
        for (var fixture : ExpeditionRecords.get(player.server).fixtures(site.key()).values()) {
            var id = fixture.table().substring(fixture.table().lastIndexOf('/') + 1);
            if (id.startsWith(BRAZIER)) {
                for (var flame : lit) if (id.equals(BRAZIER + flame.id())) showBowl(player, level, fixture.pos(), true);
            } else if (id.startsWith(CARVING) && read.contains(id.substring(CARVING.length())))
                shown(site, player, id.substring(CARVING.length())).ifPresent(hand -> showCarving(player, level, fixture.pos(), hand));
        }
    }

    /** The side a console is used from, if it stands there and its chunk is loaded. */
    private static Optional<Direction> front(ServerLevel level, BlockPos console) {
        if (!level.isLoaded(console) || !level.getBlockState(console).hasProperty(BlockStateProperties.ORIENTATION)) return Optional.empty();
        return Optional.of(level.getBlockState(console).getValue(BlockStateProperties.ORIENTATION).front()).filter(front -> front.getAxis().isHorizontal());
    }

    private static Optional<BlockPos> bowl(ServerLevel level, BlockPos console) {
        return front(level, console).map(front -> console.relative(front.getOpposite(), BOWL_AWAY).above(BOWL_UP)).filter(level::isLoaded);
    }

    /** Sends one player a brazier's flames: orange once they have lit it, and the cold blue the world keeps when they have not. */
    private static void showBowl(ServerPlayer player, ServerLevel level, BlockPos console, boolean lit) {
        bowl(level, console).ifPresent(middle -> {
            for (int x = -BOWL; x <= BOWL; x++) {
                for (int z = -BOWL; z <= BOWL; z++) {
                    var at = middle.offset(x, 0, z);
                    if (!level.isLoaded(at)) continue;
                    send(player, level, at.below(), lit ? Blocks.MAGMA_BLOCK : null);
                    send(player, level, at, lit ? Blocks.FIRE : null);
                }
            }
        });
    }

    /** Colours a tablet for one player: the flame that gives on the left of the arrow, the one that takes on the right. */
    private static void showCarving(ServerPlayer player, ServerLevel level, BlockPos console, HandOff hand) {
        front(level, console).ifPresent(front -> {
            var tablet = console.relative(front.getOpposite());
            Direction right = front.getCounterClockWise();         // the user looks against the console's front: this is their right hand
            for (int u = 3; u <= 4; u++) {
                for (int y = 2; y <= 4; y++) {
                    send(player, level, tablet.relative(right, -u).above(y), colour(hand.from()));
                    send(player, level, tablet.relative(right, u).above(y), colour(hand.to()));
                }
            }
        });
    }

    /** The colours the four pillars wear too (tools/expeditions/cinder_colosseum.py). */
    private static Block colour(Flame flame) {
        return switch (flame) {
            case EMBER -> Blocks.ORANGE_CONCRETE;
            case TIDE -> Blocks.LIGHT_BLUE_CONCRETE;
            case LEAF -> Blocks.LIME_CONCRETE;
            case SPARK -> Blocks.YELLOW_CONCRETE;
        };
    }

    /** One block as this player should see it; {@code null} for what is really there. */
    private static void send(ServerPlayer player, ServerLevel level, BlockPos at, Block block) {
        if (level.isLoaded(at)) player.connection.send(new ClientboundBlockUpdatePacket(at, block == null ? level.getBlockState(at) : block.defaultBlockState()));
    }

    @Override
    List<String> answer(String site, UUID player) {
        return CinderColosseum.order(site, player).stream().map(Enum::name).toList();
    }
}
