package com.ascensionlib.expedition;

import com.ascensionlib.expedition.ExpeditionRecords.Visit;
import com.ascensionlib.expedition.Expeditions.Site;
import com.ascensionlib.expedition.Expeditions.Thing;
import com.ascensionlib.laboratory.GarrisonRuntime;
import com.cobbleascend.domain.v1.ChorusWorldtree;
import com.cobbleascend.domain.v1.ChorusWorldtree.Bell;
import com.cobbleascend.domain.v1.ChorusWorldtree.Ranger;
import com.cobbleascend.domain.v1.ChorusWorldtree.Ringing;
import com.cobbleascend.domain.v1.Expedition;
import com.cobbleascend.domain.v1.Garrison.Marker;
import com.cobbleascend.domain.v1.Garrison.Rank;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** The Chorus Worldtree: Clover among the roots, a ranger on each of three decks with a verse of the villagers' tune, four flower bells to ring it on, and Elder Yarrow in the crown. */
final class WorldtreeVenue extends Venue {
    private static final String VILLAGER = "clover", FOLK = "folk_", VERSE = "verse_", BELL = "bell_", SONGBOOK = "songbook", ASKED = "asked_clover";
    /** How far the great flowers reach from the vault in the crown (tools/expeditions/chorus_worldtree.py). */
    private static final int BOUGH = 62, BELOW = 46, ABOVE = 26;

    /** A verse being played to somebody over its music stand, a note at every {@link #tick}. Not saved: a tune nobody hears to its end can be read again. */
    private record Melody(BlockPos stand, Deque<Bell> notes) {}

    private final Map<UUID, Melody> playing = new HashMap<>();

    WorldtreeVenue() {
        super(ChorusWorldtree.EXPEDITION, List.of(
                new Person(1, "", new Marker(Rank.GRUNT, false), "", "Bough Scout", "tree_grunt", "tree_scout", false, false),
                new Person(5, "", new Marker(Rank.GRUNT, true), "", "Bough Scout", "tree_grunt", "tree_scout", false, false),
                // each looks to where the walkway comes up onto their deck
                ranger(2, Ranger.LOWER, "tree_hazel", Direction.NORTH), ranger(4, Ranger.MIDDLE, "tree_linden", Direction.EAST), ranger(6, Ranger.UPPER, "tree_bramble", Direction.WEST),
                new Person(3, Expedition.LEAD, new Marker(Rank.HEAD, false), "", "Elder Yarrow", "tree_head", "tree_yarrow", false, false).looking(Direction.NORTH),
                new Person(7, VILLAGER, new Marker(Rank.GRUNT, false), "Clover", "Clover", "tree_folk", "tree_clover", true, false)));
    }

    private static Person ranger(int level, Ranger who, String skin, Direction look) {
        return new Person(level, who.post(), new Marker(Rank.LIEUTENANT, false), "", who.title(), skin, skin, false, false).looking(look);
    }

    @Override
    public String shout(Person person, int pick) {
        return switch (person.post()) {
            case "lower" -> new String[] {"First deck! Let me see whether you have roots or only leaves!", "Everyone who climbs battles me first. Tree rules!"}[pick];
            case "middle" -> new String[] {"Hear that buzzing? My team is ready for you!", "Past Hazel already? Then mind the sting!"}[pick];
            case "upper" -> new String[] {"Careful where you step up here. Everything has thorns. So do I!", "The last deck is mine. Show me why you should pass!"}[pick];
            case Expedition.LEAD -> new String[] {"The tree blooms, and all of us heard why. Now let it see you battle!", "I was a child when these petals last opened. Do not hold back!"}[pick];
            default -> new String[] {"Halt! Nobody climbs without a battle!", "A visitor! Quick, before the others see you!"}[pick];
        };
    }

    @Override public String waits(Person person) { return "Shh. I am listening for the bells. Ring our whole tune, and when the Worldtree blooms I will battle you in the middle of its flower."; }
    @Override public String tooEarly(Person person) { return "Well battled. But look around you: not one petal has opened. Ring the tune first, and then we battle for real."; }

    @Override
    public String yields(Person person) {
        return switch (person.post()) {
            case "lower" -> "Deep roots! Go on up. And read the music stand by my hut, the first verse is on it.";
            case "middle" -> "Ouch. Stung by my own guest. The second verse is on the stand over there.";
            case "upper" -> "You cut right through my thorns. The third verse is by the hut, and the bridge leads to the bells.";
            default -> "The tree chose well. The heart of the flower is open to you, right behind me.";
        };
    }

    // ------------------------------------------------------------------ where a player is
    private Ringing ringing(Visit visit) { return done(visit, ChorusWorldtree.BELLS) ? new Ringing(ChorusWorldtree.VERSE_COUNT, List.of()) : Ringing.load(visit.dials); }

    private boolean done(Visit visit, String step) { return expedition().finished(expedition().step(step), visit.progress); }

    @Override
    String tracker(Visit visit) {
        var step = expedition().current(visit.progress).map(Expedition.Step::id).orElse("");
        var left = Ranger.left(visit.beaten);
        if (step.equals(ChorusWorldtree.CLIMB) && !left.isEmpty()) return "Climb the tree: beat " + left.getFirst().title() + " " + (Ranger.values().length - left.size()) + "/" + Ranger.values().length;
        if (step.equals(ChorusWorldtree.BELLS)) {
            var now = ringing(visit);
            return "Ring the flower bells: verse " + (now.verses() + 1) + " of " + ChorusWorldtree.VERSE_COUNT + (now.notes().isEmpty() ? "" : " (" + ChorusWorldtree.text(now.notes()) + ")");
        }
        return super.tracker(visit);
    }

    @Override
    Optional<String[]> mark(String thing) {
        if (thing.startsWith(VERSE)) return Optional.of(new String[] {ChorusWorldtree.VERSES, thing.substring(VERSE.length())});
        return thing.startsWith(BELL) ? Optional.of(new String[] {ChorusWorldtree.BELLS, Expedition.DONE}) : Optional.empty();
    }

    @Override
    boolean wants(Visit visit, Thing thing) {
        if (thing.id().equals(FOLK + VILLAGER)) return visit.progress.marks().isEmpty() && !visit.notes.contains(ASKED);
        return super.wants(visit, thing) && (!thing.id().startsWith(BELL) || done(visit, ChorusWorldtree.VERSES));
    }

    // ------------------------------------------------------------------ doing things
    @Override
    void use(ServerPlayer player, ServerLevel level, BlockPos pos, Site site, Visit visit, Thing thing) {
        var id = thing.id();
        if (id.equals(FOLK + VILLAGER)) talk(player, level, site, visit);
        else if (id.startsWith(VERSE)) learn(player, pos, site, Integer.parseInt(id.substring(VERSE.length())));
        else if (id.equals(SONGBOOK)) {
            ExpeditionRuntime.say(player, site, known(site, player.getUUID(), visit).isEmpty() ? "The songbook is empty. Whatever you read on the decks will be in it." : "The songbook, with all you have read:");
            songs(player, site, visit);
        } else if (id.startsWith(BELL)) Bell.of(id.substring(BELL.length())).ifPresent(bell -> ring(player, level, pos, site, visit, bell));
    }

    /** Clover knows what is left to do, and remembers every verse this player has read. */
    private void talk(ServerPlayer player, ServerLevel level, Site site, Visit visit) {
        GarrisonRuntime.ensurePost(level, site.key(), VILLAGER);
        GarrisonRuntime.turnTo(site.key(), VILLAGER, player);
        var left = Ranger.left(visit.beaten);
        if (visit.notes.add(ASKED)) {
            ExpeditionRecords.get(player.server).setDirty();
            speak(player, "Look up! That is the Worldtree, and we live on it. Grandma says its flowers used to light up the whole island. I have never seen them open.");
            aside(player, "It needs our tune, rung on the flower bells. But nobody gets to the bells without passing the rangers. " + left.stream().map(who -> who.title() + " is " + who.where()).collect(Collectors.joining("; ")) + ".");
            aside(player, "Each deck has one verse of the tune on a music stand. Read all three on your way up!");
        } else if (expedition().complete(visit.progress)) speak(player, "It is so bright I cannot sleep. I do not want to sleep! Thank you!");
        else if (visit.beaten.contains(Expedition.LEAD)) speak(player, "You beat Elder Yarrow? Then look inside the heart of the crown flower, right behind where the Elder stands!");
        else if (done(visit, ChorusWorldtree.BELLS)) speak(player, "It is blooming! It is BLOOMING! The Elder waits for you in the biggest flower of all, at the very top!");
        else {
            if (!left.isEmpty()) speak(player, "You still have to beat " + left.stream().map(who -> who.title() + ", " + who.where()).collect(Collectors.joining("; and ")) + ".");
            else speak(player, "All three rangers! Now the bells. A hanging bridge goes there from the third deck. Ring verse 1 first, then 2, then 3.");
            if (!known(site, player.getUUID(), visit).isEmpty()) aside(player, "I hummed along with what you read:");
            songs(player, site, visit);
        }
        for (var who : left) GarrisonRuntime.ensurePost(level, site.key(), who.post());
        ExpeditionRuntime.sound(player, SoundEvents.VILLAGER_AMBIENT, 0.7f, 1.6f);
    }

    private static void speak(ServerPlayer player, String text) {
        player.sendSystemMessage(Component.literal("[Clover] ").withStyle(ChatFormatting.AQUA).append(Component.literal(text).withStyle(ChatFormatting.WHITE)));
    }

    private static void aside(ServerPlayer player, String text) { player.sendSystemMessage(Component.literal(" " + text).withStyle(ChatFormatting.GRAY)); }

    /** The verses this player has read, by number. */
    private static Map<Integer, List<Bell>> known(Site site, UUID player, Visit visit) {
        var out = new LinkedHashMap<Integer, List<Bell>>();
        var tune = ChorusWorldtree.tune(site.key(), player);
        for (int i = 1; i <= tune.size(); i++) if (visit.progress.of(ChorusWorldtree.VERSES).contains(String.valueOf(i))) out.put(i, tune.get(i - 1));
        return out;
    }

    /** What they have read, and where the rest is. */
    private static void songs(ServerPlayer player, Site site, Visit visit) {
        var known = known(site, player.getUUID(), visit);
        for (int i = 1; i <= ChorusWorldtree.VERSE_COUNT; i++)
            aside(player, known.containsKey(i) ? "- Verse " + i + ": " + ChorusWorldtree.text(known.get(i)) + "." : "- Verse " + i + " is on the music stand " + Ranger.values()[i - 1].where() + ".");
    }

    private void learn(ServerPlayer player, BlockPos pos, Site site, int verse) {
        var notes = ChorusWorldtree.tune(site.key(), player.getUUID()).get(verse - 1);
        ExpeditionRuntime.say(player, site, "Verse " + verse + " of the villagers' tune: " + ChorusWorldtree.text(notes) + ".");
        playing.put(player.getUUID(), new Melody(pos, new ArrayDeque<>(notes)));
        ExpeditionRuntime.report(player, site, ChorusWorldtree.VERSES, String.valueOf(verse));
    }

    /** A verse that was read is heard as well. */
    @Override
    void tick(ServerPlayer player, ServerLevel level, Site site, Visit visit) {
        var melody = playing.get(player.getUUID());
        if (melody == null) return;
        sound(player, level, melody.stand().above(), melody.notes().removeFirst());
        if (melody.notes().isEmpty()) playing.remove(player.getUUID());
    }

    /** Every bell has its own height, and its note its own colour. */
    private static void sound(ServerPlayer player, ServerLevel level, BlockPos at, Bell bell) {
        ExpeditionRuntime.sound(player, SoundEvents.NOTE_BLOCK_BELL.value(), 1.0f, switch (bell) { case RED -> 0.707f; case GOLD -> 0.891f; case BLUE -> 1.059f; case WHITE -> 1.414f; });
        level.sendParticles(player, ParticleTypes.NOTE, true, at.getX() + 0.5, at.getY() + 1.4, at.getZ() + 0.5, 0, switch (bell) { case RED -> 0.25; case GOLD -> 0.05; case BLUE -> 0.65; case WHITE -> 0.45; }, 0, 0, 1);
    }

    private void ring(ServerPlayer player, ServerLevel level, BlockPos pos, Site site, Visit visit, Bell bell) {
        var left = Ranger.left(visit.beaten);
        if (!left.isEmpty()) {
            ExpeditionRuntime.refuse(player, "The bells are tied up. The rangers untie them for whoever has beaten " + left.stream().map(Ranger::title).collect(Collectors.joining(" and ")) + ".");
            for (var who : left) GarrisonRuntime.ensurePost(level, site.key(), who.post());
            return;
        }
        playing.remove(player.getUUID());
        sound(player, level, pos.above(), bell);
        if (done(visit, ChorusWorldtree.BELLS)) {
            if (!visit.beaten.contains(Expedition.LEAD)) GarrisonRuntime.ensurePost(level, site.key(), Expedition.LEAD);
            ExpeditionRuntime.tell(player, "The Worldtree sways to the sound. It is in full bloom.", ChatFormatting.LIGHT_PURPLE);
            return;
        }
        var before = ringing(visit);
        var rung = before.ring(bell, ChorusWorldtree.tune(site.key(), player.getUUID()));
        visit.dials = new ArrayList<>(rung.now().save());
        ExpeditionRecords.get(player.server).setDirty();
        ExpeditionRuntime.moved(player);
        int verse = before.verses() + 1;
        switch (rung.outcome()) {
            case NOTE -> ExpeditionRuntime.tell(player, "Verse " + verse + ": " + ChorusWorldtree.text(rung.now().notes()) + ", ...", ChatFormatting.WHITE);
            case WRONG -> ExpeditionRuntime.refuse(player, "The petals stay dark: that was not verse " + verse + ". Ring it again from its first note. The songbook has what you have read.");
            case VERSE -> {
                ExpeditionRuntime.say(player, site, "Verse " + verse + " rings through the boughs, and the flowers " + (verse == 1 ? "above the roots" : "half way up") + " begin to glow! Now verse " + (verse + 1) + ".");
                ExpeditionRuntime.sound(player, SoundEvents.AMETHYST_BLOCK_CHIME, 1.0f, 1.2f);
                draw(player, level, site, visit);
            }
            case DONE -> {
                ExpeditionRuntime.say(player, site, "The last note hangs in the air. Then every flower opens at once, right up to the crown: the Worldtree is in bloom!");
                ExpeditionRuntime.sound(player, SoundEvents.BEACON_ACTIVATE, 1.0f, 1.3f);
                ExpeditionRuntime.report(player, site, ChorusWorldtree.BELLS, Expedition.DONE);
                draw(player, level, site, visit);
            }
        }
    }

    @Override
    void beaten(ServerPlayer player, Site site, String post) {
        ExpeditionRuntime.report(player, site, ChorusWorldtree.CLIMB, post);
        var left = Ranger.left(ExpeditionRecords.get(player.server).visit(site.key(), player.getUUID()).beaten);
        if (!left.isEmpty()) ExpeditionRuntime.say(player, site, "Next: " + left.getFirst().title() + ", " + left.getFirst().where() + ".");
    }

    // ------------------------------------------------------------------ what only this player sees
    /** The great flowers are veined with dead coral, another kind for each verse: it glows for whoever has rung it. */
    @Override
    void draw(ServerPlayer player, ServerLevel level, Site site, Visit visit) {
        int verses = ringing(visit).verses();
        if (verses == 0) return;
        for (var fixture : ExpeditionRecords.get(player.server).fixtures(site.key()).values()) {
            if (!fixture.table().endsWith("/" + Expedition.VAULT)) continue;
            var at = fixture.pos();
            var seen = new LinkedHashMap<BlockPos, BlockState>();
            for (var cell : cells(level, at.offset(-BOUGH, -BELOW, -BOUGH), at.offset(BOUGH, ABOVE, BOUGH), state -> wakes(state) > 0 && wakes(state) <= verses))
                seen.put(cell, (Math.floorMod(cell.hashCode(), 3) == 0 ? Blocks.BRAIN_CORAL_BLOCK : Blocks.PEARLESCENT_FROGLIGHT).defaultBlockState());
            send(player, seen);
        }
    }

    /** The verse that wakes this block, or 0. */
    private static int wakes(BlockState state) {
        if (state.is(Blocks.DEAD_BRAIN_CORAL_BLOCK)) return 1;
        if (state.is(Blocks.DEAD_BUBBLE_CORAL_BLOCK)) return 2;
        return state.is(Blocks.DEAD_TUBE_CORAL_BLOCK) ? 3 : 0;
    }

    @Override
    List<String> answer(String site, UUID player) { return ChorusWorldtree.tune(site, player).stream().map(verse -> verse.stream().map(Bell::id).collect(Collectors.joining(" "))).toList(); }
}
