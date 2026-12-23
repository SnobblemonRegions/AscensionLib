package com.ascensionlib.expedition;

import com.ascensionlib.expedition.ExpeditionRecords.Visit;
import com.ascensionlib.expedition.Expeditions.Site;
import com.ascensionlib.expedition.Expeditions.Thing;
import com.ascensionlib.laboratory.GarrisonRuntime;
import com.cobbleascend.domain.v1.Expedition;
import com.cobbleascend.domain.v1.Garrison.Marker;
import com.cobbleascend.domain.v1.Garrison.Rank;
import com.cobbleascend.domain.v1.HollowMoon;
import com.cobbleascend.domain.v1.HollowMoon.Folk;
import com.cobbleascend.domain.v1.HollowMoon.Light;
import com.cobbleascend.domain.v1.HollowMoon.Phase;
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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** The Hollow Moon: three townsfolk with a wish each, two raider captains, four lights in the lake, and Guardian Selene. */
final class MoonVenue extends Venue {
    private static final String FOLK = "folk_", LIGHT = "light_", BASKET = "cleffa_", ASKED = "asked_";
    /** Where a light's disc stands from its console: this far towards the lake, and its middle this far up (tools/expeditions/hollow_moon.py). */
    private static final int DISC_AWAY = 5, DISC_UP = 3;

    MoonVenue() {
        super(HollowMoon.EXPEDITION, List.of(
                new Person(1, "", new Marker(Rank.GRUNT, false), "", "Raider", "moon_grunt", "moon_raider", false, false),
                new Person(5, "", new Marker(Rank.GRUNT, true), "", "Raider", "moon_grunt", "moon_raider", false, false),
                new Person(2, HollowMoon.CAMP, new Marker(Rank.LIEUTENANT, false), "", "Raider Captain", "moon_lieutenant", "moon_captain", false, false),
                new Person(4, HollowMoon.MINE, new Marker(Rank.LIEUTENANT, false), "", "Raider Captain", "moon_lieutenant", "moon_captain", false, false),
                new Person(3, Expedition.LEAD, new Marker(Rank.HEAD, false), "", "Guardian Selene", "moon_head", "moon_guardian", false, true),
                folk(6, Folk.BAKER), folk(7, Folk.LAMPLIGHTER), folk(8, Folk.CHILD)));
    }

    private static Person folk(int level, Folk who) {
        return new Person(level, who.id(), new Marker(Rank.GRUNT, false), who.title(), who.title(), "moon_folk", "moon_" + who.id(), true, false);
    }

    @Override
    public String shout(Person person, int pick) {
        return switch (person.marker().rank()) {
            case GRUNT -> new String[] {"This moon is ours now! Turn around!", "Hey! Hands where I can see them, tourist!"}[pick];
            case LIEUTENANT -> person.post().equals(HollowMoon.MINE) ? new String[] {"These stones are mine. So is the oil. So is your wallet, soon.", "You came all the way down here for a can of oil?"}[pick]
                    : new String[] {"The baker sent you? How sweet. The key stays here.", "One more step and you join the dig."}[pick];
            case HEAD -> new String[] {"You lit the lake for them. Now show me you can keep it safe.", "The moon is awake, and so am I. Come, trainer."}[pick];
        };
    }

    @Override public String waits(Person person) { return "The moon sleeps, and I guard its sleep. Wake the four lights of the lake, and come back to me."; }
    @Override public String tooEarly(Person person) { return "A fine battle. But the lake is still dark. Wake its lights, and face me again."; }

    @Override
    public String yields(Person person) {
        return switch (person.post()) {
            case HollowMoon.CAMP -> "Take the stupid key! Her bread is not worth this.";
            case HollowMoon.MINE -> "Keep your oil! We were running out of moon to dig anyway.";
            default -> "The moon is in good hands. The Ball is open to you.";
        };
    }

    // ------------------------------------------------------------------ where a player is with whom
    private static Optional<Folk> folk(String post) {
        for (var who : Folk.values()) if (who.id().equals(post)) return Optional.of(who);
        return Optional.empty();
    }

    private static int cleffa(Visit visit) {
        return (int) visit.notes.stream().filter(note -> note.startsWith(BASKET)).count();
    }

    private static boolean granted(Visit visit, Folk who) { return who.granted(visit.beaten, cleffa(visit)); }

    private static boolean helped(Visit visit, Folk who) { return visit.progress.of(HollowMoon.TOWN).contains(who.id()); }

    static List<Phase> lights(Visit visit) {
        var out = new ArrayList<Phase>();
        for (int i = 0; i < Light.values().length; i++) {
            var phase = Phase.NEW;
            try {
                if (i < visit.dials.size()) phase = Phase.valueOf(visit.dials.get(i));
            } catch (IllegalArgumentException unknown) {
                // that light goes back to the new moon
            }
            out.add(phase);
        }
        return out;
    }

    /** With the captains gone, their raiders have nobody to answer to. */
    @Override
    boolean standsDown(Visit visit) {
        return super.standsDown(visit) || visit.beaten.contains(HollowMoon.CAMP) && visit.beaten.contains(HollowMoon.MINE);
    }

    @Override
    String tracker(Visit visit) {
        if (expedition().finished(expedition().step(HollowMoon.TOWN), visit.progress)) return super.tracker(visit);
        for (var who : Folk.values())
            if (granted(visit, who) && !helped(visit, who) && visit.notes.contains(ASKED + who.id()))
                return "Go back to " + who.title() + " " + visit.progress.of(HollowMoon.TOWN).size() + "/" + Folk.values().length;
        return super.tracker(visit);
    }

    @Override
    Optional<String[]> mark(String thing) {
        if (thing.startsWith(FOLK)) return Optional.of(new String[] {HollowMoon.TOWN, thing.substring(FOLK.length())});
        return thing.startsWith(LIGHT) ? Optional.of(new String[] {HollowMoon.LIGHTS, Expedition.DONE}) : Optional.empty();
    }

    @Override
    boolean wants(Visit visit, Thing thing) {
        if (thing.id().startsWith(BASKET)) return !helped(visit, Folk.CHILD) && !visit.notes.contains(thing.id());
        var who = thing.id().startsWith(FOLK) ? folk(thing.id().substring(FOLK.length())) : Optional.<Folk>empty();
        if (who.isPresent()) return !helped(visit, who.get()) && (granted(visit, who.get()) || !visit.notes.contains(ASKED + who.get().id()));
        return super.wants(visit, thing);
    }

    // ------------------------------------------------------------------ doing things
    @Override
    void use(ServerPlayer player, ServerLevel level, BlockPos pos, Site site, Visit visit, Thing thing) {
        if (thing.id().startsWith(FOLK)) folk(thing.id().substring(FOLK.length())).ifPresent(who -> talk(player, level, site, visit, who));
        else if (thing.id().startsWith(BASKET)) basket(player, level, pos, site, visit, thing.id());
        else if (thing.id().startsWith(LIGHT))
            for (var light : Light.values()) if (thing.id().equals(LIGHT + light.id())) turn(player, level, pos, site, visit, light);
    }

    private void talk(ServerPlayer player, ServerLevel level, Site site, Visit visit, Folk who) {
        GarrisonRuntime.ensurePost(level, site.key(), who.id());
        GarrisonRuntime.turnTo(site.key(), who.id(), player);
        var clue = "the " + who.knows().title() + " light wears the " + HollowMoon.answer(site.key(), player.getUUID()).get(who.knows().ordinal()).title() + ".";
        if (helped(visit, who)) {
            speak(player, who, "Thank you again. Remember: " + clue);
            return;
        }
        if (granted(visit, who)) {
            speak(player, who, switch (who) {
                case BAKER -> "My oven key! There will be bread tonight. My gran always said: ";
                case LAMPLIGHTER -> "My oil! Now the lights will listen to you. Every lamplighter learns it: ";
                case CHILD -> "You found all three! They always hum the same song: ";
            } + clue);
            visit.notes.add(ASKED + who.id());
            ExpeditionRuntime.report(player, site, HollowMoon.TOWN, who.id());
            return;
        }
        boolean first = visit.notes.add(ASKED + who.id());
        if (first) ExpeditionRecords.get(player.server).setDirty();
        speak(player, who, switch (who) {
            case BAKER -> first ? "Raiders came through the crack! Their captain took the key to my oven. Could you get it back?" : "Any luck with the key?";
            case LAMPLIGHTER -> first ? "The raiders stole my lamp oil, and without it the lake stays dark. Could you get it back?" : "Still no oil. Still no light.";
            case CHILD -> first ? "My three Cleffa got scared of the raiders and hid in their baskets. Could you find them?" : cleffa(visit) + " of " + HollowMoon.CLEFFA + " are back!";
        });
        player.sendSystemMessage(Component.literal(" " + switch (who) {
            case BAKER -> "The captain is at the raiders' camp, on the east side of the lake: beat them in a battle.";
            case LAMPLIGHTER -> "Their other captain has it, in the cave under the town. The way down is the pit by the camp.";
            case CHILD -> "The baskets are pink. One is behind a house, one by the wall with the moons, one in the cave under the town.";
        }).withStyle(ChatFormatting.GRAY));
        ExpeditionRuntime.sound(player, SoundEvents.VILLAGER_AMBIENT, 0.7f, who == Folk.CHILD ? 1.5f : who == Folk.BAKER ? 1.1f : 0.85f);
        if (who == Folk.BAKER) GarrisonRuntime.ensurePost(level, site.key(), HollowMoon.CAMP);
        if (who == Folk.LAMPLIGHTER) GarrisonRuntime.ensurePost(level, site.key(), HollowMoon.MINE);
    }

    private static void speak(ServerPlayer player, Folk who, String text) {
        player.sendSystemMessage(Component.literal("[" + who.title() + "] ").withStyle(ChatFormatting.AQUA).append(Component.literal(text).withStyle(ChatFormatting.WHITE)));
    }

    private void basket(ServerPlayer player, ServerLevel level, BlockPos pos, Site site, Visit visit, String basket) {
        if (!visit.notes.add(basket)) {
            ExpeditionRuntime.tell(player, "The basket is empty. This Cleffa is home already.", ChatFormatting.GRAY);
            return;
        }
        ExpeditionRecords.get(player.server).setDirty();
        int found = cleffa(visit);
        ExpeditionRuntime.say(player, site, "A Cleffa peeks out and scurries home. " + (found < HollowMoon.CLEFFA ? found + " of " + HollowMoon.CLEFFA + " found." : "That was the last one: tell Wren!"));
        level.sendParticles(player, ParticleTypes.HEART, true, pos.getX() + 0.5, pos.getY() + 1.2, pos.getZ() + 0.5, 6, 0.4, 0.3, 0.4, 0.0);
        ExpeditionRuntime.sound(player, SoundEvents.AMETHYST_BLOCK_CHIME, 1.0f, 1.0f + found * 0.2f);
        ExpeditionRuntime.moved(player);
    }

    private void turn(ServerPlayer player, ServerLevel level, BlockPos pos, Site site, Visit visit, Light light) {
        var step = expedition().step(HollowMoon.LIGHTS);
        var missing = expedition().missing(step, visit.progress);
        if (expedition().finished(step, visit.progress)) {
            if (!visit.beaten.contains(Expedition.LEAD)) GarrisonRuntime.ensurePost(level, site.key(), Expedition.LEAD);
            ExpeditionRuntime.tell(player, "The " + light.title() + " light shines steadily.", ChatFormatting.GRAY);
            return;
        }
        if (missing.isPresent()) {
            ExpeditionRuntime.refuse(player, "The light sleeps. " + ExpeditionRuntime.progressOf(site, visit, missing.get()) + ".");
            return;
        }
        var lights = lights(visit);
        var now = lights.get(light.ordinal()).next();
        lights.set(light.ordinal(), now);
        visit.dials = new ArrayList<>(lights.stream().map(Enum::name).toList());
        ExpeditionRecords.get(player.server).setDirty();
        show(player, level, pos, now, true);
        ExpeditionRuntime.moved(player);
        if (lights.equals(HollowMoon.answer(site.key(), player.getUUID()))) {
            ExpeditionRuntime.sound(player, SoundEvents.BEACON_ACTIVATE, 1.0f, 1.3f);
            ExpeditionRuntime.report(player, site, HollowMoon.LIGHTS, Expedition.DONE);
            return;
        }
        boolean wrong = HollowMoon.plausible(lights);
        ExpeditionRuntime.tell(player, light.title() + " light: " + now.title() + (wrong ? ". Four different moons, but not in their places." : ""), wrong ? ChatFormatting.YELLOW : ChatFormatting.WHITE);
        if (wrong) ExpeditionRuntime.sound(player, SoundEvents.NOTE_BLOCK_BASS.value(), 0.8f, 0.7f);
        else ExpeditionRuntime.sound(player, SoundEvents.AMETHYST_BLOCK_CHIME, 1.0f, 0.8f + now.ordinal() * 0.2f);
    }

    // ------------------------------------------------------------------ the lights, as this player set them
    @Override
    void draw(ServerPlayer player, ServerLevel level, Site site, Visit visit) {
        var lights = lights(visit);
        for (var fixture : ExpeditionRecords.get(player.server).fixtures(site.key()).values())
            for (var light : Light.values())
                if (fixture.table().endsWith("/" + LIGHT + light.id())) show(player, level, fixture.pos(), lights.get(light.ordinal()), false);
    }

    /**
     * Sends one player the disc of one light. The world itself keeps the dark new moon, so everyone sees their own. {@code whole}: the dark cells too, for a
     * light that has just changed.
     */
    private static void show(ServerPlayer player, ServerLevel level, BlockPos console, Phase phase, boolean whole) {
        if (!level.isLoaded(console) || !level.getBlockState(console).hasProperty(BlockStateProperties.ORIENTATION)) return;
        Direction front = level.getBlockState(console).getValue(BlockStateProperties.ORIENTATION).front();
        if (front.getAxis().isVertical()) return;
        var middle = console.relative(front.getOpposite(), DISC_AWAY).above(DISC_UP);
        if (!level.isLoaded(middle)) return;
        Direction right = front.getCounterClockWise();             // the user looks against the console's front: this is their right hand
        for (int u = -2; u <= 2; u++) {
            for (int y = -2; y <= 2; y++) {
                if (!HollowMoon.onDisc(u, y)) continue;
                boolean lit = phase.lit(u, y);
                if (lit || whole) player.connection.send(new ClientboundBlockUpdatePacket(middle.relative(right, u).above(y), (lit ? Blocks.SEA_LANTERN : Blocks.TINTED_GLASS).defaultBlockState()));
            }
        }
    }

    @Override
    void beaten(ServerPlayer player, Site site, String post) {
        ExpeditionRuntime.say(player, site, post.equals(HollowMoon.CAMP) ? "You have the oven key. Take it back to Odile." : "You have the lamp oil. Take it back to Tobin.");
    }

    @Override
    List<String> answer(String site, UUID player) {
        return HollowMoon.answer(site, player).stream().map(Enum::name).toList();
    }
}
