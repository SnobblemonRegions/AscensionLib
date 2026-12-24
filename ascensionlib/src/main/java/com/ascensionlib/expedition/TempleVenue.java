package com.ascensionlib.expedition;

import com.ascensionlib.expedition.ExpeditionRecords.Visit;
import com.ascensionlib.expedition.Expeditions.Site;
import com.ascensionlib.expedition.Expeditions.Thing;
import com.ascensionlib.laboratory.GarrisonRuntime;
import com.cobbleascend.domain.v1.Expedition;
import com.cobbleascend.domain.v1.Garrison.Marker;
import com.cobbleascend.domain.v1.Garrison.Rank;
import com.cobbleascend.domain.v1.MirroredTemple;
import com.cobbleascend.domain.v1.MirroredTemple.Guardian;
import com.cobbleascend.domain.v1.MirroredTemple.Lamp;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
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
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** The Mirrored Temple: Otto at the road, a guardian in each temple, six lamps above that must burn like the six below, and Oracle Hannah behind the dark gate. */
final class TempleVenue extends Venue {
    private static final String SCHOLAR = "otto", FOLK = "folk_", LAMP = "lamp_", INSCRIPTION = "inscription", ASKED = "asked_otto", CARRIED = "carried";
    /** How far a lamp's crystals reach from its console: its own just over it, its twin's under the island (tools/expeditions/mirrored_temple.py). */
    private static final int ASIDE = 5, OVER = 6, UNDER = 26;
    /** The light level that marks the gate of the dark sanctuary, how far it is from the vault, and how high. */
    private static final int GATE = 9, GATE_FAR = 11, GATE_HIGH = 16;
    /** The rift, measured from the vault: this many times as far as the inscription over it. It is this wide, and this much higher than the vault. */
    private static final double RIFT = 5.5, RIFT_WIDE = 3.4;
    private static final int RIFT_HIGH = 35;

    TempleVenue() {
        super(MirroredTemple.EXPEDITION, List.of(
                new Person(1, "", new Marker(Rank.GRUNT, false), "", "Acolyte", "mirror_light", "mirror_light", false, false),
                new Person(5, "", new Marker(Rank.GRUNT, true), "", "Acolyte", "mirror_dark", "mirror_dark", false, false),
                guardian(2, Guardian.LIGHT, "mirror_aviva"), guardian(4, Guardian.DARK, "mirror_natan"),
                new Person(3, Expedition.LEAD, new Marker(Rank.HEAD, false), "", "Oracle Hannah", "mirror_head", "mirror_hannah", false, false).looking(Direction.NORTH),
                new Person(7, SCHOLAR, new Marker(Rank.GRUNT, false), "Otto", "Otto", "mirror_folk", "mirror_otto", true, false).looking(Direction.WEST)));
    }

    private static Person guardian(int level, Guardian who, String skin) {
        return new Person(level, who.post(), new Marker(Rank.LIEUTENANT, false), "", who.title(), skin, skin, false, false).looking(Direction.NORTH);
    }

    @Override
    public String shout(Person person, int pick) {
        return switch (person.post()) {
            case "light" -> new String[] {"Welcome to the white temple. Its peace has to be earned!", "Stay where the light can see you. I want to see how you battle!"}[pick];
            case "dark" -> new String[] {"So you came down. Up there they pray to the light. Here, the dark prays back!", "Mind your head. Or your feet. I forget which is which. Battle me!"}[pick];
            case Expedition.LEAD -> new String[] {"As below, so above. I saw this battle before you came. I did not see how it ends!", "Light and shadow both brought you here. Now they both stand against you!"}[pick];
            default -> person.npcClass().equals("mirror_dark") ? new String[] {"The dark saw you long before I did. Battle me!", "Up is down here, and you are far from home. Show me what you have!"}[pick]
                    : new String[] {"Halt! No one walks between the temples without a battle!", "A stranger! Show the temple who you are!"}[pick];
        };
    }

    /** Heard through the shut gate: to the server it is open, so the Oracle notices whoever comes up to it. */
    @Override public String waits(Person person) { return "I hear you at the gate. The lamps above still disagree with the lamps below. Make them burn alike, and the stone between us is gone."; }
    @Override public String tooEarly(Person person) { return "Well battled. But the temples do not mirror each other yet. Make the white lamps burn like the dark ones, and then we battle for real."; }

    @Override
    public String yields(Person person) {
        return switch (person.post()) {
            case "light" -> "You shine. Now meet what lies under all this light: the rift takes you down.";
            case "dark" -> "Ha! Even the shadows cheer for you. Look up before you go: some of our lamps burn. Theirs, up there, should burn the same.";
            default -> "So that is how it ends. What the temples kept is yours, there behind me.";
        };
    }

    // ------------------------------------------------------------------ where a player is
    private boolean done(Visit visit, String step) { return expedition().finished(expedition().step(step), visit.progress); }

    /** The white lamps this player has lit. */
    private Set<Lamp> lit(Visit visit, String site, UUID player) { return done(visit, MirroredTemple.LAMPS) ? MirroredTemple.burning(site, player) : MirroredTemple.load(visit.dials); }

    @Override
    String tracker(Visit visit) {
        var step = expedition().current(visit.progress).map(Expedition.Step::id).orElse("");
        var left = Guardian.left(visit.beaten);
        if (step.equals(MirroredTemple.GUARDIANS) && !left.isEmpty())
            return "Beat both guardians: " + left.getFirst().title() + ", " + left.getFirst().where() + " " + (Guardian.values().length - left.size()) + "/" + Guardian.values().length;
        if (step.equals(MirroredTemple.LAMPS)) return "Light the white lamps as the dark ones burn (lit: " + MirroredTemple.text(MirroredTemple.load(visit.dials)) + ")";
        return super.tracker(visit);
    }

    @Override
    Optional<String[]> mark(String thing) {
        return thing.startsWith(LAMP) ? Optional.of(new String[] {MirroredTemple.LAMPS, Expedition.DONE}) : Optional.empty();
    }

    @Override
    boolean wants(Visit visit, Thing thing) {
        if (thing.id().equals(FOLK + SCHOLAR)) return visit.progress.marks().isEmpty() && !visit.notes.contains(ASKED);
        return super.wants(visit, thing);
    }

    // ------------------------------------------------------------------ doing things
    @Override
    void use(ServerPlayer player, ServerLevel level, BlockPos pos, Site site, Visit visit, Thing thing) {
        var id = thing.id();
        if (id.equals(FOLK + SCHOLAR)) talk(player, level, site, visit);
        else if (id.equals(INSCRIPTION)) read(player, site, visit);
        else if (id.startsWith(LAMP)) Lamp.of(id.substring(LAMP.length())).ifPresent(lamp -> touch(player, level, pos, site, visit, lamp));
    }

    /** Otto knows how the place works and what is left to do, but has never dared to go down. */
    private void talk(ServerPlayer player, ServerLevel level, Site site, Visit visit) {
        GarrisonRuntime.ensurePost(level, site.key(), SCHOLAR);
        GarrisonRuntime.turnTo(site.key(), SCHOLAR, player);
        var left = Guardian.left(visit.beaten);
        if (visit.notes.add(ASKED)) {
            ExpeditionRecords.get(player.server).setDirty();
            speak(player, "Two temples, one island! The white one you see. The black one hangs under our feet, upside down. People walk on its ceiling!");
            aside(player, "A guardian holds each of them: " + left.stream().map(who -> who.title() + " is " + who.where()).collect(Collectors.joining("; ")) + ". The rift in the white hall leads down.");
            aside(player, "The priests say both are alike, stone for stone. I have been counting. They are not.");
        } else if (expedition().complete(visit.progress)) speak(player, "You have seen both sides, and the Oracle's vault! I will need a second notebook.");
        else if (visit.beaten.contains(Expedition.LEAD)) speak(player, "The Oracle lost? Then the vault is yours! It stands behind where the Oracle does.");
        else if (done(visit, MirroredTemple.LAMPS)) speak(player, "I heard stone move, deep down! The gate of the dark sanctuary must be open. It is behind the rift, in the dark temple.");
        else if (!left.isEmpty()) speak(player, "You still have to beat " + left.stream().map(who -> who.title() + ", " + who.where()).collect(Collectors.joining("; and ")) + ".");
        else {
            speak(player, "Both guardians! Then the lamps will answer to you. Six hang down there from the ceiling, six stand in the white hall, and each has a twin.");
            aside(player, "Look which ones burn below, and light the same ones above. Yours are now: " + MirroredTemple.text(MirroredTemple.load(visit.dials)) + ".");
        }
        for (var who : left) GarrisonRuntime.ensurePost(level, site.key(), who.post());
        ExpeditionRuntime.sound(player, SoundEvents.VILLAGER_AMBIENT, 0.7f, 0.9f);
    }

    private static void speak(ServerPlayer player, String text) {
        player.sendSystemMessage(Component.literal("[Otto] ").withStyle(ChatFormatting.AQUA).append(Component.literal(text).withStyle(ChatFormatting.WHITE)));
    }

    private static void aside(ServerPlayer player, String text) { player.sendSystemMessage(Component.literal(" " + text).withStyle(ChatFormatting.GRAY)); }

    private void read(ServerPlayer player, Site site, Visit visit) {
        ExpeditionRuntime.say(player, site, "The altar reads: As below, so above. Six lamps burn or sleep in the dark. Let their twins in the light do the same, and the dark gate opens.");
        if (done(visit, MirroredTemple.LAMPS)) aside(player, "The lamps agree. The gate is open.");
    }

    private void touch(ServerPlayer player, ServerLevel level, BlockPos pos, Site site, Visit visit, Lamp lamp) {
        var left = Guardian.left(visit.beaten);
        if (!left.isEmpty()) {
            ExpeditionRuntime.refuse(player, "The lamp stays cold. It answers only to whoever has beaten both guardians. Still to beat: " + left.stream().map(who -> who.title() + ", " + who.where()).collect(Collectors.joining("; and ")) + ".");
            for (var who : left) GarrisonRuntime.ensurePost(level, site.key(), who.post());
            return;
        }
        var burning = MirroredTemple.burning(site.key(), player.getUUID());
        if (done(visit, MirroredTemple.LAMPS)) {
            if (!visit.beaten.contains(Expedition.LEAD)) GarrisonRuntime.ensurePost(level, site.key(), Expedition.LEAD);
            ExpeditionRuntime.tell(player, "The lamps above and below burn alike. The dark gate is open.", ChatFormatting.LIGHT_PURPLE);
            return;
        }
        var lit = MirroredTemple.touch(MirroredTemple.load(visit.dials), lamp);
        visit.dials = new ArrayList<>(MirroredTemple.save(lit));
        ExpeditionRecords.get(player.server).setDirty();
        ExpeditionRuntime.moved(player);
        boolean on = lit.contains(lamp);
        ExpeditionRuntime.sound(player, on ? SoundEvents.FLINTANDSTEEL_USE : SoundEvents.FIRE_EXTINGUISH, 0.8f, on ? 1.2f : 1.6f);
        level.sendParticles(player, on ? ParticleTypes.FLAME : ParticleTypes.SMOKE, true, pos.getX() + 0.5, pos.getY() + 1.6, pos.getZ() + 0.5, 8, 0.3, 0.3, 0.3, 0.02);
        if (lit.equals(burning)) {
            ExpeditionRuntime.say(player, site, "The " + lamp.title() + " lamp " + (on ? "flares up" : "goes out") + ", and the two temples mirror each other. Deep below, a gate of stone opens!");
            ExpeditionRuntime.sound(player, SoundEvents.END_PORTAL_SPAWN, 0.6f, 1.4f);
            ExpeditionRuntime.report(player, site, MirroredTemple.LAMPS, Expedition.DONE);
        } else ExpeditionRuntime.tell(player, "The " + lamp.title() + " lamp " + (on ? "burns" : "is out") + ". Lit in the white hall: " + MirroredTemple.text(lit) + ".", ChatFormatting.WHITE);
        draw(player, level, site, visit);
    }

    @Override
    void beaten(ServerPlayer player, Site site, String post) {
        ExpeditionRuntime.report(player, site, MirroredTemple.GUARDIANS, post);
        var left = Guardian.left(ExpeditionRecords.get(player.server).visit(site.key(), player.getUUID()).beaten);
        if (!left.isEmpty()) ExpeditionRuntime.say(player, site, "Next: " + left.getFirst().title() + ", " + left.getFirst().where() + (left.getFirst() == Guardian.DARK ? ". The rift leads down." : ". The rift's stair leads up."));
    }

    /** The rift carries whoever leaps into it. The pool at its foot would catch them as well. */
    @Override
    void tick(ServerPlayer player, ServerLevel level, Site site, Visit visit) {
        if (player.onGround() || player.fallDistance < 1.5f || player.isInWater() || player.isSpectator()) return;
        BlockPos vault = null, altar = null;
        for (var fixture : ExpeditionRecords.get(player.server).fixtures(site.key()).values()) {
            if (fixture.table().endsWith("/" + Expedition.VAULT)) vault = fixture.pos();
            else if (fixture.table().endsWith("/" + INSCRIPTION)) altar = fixture.pos();
        }
        if (vault == null || altar == null) return;
        double x = vault.getX() + 0.5 + (altar.getX() - vault.getX()) * RIFT, z = vault.getZ() + 0.5 + (altar.getZ() - vault.getZ()) * RIFT;
        if (Math.hypot(player.getX() - x, player.getZ() - z) > RIFT_WIDE || player.getY() < vault.getY() - 1 || player.getY() > vault.getY() + RIFT_HIGH + GATE_HIGH) return;
        if (!player.hasEffect(MobEffects.SLOW_FALLING)) ExpeditionRuntime.sound(player, SoundEvents.PORTAL_TRIGGER, 0.25f, 1.6f);
        player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 30, 0, false, false, false));
        level.sendParticles(player, ParticleTypes.REVERSE_PORTAL, true, player.getX(), player.getY() + 1, player.getZ(), 20, 0.6, 0.8, 0.6, 0.05);
        if (visit.notes.add(CARRIED)) {
            ExpeditionRecords.get(player.server).setDirty();
            ExpeditionRuntime.say(player, site, "The rift carries you. Above and below trade places.");
        }
    }

    // ------------------------------------------------------------------ what only this player sees
    /**
     * Which lamps burn, above and below, and the gate of the dark sanctuary. The gateway is really open, and whoever has not opened it is shown stone there: their
     * own game does not walk through it. The other way round, the server would push back whoever sees it open.
     */
    @Override
    void draw(ServerPlayer player, ServerLevel level, Site site, Visit visit) {
        var burning = MirroredTemple.burning(site.key(), player.getUUID());
        var lit = lit(visit, site.key(), player.getUUID());
        var seen = new LinkedHashMap<BlockPos, BlockState>();
        for (var fixture : ExpeditionRecords.get(player.server).fixtures(site.key()).values()) {
            var at = fixture.pos();
            var name = fixture.table().substring(fixture.table().lastIndexOf('/') + 1);
            if (name.equals(Expedition.VAULT)) gate(player, level, visit, at, seen);
            else if (name.startsWith(LAMP)) Lamp.of(name.substring(LAMP.length())).ifPresent(lamp -> {
                for (var cell : cells(level, at.offset(-ASIDE, -UNDER, -ASIDE), at.offset(ASIDE, OVER, ASIDE), state -> state.is(Blocks.DEAD_FIRE_CORAL_BLOCK) || state.is(Blocks.DEAD_HORN_CORAL_BLOCK))) {
                    var real = level.getBlockState(cell);
                    boolean burns = (real.is(Blocks.DEAD_FIRE_CORAL_BLOCK) ? lit : burning).contains(lamp);
                    seen.put(cell, burns ? Blocks.OCHRE_FROGLIGHT.defaultBlockState() : real);
                }
            });
        }
        send(player, seen);
    }

    private void gate(ServerPlayer player, ServerLevel level, Visit visit, BlockPos vault, Map<BlockPos, BlockState> seen) {
        boolean open = done(visit, MirroredTemple.LAMPS);
        var cells = lights(level, vault.offset(-GATE_FAR, 0, -GATE_FAR), vault.offset(GATE_FAR, GATE_HIGH, GATE_FAR), GATE);
        var body = player.getBoundingBox().inflate(0.5);
        if (!open && cells.stream().anyMatch(cell -> body.intersects(new AABB(cell)))) return;       // never inside somebody
        for (var cell : cells) seen.put(cell, open ? level.getBlockState(cell) : (Math.floorMod(cell.hashCode(), 3) == 0 ? Blocks.CRYING_OBSIDIAN : Blocks.OBSIDIAN).defaultBlockState());
    }

    @Override
    List<String> answer(String site, UUID player) { return MirroredTemple.save(MirroredTemple.burning(site, player)); }
}
