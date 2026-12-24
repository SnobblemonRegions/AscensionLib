package com.ascensionlib.expedition;

import com.ascensionlib.expedition.ExpeditionRecords.Visit;
import com.ascensionlib.expedition.Expeditions.Site;
import com.ascensionlib.expedition.Expeditions.Thing;
import com.ascensionlib.laboratory.GarrisonRuntime;
import com.cobbleascend.domain.v1.DragonsRest;
import com.cobbleascend.domain.v1.DragonsRest.Bones;
import com.cobbleascend.domain.v1.DragonsRest.Note;
import com.cobbleascend.domain.v1.DragonsRest.Rib;
import com.cobbleascend.domain.v1.Expedition;
import com.cobbleascend.domain.v1.Garrison.Marker;
import com.cobbleascend.domain.v1.Garrison.Rank;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** The Dragon's Rest: Professor Odell, the poachers and their two foremen, three field notes, four ribs and their gaps, and Boss Varga. */
final class DragonsRestVenue extends Venue {
    private static final String PROFESSOR = "prof", FOLK = "folk_", NOTE = "note_", RIB = "rib_", GAP = "gap_", ASKED = "asked_prof";
    /** What a missing rib and a dark eye are made of in the world, and how far from its gap's console a rib may be (tools/expeditions/dragons_rest.py). */
    private static final int RIB_LIGHT = 10, EYE_LIGHT = 11, GAP_BACK = 11, GAP_SIDE = 3, GAP_UP = 18;
    /** The eyes, seen from the vault: they are in the skull above it. */
    private static final int EYE_AWAY = 14, EYE_LOW = 14, EYE_HIGH = 21;

    DragonsRestVenue() {
        super(DragonsRest.EXPEDITION, List.of(
                new Person(1, "", new Marker(Rank.GRUNT, false), "", "Poacher", "rest_grunt", "rest_poacher", false, false),
                new Person(5, "", new Marker(Rank.GRUNT, true), "", "Poacher", "rest_grunt", "rest_poacher", false, false),
                new Person(2, DragonsRest.CAMP, new Marker(Rank.LIEUTENANT, false), "", "Trapper Thorne", "rest_thorne", "rest_thorne", false, false),
                new Person(4, DragonsRest.PIT, new Marker(Rank.LIEUTENANT, false), "", "Digger Gall", "rest_gall", "rest_gall", false, false),
                new Person(3, Expedition.LEAD, new Marker(Rank.HEAD, false), "", "Boss Varga", "rest_head", "rest_varga", false, true),
                new Person(6, PROFESSOR, new Marker(Rank.GRUNT, false), "Professor Odell", "Professor Odell", "rest_folk", "rest_professor", true, false)));
    }

    @Override
    public String shout(Person person, int pick) {
        return switch (person.post()) {
            case DragonsRest.CAMP -> new String[] {"Another one for my nets! Hold still.", "Nobody leaves my camp with anything. Not even you."}[pick];
            case DragonsRest.PIT -> new String[] {"Get out of my pit! These bones are sold already!", "I dig, you fall in. That is how this goes."}[pick];
            case Expedition.LEAD -> new String[] {"You put it back together? Then I sell it whole. After I am done with you.", "Look at those eyes burn. It woke up to watch you lose!"}[pick];
            default -> new String[] {"Hey! This dig is ours!", "Hands off the bones!"}[pick];
        };
    }

    @Override public String waits(Person person) { return "Run along. I battle people who got past my foremen and made this heap of bones look like a dragon. You did neither."; }
    @Override public String tooEarly(Person person) { return "Lucky punch. My foremen still dig, or the dragon still lies in pieces. It counts for nothing."; }

    @Override
    public String yields(Person person) {
        return switch (person.post()) {
            case DragonsRest.CAMP -> "My best nets, torn to rags. Take the camp, take it.";
            case DragonsRest.PIT -> "I quit. The old bones can stay in the ground for all I care.";
            default -> "Keep your dragon! The vault is in its throat. I am not going back in there.";
        };
    }

    // ------------------------------------------------------------------ where a player is
    /** With both foremen beaten, nobody pays the poachers any more. */
    @Override
    boolean standsDown(Visit visit) {
        return super.standsDown(visit) || visit.beaten.contains(DragonsRest.CAMP) && visit.beaten.contains(DragonsRest.PIT);
    }

    static Bones bones(Visit visit) { return Bones.load(visit.dials); }

    private boolean whole(Visit visit) { return expedition().finished(expedition().step(DragonsRest.SKELETON), visit.progress); }

    @Override
    String tracker(Visit visit) {
        if (!expedition().current(visit.progress).map(Expedition.Step::id).orElse("").equals(DragonsRest.SKELETON)) return super.tracker(visit);
        var bones = bones(visit);
        if (bones.full()) return "Ribs in the wrong gaps: swap them";
        return bones.hand().map(rib -> "Carry the " + rib.title() + " to a gap").orElseGet(() -> super.tracker(visit)) + " " + bones.set().size() + "/" + DragonsRest.GAPS;
    }

    @Override
    Optional<String[]> mark(String thing) {
        if (thing.startsWith(NOTE)) return Optional.of(new String[] {DragonsRest.NOTES, thing.substring(NOTE.length())});
        return thing.startsWith(RIB) || thing.startsWith(GAP) ? Optional.of(new String[] {DragonsRest.SKELETON, Expedition.DONE}) : Optional.empty();
    }

    @Override
    boolean wants(Visit visit, Thing thing) {
        if (thing.id().equals(FOLK + PROFESSOR)) return visit.progress.marks().isEmpty() && !visit.notes.contains(ASKED);
        boolean crate = thing.id().startsWith(RIB), gap = thing.id().startsWith(GAP);
        if (!crate && !gap) return super.wants(visit, thing);
        if (!super.wants(visit, thing) || !expedition().finished(expedition().step(DragonsRest.NOTES), visit.progress)) return false;
        var bones = bones(visit);
        if (crate) return bones.hand().isEmpty() && Rib.of(thing.id().substring(RIB.length())).filter(rib -> !bones.set().containsValue(rib)).isPresent();
        // a gap calls for the rib in hand; with every gap filled and the dragon still in pieces, all of them do
        return bones.full() || bones.hand().isPresent() && !bones.set().containsKey(number(thing));
    }

    private static int number(Thing gap) { return Integer.parseInt(gap.id().substring(GAP.length())); }

    // ------------------------------------------------------------------ doing things
    @Override
    void use(ServerPlayer player, ServerLevel level, BlockPos pos, Site site, Visit visit, Thing thing) {
        if (thing.id().equals(FOLK + PROFESSOR)) talk(player, level, site, visit);
        else if (thing.id().startsWith(NOTE)) read(player, site, thing.id().substring(NOTE.length()));
        else if (thing.id().startsWith(RIB)) Rib.of(thing.id().substring(RIB.length())).ifPresent(rib -> take(player, level, site, visit, rib));
        else if (thing.id().startsWith(GAP)) fit(player, level, pos, site, visit, number(thing));
    }

    /** The professor knows what is left to do, and remembers every note this player has read. */
    private void talk(ServerPlayer player, ServerLevel level, Site site, Visit visit) {
        GarrisonRuntime.ensurePost(level, site.key(), PROFESSOR);
        GarrisonRuntime.turnTo(site.key(), PROFESSOR, player);
        if (visit.notes.add(ASKED)) {
            ExpeditionRecords.get(player.server).setDirty();
            speak(player, "You there, trainer! I am Professor Odell. This dragon is my life's work, and poachers are selling it bone by bone!");
            aside(player, "Trapper Thorne runs their camp between the ribs, Digger Gall the pit on the right. Beat both, and the rest give up.");
            aside(player, "Four ribs are packed in crates already. My three field notes say where each one sat. The first is right here.");
        } else if (expedition().complete(visit.progress)) speak(player, "It is whole again, and it is safe. Come back whenever you like, my friend.");
        else if (visit.beaten.contains(Expedition.LEAD)) speak(player, "Varga ran past me like a scared Rattata! The vault is in the dragon's throat. Straight through the jaws.");
        else if (whole(visit)) speak(player, visit.beaten.contains(DragonsRest.CAMP) && visit.beaten.contains(DragonsRest.PIT)
                ? "Its eyes are burning! In thirty years I have never... Go, throw Boss Varga out of its mouth!" : "The dragon is whole! But Varga will not face you while a foreman still stands.");
        else {
            var read = read(site, player.getUUID(), visit);
            if (read.isEmpty()) speak(player, "One note is right here. One is in the camp between the ribs, one on the platform beside the neck.");
            else {
                speak(player, "I remember what you read. From the skull to the tail...");
                for (var note : read) aside(player, "..." + note.text() + ".");
                aside(player, "Gap 1 is nearest the skull. The Pale Rib is under the tail, the Red Rib past the camp, the Burnt Rib in the pit, the Amber Rib by the left claw.");
            }
        }
        for (var post : List.of(DragonsRest.CAMP, DragonsRest.PIT)) if (!visit.beaten.contains(post)) GarrisonRuntime.ensurePost(level, site.key(), post);
        ExpeditionRuntime.sound(player, SoundEvents.VILLAGER_AMBIENT, 0.7f, 0.8f);
    }

    private static void speak(ServerPlayer player, String text) {
        player.sendSystemMessage(Component.literal("[Professor Odell] ").withStyle(ChatFormatting.AQUA).append(Component.literal(text).withStyle(ChatFormatting.WHITE)));
    }

    private static void aside(ServerPlayer player, String text) { player.sendSystemMessage(Component.literal(" " + text).withStyle(ChatFormatting.GRAY)); }

    private static List<Note> read(Site site, UUID player, Visit visit) {
        var notes = DragonsRest.notes(site.key(), player);
        var out = new ArrayList<Note>();
        for (int i = 0; i < notes.size(); i++) if (visit.progress.of(DragonsRest.NOTES).contains(String.valueOf(i + 1))) out.add(notes.get(i));
        return out;
    }

    private static void read(ServerPlayer player, Site site, String number) {
        var notes = DragonsRest.notes(site.key(), player.getUUID());
        for (int i = 0; i < notes.size(); i++) {
            if (!number.equals(String.valueOf(i + 1))) continue;
            ExpeditionRuntime.say(player, site, "Field note " + number + ": " + notes.get(i).text() + ".");
            ExpeditionRuntime.sound(player, SoundEvents.BOOK_PAGE_TURN, 1.0f, 0.9f);
            ExpeditionRuntime.report(player, site, DragonsRest.NOTES, number);
        }
    }

    private void keep(ServerPlayer player, Visit visit, Bones bones) {
        visit.dials = new ArrayList<>(bones.save());
        ExpeditionRecords.get(player.server).setDirty();
        ExpeditionRuntime.moved(player);
    }

    private void take(ServerPlayer player, ServerLevel level, Site site, Visit visit, Rib rib) {
        var bones = bones(visit);
        if (whole(visit)) {
            ExpeditionRuntime.tell(player, "An empty crate. The " + rib.title() + " is back in the dragon.", ChatFormatting.GRAY);
            return;
        }
        if (bones.hand().equals(Optional.of(rib))) {
            ExpeditionRuntime.tell(player, "You carry the " + rib.title() + " already. Take it to one of the four gaps in the left row of ribs.", ChatFormatting.GRAY);
            return;
        }
        for (var entry : bones.set().entrySet()) {
            if (entry.getValue() != rib) continue;
            ExpeditionRuntime.tell(player, "The " + rib.title() + " sits in gap " + entry.getKey() + ". You can take it out there.", ChatFormatting.GRAY);
            return;
        }
        var back = bones.hand();
        keep(player, visit, bones.take(rib));
        draw(player, level, site, visit);
        ExpeditionRuntime.tell(player, "You lift the " + rib.title() + " out of its crate." + back.map(old -> " The " + old.title() + " goes back to its own.").orElse(" Take it to a gap in the left row of ribs."), ChatFormatting.GOLD);
        ExpeditionRuntime.sound(player, SoundEvents.BONE_BLOCK_BREAK, 1.0f, 0.8f);
    }

    private void fit(ServerPlayer player, ServerLevel level, BlockPos pos, Site site, Visit visit, int gap) {
        if (whole(visit)) {
            if (!visit.beaten.contains(Expedition.LEAD)) GarrisonRuntime.ensurePost(level, site.key(), Expedition.LEAD);
            ExpeditionRuntime.tell(player, "The rib sits where it always belonged.", ChatFormatting.GRAY);
            return;
        }
        var before = bones(visit);
        if (before.hand().isEmpty() && !before.set().containsKey(gap)) {
            ExpeditionRuntime.refuse(player, "A rib is missing here. Four crates hold one rib each: take one out and bring it here.");
            return;
        }
        var bones = before.swap(gap);
        keep(player, visit, bones);
        draw(player, level, site, visit);
        var in = Optional.ofNullable(bones.set().get(gap));
        ExpeditionRuntime.sound(player, in.isPresent() ? SoundEvents.BONE_BLOCK_PLACE : SoundEvents.BONE_BLOCK_BREAK, 1.0f, 0.6f);
        if (bones.right(DragonsRest.order(site.key(), player.getUUID()))) {
            for (var eye : eyes(player, level, site)) level.sendParticles(player, ParticleTypes.SOUL_FIRE_FLAME, true, eye.getX() + 0.5, eye.getY() + 0.5, eye.getZ() + 0.5, 6, 0.4, 0.4, 0.4, 0.05);
            ExpeditionRuntime.say(player, site, "The last rib slides home. The dragon is whole again, and a light wakes in its eyes.");
            ExpeditionRuntime.sound(player, SoundEvents.ENDER_DRAGON_GROWL, 0.6f, 0.6f);
            ExpeditionRuntime.report(player, site, DragonsRest.SKELETON, Expedition.DONE);
            draw(player, level, site, visit);
        } else if (bones.full()) {
            ExpeditionRuntime.say(player, site, "All four ribs are in, but they do not hold. Some sit in the wrong gap: take one out and swap it.");
        } else ExpeditionRuntime.tell(player, in.map(rib -> "The " + rib.title() + " sits in gap " + gap + "." + bones.hand().map(out -> " You take out the " + out.title() + ".").orElse(""))
                .orElseGet(() -> "You take the " + bones.hand().orElseThrow().title() + " out of gap " + gap + "."), ChatFormatting.GOLD);
    }

    @Override
    void beaten(ServerPlayer player, Site site, String post) {
        ExpeditionRuntime.report(player, site, DragonsRest.GANG, post);
    }

    // ------------------------------------------------------------------ what only this player sees
    @Override
    void draw(ServerPlayer player, ServerLevel level, Site site, Visit visit) {
        if (visit.dials.isEmpty() && !whole(visit)) return;
        // whoever solves it has the ribs in their gaps in the save as well: nothing else is asked here
        var bones = bones(visit);
        for (var fixture : ExpeditionRecords.get(player.server).fixtures(site.key()).values()) {
            var id = fixture.table().substring(fixture.table().lastIndexOf('/') + 1);
            if (id.startsWith(GAP)) showRib(player, level, fixture.pos(), Optional.ofNullable(bones.set().get(Integer.parseInt(id.substring(GAP.length())))));
            else if (id.startsWith(RIB)) Rib.of(id.substring(RIB.length())).ifPresent(rib -> unpack(player, level, fixture.pos(), bones.set().containsValue(rib) || bones.hand().equals(Optional.of(rib))));
        }
        if (whole(visit)) for (var eye : eyes(player, level, site)) send(player, level, eye, Blocks.PEARLESCENT_FROGLIGHT);
    }

    /** A gap as one player sees it: the rib they put there in its own colour, or nothing. */
    private static void showRib(ServerPlayer player, ServerLevel level, BlockPos console, Optional<Rib> rib) {
        front(level, console).ifPresent(front -> {
            var aside = front.getClockWise();
            var near = console.relative(aside, GAP_SIDE);
            var far = console.relative(front.getOpposite(), GAP_BACK).relative(aside, -GAP_SIDE).above(GAP_UP);
            for (var at : lights(level, near, far, RIB_LIGHT)) send(player, level, at, rib.map(DragonsRestVenue::block).orElse(null));
        });
    }

    /** The rib is gone from its crate for whoever has it: planks where its colour was. */
    private static void unpack(ServerPlayer player, ServerLevel level, BlockPos console, boolean empty) {
        front(level, console).ifPresent(front -> {
            for (int back = 1; back <= 3; back++)
                for (int up = 1; up <= 2; up++)
                    send(player, level, console.relative(front.getOpposite(), back).above(up), empty ? up == 1 ? Blocks.BARREL : Blocks.SPRUCE_SLAB : null);
        });
    }

    private static List<BlockPos> eyes(ServerPlayer player, ServerLevel level, Site site) {
        for (var fixture : ExpeditionRecords.get(player.server).fixtures(site.key()).values())
            if (fixture.table().endsWith("/" + Expedition.VAULT))
                return lights(level, fixture.pos().offset(-EYE_AWAY, EYE_LOW, -EYE_AWAY), fixture.pos().offset(EYE_AWAY, EYE_HIGH, EYE_AWAY), EYE_LIGHT);
        return List.of();
    }

    /** The colours the crates wear too (tools/expeditions/dragons_rest.py). */
    private static Block block(Rib rib) {
        return switch (rib) {
            case PALE -> Blocks.SMOOTH_QUARTZ;
            case BURNT -> Blocks.COAL_BLOCK;
            case AMBER -> Blocks.HONEYCOMB_BLOCK;
            case RED -> Blocks.RED_TERRACOTTA;
        };
    }

    @Override
    List<String> answer(String site, UUID player) { return DragonsRest.order(site, player).stream().map(Rib::id).toList(); }
}
