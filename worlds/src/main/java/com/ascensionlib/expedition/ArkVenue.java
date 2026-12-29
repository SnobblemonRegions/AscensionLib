package com.ascensionlib.expedition;

import com.ascensionlib.expedition.ExpeditionRecords.Visit;
import com.ascensionlib.expedition.Expeditions.Site;
import com.ascensionlib.expedition.Expeditions.Thing;
import com.ascensionlib.laboratory.GarrisonRuntime;
import com.cobbleascend.domain.v1.Expedition;
import com.cobbleascend.domain.v1.Garrison.Marker;
import com.cobbleascend.domain.v1.Garrison.Rank;
import com.cobbleascend.domain.v1.LostArk;
import com.cobbleascend.domain.v1.LostArk.Crate;
import com.cobbleascend.domain.v1.LostArk.Page;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.block.Blocks;

/** The Lost Ark: First Mate Marin, the pirates and their two mates, three pages of a log, twelve crates, and Captain Sable. */
final class ArkVenue extends Venue {
    private static final String MATE = "mate", FOLK = "folk_", PAGE = "log_", CRATE = "crate_", ASKED = "asked_mate";

    ArkVenue() {
        super(LostArk.EXPEDITION, List.of(
                new Person(1, "", new Marker(Rank.GRUNT, false), "", "Sky Pirate", "ark_grunt", "ark_pirate", false, false),
                new Person(5, "", new Marker(Rank.GRUNT, true), "", "Sky Pirate", "ark_grunt", "ark_pirate", false, false),
                new Person(2, LostArk.DECK, new Marker(Rank.LIEUTENANT, false), "", "Boatswain Brine", "ark_brine", "ark_brine", false, false),
                new Person(4, LostArk.HOLD, new Marker(Rank.LIEUTENANT, false), "", "Gunner Flint", "ark_flint", "ark_flint", false, false),
                new Person(3, Expedition.LEAD, new Marker(Rank.HEAD, false), "", "Captain Sable", "ark_head", "ark_captain", false, true),
                new Person(6, MATE, new Marker(Rank.GRUNT, false), "Marin", "Marin", "ark_folk", "ark_mate", true, false)));
    }

    @Override
    public String shout(Person person, int pick) {
        return switch (person.post()) {
            case LostArk.DECK -> new String[] {"All hands! We have a stowaway on deck!", "This deck is scrubbed for pirates only. Off with you!"}[pick];
            case LostArk.HOLD -> new String[] {"Paws off the cargo! It is ours, all of it!", "You came in through my hole. Now you go out through it!"}[pick];
            case Expedition.LEAD -> new String[] {"You have the key? Weeks I looked for that key! Hand it over!", "Both my mates, and the key too. You would make a fine pirate. Shame."}[pick];
            default -> new String[] {"Intruder! Over the rail with them!", "This is our ship now, landlubber!"}[pick];
        };
    }

    @Override public String waits(Person person) { return "A visitor? Come back when you have beaten my mates and found the captain's key. Until then you bore me."; }
    @Override public String tooEarly(Person person) { return "Cute. But my mates still stand, or the key is still lost. That was only a warm-up."; }

    @Override
    public String yields(Person person) {
        return switch (person.post()) {
            case LostArk.DECK -> "Belay that! The deck is yours. The captain will have my hat for this.";
            case LostArk.HOLD -> "Fine, take the hold! We never found anything in these crates anyway.";
            default -> "Keep your ship, then. The strongroom is under my boots. We never got it open.";
        };
    }

    // ------------------------------------------------------------------ where a player is
    /** With both mates beaten, the pirates have nobody to give them orders. */
    @Override
    boolean standsDown(Visit visit) {
        return super.standsDown(visit) || visit.beaten.contains(LostArk.DECK) && visit.beaten.contains(LostArk.HOLD);
    }

    /** The crates this player has looked into, wrong ones and right. */
    static List<Crate> opened(Visit visit) {
        return visit.dials.stream().map(Crate::of).flatMap(Optional::stream).distinct().toList();
    }

    @Override
    Optional<String[]> mark(String thing) {
        if (thing.startsWith(PAGE)) return Optional.of(new String[] {LostArk.LOG, thing.substring(PAGE.length())});
        return thing.startsWith(CRATE) ? Optional.of(new String[] {LostArk.KEY, Expedition.DONE}) : Optional.empty();
    }

    @Override
    boolean wants(Visit visit, Thing thing) {
        if (thing.id().equals(FOLK + MATE)) return visit.progress.marks().isEmpty() && !visit.notes.contains(ASKED);
        return super.wants(visit, thing) && opened(visit).stream().noneMatch(crate -> thing.id().equals(CRATE + crate.id()));
    }

    // ------------------------------------------------------------------ doing things
    @Override
    void use(ServerPlayer player, ServerLevel level, BlockPos pos, Site site, Visit visit, Thing thing) {
        if (thing.id().equals(FOLK + MATE)) talk(player, level, site, visit);
        else if (thing.id().startsWith(PAGE)) read(player, site, visit, thing.id().substring(PAGE.length()));
        else if (thing.id().startsWith(CRATE)) Crate.of(thing.id().substring(CRATE.length())).ifPresent(crate -> open(player, level, pos, site, visit, crate));
    }

    /** Marin knows what is left to do, and remembers every page this player has read. */
    private void talk(ServerPlayer player, ServerLevel level, Site site, Visit visit) {
        GarrisonRuntime.ensurePost(level, site.key(), MATE);
        GarrisonRuntime.turnTo(site.key(), MATE, player);
        if (visit.notes.add(ASKED)) {
            ExpeditionRecords.get(player.server).setDirty();
            speak(player, "Thank the stars, a trainer! I am Marin, first mate of the Ark. Sky pirates threw us off our own ship.");
            aside(player, "Two mates give their orders: Gunner Flint in the hold and Boatswain Brine on deck. Beat them, and the rest lose heart.");
            aside(player, "Our captain hid the strongroom key in the cargo and wrote it in the log. I saved one page. It is right here.");
        } else if (expedition().complete(visit.progress)) speak(player, "You won her back! There will always be a hammock for you on the Ark.");
        else if (visit.beaten.contains(Expedition.LEAD)) speak(player, "Sable is beaten! The strongroom is under the wheelhouse: take the stairs in the corner.");
        else if (expedition().finished(expedition().step(LostArk.KEY), visit.progress)) speak(player, visit.beaten.contains(LostArk.DECK) && visit.beaten.contains(LostArk.HOLD)
                ? "You have the key! Now show Captain Sable who the Ark belongs to. The wheelhouse, at the stern." : "You have the key! But Sable still has a mate standing.");
        else {
            var read = read(site, player.getUUID(), visit);
            if (read.isEmpty()) speak(player, "One page of the log is right here. One is in the crew's cabin at the end of the hold, one in the cabin at the bow.");
            else {
                speak(player, "I remember what you read. The key is in a crate...");
                for (var page : read) aside(player, "..." + clue(page) + ".");
                if (read.size() == LostArk.pages(site.key(), player.getUUID()).size()) aside(player, "Only one crate in the hold fits all of that.");
            }
        }
        for (var post : List.of(LostArk.DECK, LostArk.HOLD)) if (!visit.beaten.contains(post)) GarrisonRuntime.ensurePost(level, site.key(), post);
        ExpeditionRuntime.sound(player, SoundEvents.VILLAGER_AMBIENT, 0.7f, 1.2f);
    }

    private static void speak(ServerPlayer player, String text) {
        player.sendSystemMessage(Component.literal("[Marin] ").withStyle(ChatFormatting.AQUA).append(Component.literal(text).withStyle(ChatFormatting.WHITE)));
    }

    private static void aside(ServerPlayer player, String text) { player.sendSystemMessage(Component.literal(" " + text).withStyle(ChatFormatting.GRAY)); }

    private static List<Page> read(Site site, UUID player, Visit visit) {
        var pages = LostArk.pages(site.key(), player);
        var out = new ArrayList<Page>();
        for (int i = 0; i < pages.size(); i++) if (visit.progress.of(LostArk.LOG).contains(String.valueOf(i + 1))) out.add(pages.get(i));
        return out;
    }

    /** "under a red cloth", "not with the fruit, and not with the honey". */
    static String clue(Page page) {
        return page.cloth().map(cloth -> "under a " + cloth.id() + " cloth").orElseGet(() -> page.not().stream().map(cargo -> "not with the " + cargo.id()).collect(Collectors.joining(", and ")));
    }

    private void read(ServerPlayer player, Site site, Visit visit, String number) {
        var pages = LostArk.pages(site.key(), player.getUUID());
        for (int i = 0; i < pages.size(); i++) {
            if (!number.equals(String.valueOf(i + 1))) continue;
            var page = pages.get(i);
            ExpeditionRuntime.say(player, site, "Captain's log: \"" + (page.cloth().isPresent() ? "I put the key " + clue(page) + "." : "The key is " + clue(page) + (page.not().size() > 1 ? ". They would look there first." : ". I moved it.")) + "\"");
            ExpeditionRuntime.sound(player, SoundEvents.BOOK_PAGE_TURN, 1.0f, 0.9f);
            ExpeditionRuntime.report(player, site, LostArk.LOG, number);
        }
    }

    private void open(ServerPlayer player, ServerLevel level, BlockPos pos, Site site, Visit visit, Crate crate) {
        var step = expedition().step(LostArk.KEY);
        var name = "the " + crate.cargo().id() + " under the " + crate.cloth().id() + " cloth";
        var answer = LostArk.answer(site.key(), player.getUUID());
        if (expedition().finished(step, visit.progress)) {
            if (!visit.beaten.contains(Expedition.LEAD)) GarrisonRuntime.ensurePost(level, site.key(), Expedition.LEAD);
            ExpeditionRuntime.tell(player, crate.equals(answer) ? "This is where the key was." : "Nothing but " + crate.cargo().id() + ". You have the key already.", ChatFormatting.GRAY);
            return;
        }
        var missing = expedition().missing(step, visit.progress);
        if (missing.isPresent()) {
            ExpeditionRuntime.refuse(player, "Twelve crates, and one holds the key. " + ExpeditionRuntime.progressOf(site, visit, missing.get()) + ".");
            return;
        }
        if (opened(visit).contains(crate)) {
            ExpeditionRuntime.tell(player, "You have looked through " + name + ". No key.", ChatFormatting.GRAY);
            return;
        }
        visit.dials.add(crate.id());
        ExpeditionRecords.get(player.server).setDirty();
        ExpeditionRuntime.moved(player);
        uncover(player, level, pos);
        ExpeditionRuntime.sound(player, SoundEvents.BARREL_OPEN, 1.0f, 0.9f);
        if (!crate.equals(answer)) {
            level.sendParticles(player, ParticleTypes.POOF, true, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, 10, 0.3, 0.3, 0.3, 0.02);
            ExpeditionRuntime.tell(player, "Only " + crate.cargo().id() + ". Read the pages again: Marin remembers them.", ChatFormatting.YELLOW);
            return;
        }
        ExpeditionRuntime.say(player, site, "The captain's key! It was hidden in " + name + ".");
        level.sendParticles(player, ParticleTypes.HAPPY_VILLAGER, true, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, 20, 0.5, 0.5, 0.5, 0.0);
        ExpeditionRuntime.sound(player, SoundEvents.ARMOR_EQUIP_CHAIN.value(), 1.0f, 1.4f);
        ExpeditionRuntime.report(player, site, LostArk.KEY, Expedition.DONE);
    }

    @Override
    void beaten(ServerPlayer player, Site site, String post) {
        ExpeditionRuntime.report(player, site, LostArk.CREW, post);
    }

    // ------------------------------------------------------------------ what only this player sees
    @Override
    void draw(ServerPlayer player, ServerLevel level, Site site, Visit visit) {
        var opened = opened(visit);
        if (opened.isEmpty()) return;
        for (var fixture : ExpeditionRecords.get(player.server).fixtures(site.key()).values())
            for (var crate : opened) if (fixture.table().endsWith("/" + CRATE + crate.id())) uncover(player, level, fixture.pos());
    }

    /** The cloth comes off a crate this player has looked into; everybody else still sees it (tools/expeditions/lost_ark.py, crate). */
    private static void uncover(ServerPlayer player, ServerLevel level, BlockPos console) {
        front(level, console).ifPresent(front -> {
            var aside = front.getClockWise();
            for (int back = 1; back <= 2; back++) {
                for (int side = -1; side <= 1; side++) {
                    var at = console.relative(front.getOpposite(), back).relative(aside, side);
                    if (side != 0) send(player, level, at.above(), Blocks.SPRUCE_PLANKS);
                    send(player, level, at.above(2), side == 0 ? Blocks.BARREL : Blocks.SPRUCE_SLAB);
                }
            }
        });
    }

    @Override
    List<String> answer(String site, UUID player) { return List.of(LostArk.answer(site, player).id()); }
}
