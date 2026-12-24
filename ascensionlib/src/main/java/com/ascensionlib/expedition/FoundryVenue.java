package com.ascensionlib.expedition;

import com.ascensionlib.expedition.ExpeditionRecords.Visit;
import com.ascensionlib.expedition.Expeditions.Site;
import com.ascensionlib.expedition.Expeditions.Thing;
import com.ascensionlib.laboratory.GarrisonRuntime;
import com.cobbleascend.domain.v1.Expedition;
import com.cobbleascend.domain.v1.Garrison.Marker;
import com.cobbleascend.domain.v1.Garrison.Rank;
import com.cobbleascend.domain.v1.HangingFoundry;
import com.cobbleascend.domain.v1.HangingFoundry.Foreman;
import com.cobbleascend.domain.v1.HangingFoundry.Log;
import com.cobbleascend.domain.v1.HangingFoundry.Pour;
import com.cobbleascend.domain.v1.HangingFoundry.Valve;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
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

/** The Hanging Foundry: Apprentice Nell, three foremen with a valve key each, three work logs, four valves that pour the great Ball, and Forgemaster Hild. */
final class FoundryVenue extends Venue {
    private static final String APPRENTICE = "nell", FOLK = "folk_", LOG = "log_", VALVE = "valve_", ASKED = "asked_nell", INSIDE = "ball";
    /** The hidden chest stands on the floor inside the Ball: its middle is this far above, and the casting this far around that (tools/expeditions/hanging_foundry.py). */
    private static final int MIDDLE_UP = 4, BALL = 8;

    FoundryVenue() {
        super(HangingFoundry.EXPEDITION, List.of(
                new Person(1, "", new Marker(Rank.GRUNT, false), "", "Smelter", "foundry_grunt", "foundry_smelter", false, false),
                new Person(5, "", new Marker(Rank.GRUNT, true), "", "Smelter", "foundry_grunt", "foundry_smelter", false, false),
                foreman(2, Foreman.BELLOWS, "foundry_bessa"), foreman(4, Foreman.MOULDS, "foundry_tarn"), foreman(6, Foreman.CRANE, "foundry_pike"),
                new Person(3, Expedition.LEAD, new Marker(Rank.HEAD, false), "", "Forgemaster Hild", "foundry_head", "foundry_hild", false, true),
                new Person(7, APPRENTICE, new Marker(Rank.GRUNT, false), "Nell", "Nell", "foundry_folk", "foundry_nell", true, false)));
    }

    private static Person foreman(int level, Foreman foreman, String skin) {
        return new Person(level, foreman.post(), new Marker(Rank.LIEUTENANT, false), "", foreman.title(), skin, skin, false, false);
    }

    @Override
    public String shout(Person person, int pick) {
        return switch (person.post()) {
            case "bellows" -> new String[] {"You want my key? Then stand the heat!", "Closer! My team likes it warm in here."}[pick];
            case "moulds" -> new String[] {"Mind the moulds! No? Then mind my team!", "Everything in my shop comes out in one shape: beaten."}[pick];
            case "crane" -> new String[] {"Long way up, short way down. Battle me!", "Nobody touches my crane. Nobody!"}[pick];
            case Expedition.LEAD -> new String[] {"You cast it. You, and not one of mine! Now show me you deserve it.", "The Ball is whole. Let us see if its maker is as well made!"}[pick];
            default -> new String[] {"Hey! No visitors on the shop floor!", "Hard hat or a battle. Your pick!"}[pick];
        };
    }

    @Override public String waits(Person person) { return "I waited thirty years for someone to finish that Ball. I battle whoever pours it, and nobody else."; }
    @Override public String tooEarly(Person person) { return "Good steel in you. But my Ball still hangs there bare. Pour it, and then we battle for real."; }

    @Override
    public String yields(Person person) {
        return switch (person.post()) {
            case "bellows" -> "Phew. You run hotter than my furnace. Here is my key.";
            case "moulds" -> "Cracked, clean through. Take the key, and do not drop it.";
            case "crane" -> "Fine, fine! My key is yours. Log 2 is in the cab behind me, if you mean to pour.";
            default -> "Thirty years, and it took a stranger. The vault is behind me. You earned what is in it.";
        };
    }

    // ------------------------------------------------------------------ where a player is
    /** Once the foremen have given up their keys, the smelters have no reason to stop anybody. */
    @Override
    boolean standsDown(Visit visit) { return super.standsDown(visit) || Foreman.left(visit.beaten).isEmpty(); }

    static Pour pour(Visit visit) { return Pour.load(visit.dials); }

    private boolean done(Visit visit, String step) { return expedition().finished(expedition().step(step), visit.progress); }

    @Override
    String tracker(Visit visit) { return tracker(visit, Long.MAX_VALUE / 2); }

    @Override
    String tracker(Visit visit, long now) {
        var step = expedition().current(visit.progress).map(Expedition.Step::id).orElse("");
        var left = Foreman.left(visit.beaten);
        if (step.equals(HangingFoundry.KEYS) && !left.isEmpty()) return "Beat " + left.getFirst().title() + " for a valve key " + (Foreman.values().length - left.size()) + "/" + Foreman.values().length;
        var pour = pour(visit);
        if (!done(visit, HangingFoundry.CAST) && pour.running() && !pour.set(now)) return "Valves open " + pour.opened().size() + "/" + Valve.values().length + ": the metal sets in " + pour.left(now) + " s";
        return super.tracker(visit);
    }

    @Override
    Optional<String[]> mark(String thing) {
        if (thing.startsWith(LOG)) return Optional.of(new String[] {HangingFoundry.LOGS, thing.substring(LOG.length())});
        return thing.startsWith(VALVE) ? Optional.of(new String[] {HangingFoundry.CAST, Expedition.DONE}) : Optional.empty();
    }

    @Override
    boolean wants(Visit visit, Thing thing) {
        if (thing.id().equals(FOLK + APPRENTICE)) return visit.progress.marks().isEmpty() && !visit.notes.contains(ASKED);
        if (!thing.id().startsWith(VALVE)) return super.wants(visit, thing);
        // the valves call for attention once every log is read, and one that is open does not
        return super.wants(visit, thing) && done(visit, HangingFoundry.LOGS) && pour(visit).opened().stream().noneMatch(valve -> thing.id().equals(VALVE + valve.id()));
    }

    /** Nothing has ever been cast in the Ball until this player pours it. */
    @Override
    Optional<String> shut(Visit visit, String secret) {
        return secret.equals(INSIDE) && !done(visit, HangingFoundry.CAST) ? Optional.of("The lid is stuck fast in the bare mould. It would come loose if the Ball were ever cast.") : Optional.empty();
    }

    // ------------------------------------------------------------------ doing things
    @Override
    void use(ServerPlayer player, ServerLevel level, BlockPos pos, Site site, Visit visit, Thing thing) {
        if (thing.id().equals(FOLK + APPRENTICE)) talk(player, level, site, visit);
        else if (thing.id().startsWith(LOG)) read(player, site, thing.id().substring(LOG.length()));
        else if (thing.id().startsWith(VALVE)) Valve.of(thing.id().substring(VALVE.length())).ifPresent(valve -> open(player, level, pos, site, visit, valve));
    }

    /** Nell knows what is left to do, and remembers every log this player has read. */
    private void talk(ServerPlayer player, ServerLevel level, Site site, Visit visit) {
        GarrisonRuntime.ensurePost(level, site.key(), APPRENTICE);
        GarrisonRuntime.turnTo(site.key(), APPRENTICE, player);
        var left = Foreman.left(visit.beaten);
        if (visit.notes.add(ASKED)) {
            ExpeditionRecords.get(player.server).setDirty();
            speak(player, "Oh! A trainer! I am Nell, the apprentice. See that Ball? Nobody has dared to finish it, because the Forgemaster shouts so loudly.");
            aside(player, "The valves are locked with three keys. " + left.stream().map(foreman -> foreman.title() + " is " + foreman.where()).collect(Collectors.joining("; ")) + ".");
            aside(player, "The order of the valves is in our three work logs. The first is in the office right over there.");
        } else if (expedition().complete(visit.progress)) speak(player, "I polish it every morning now. It is the best Ball in the world, and you made it!");
        else if (visit.beaten.contains(Expedition.LEAD)) speak(player, "Hild smiled. I saw it! The vault is right behind the casting hall, go and look!");
        else if (done(visit, HangingFoundry.CAST)) speak(player, "It is finished! Look at it shine! Hild waits for you in the casting hall, on the far side of the crucible.");
        else {
            if (!left.isEmpty()) speak(player, "You still need a key from " + left.stream().map(foreman -> foreman.title() + ", " + foreman.where()).collect(Collectors.joining("; from ")) + ".");
            else speak(player, "All three keys! Now the four valves on the ring, the earliest first. The metal sets after " + Pour.SECONDS + " seconds, so plan before you run.");
            var logs = read(site, player.getUUID(), visit);
            if (logs.size() < 3) aside(player, "Log 1 is in the office here, log 2 in the crane's cab, log 3 on the tapping floor down the right tower.");
            if (!logs.isEmpty()) {
                aside(player, "I remember what you read:");
                for (var log : logs) aside(player, "- " + log.text() + ".");
                if (logs.size() == 3) aside(player, "I always put one valve at minute 0 and count the others from there.");
            }
        }
        for (var foreman : left) GarrisonRuntime.ensurePost(level, site.key(), foreman.post());
        ExpeditionRuntime.sound(player, SoundEvents.VILLAGER_AMBIENT, 0.7f, 1.4f);
    }

    private static void speak(ServerPlayer player, String text) {
        player.sendSystemMessage(Component.literal("[Nell] ").withStyle(ChatFormatting.AQUA).append(Component.literal(text).withStyle(ChatFormatting.WHITE)));
    }

    private static void aside(ServerPlayer player, String text) { player.sendSystemMessage(Component.literal(" " + text).withStyle(ChatFormatting.GRAY)); }

    private static List<Log> read(Site site, UUID player, Visit visit) {
        var logs = HangingFoundry.logs(site.key(), player);
        var out = new ArrayList<Log>();
        for (int i = 0; i < logs.size(); i++) if (visit.progress.of(HangingFoundry.LOGS).contains(String.valueOf(i + 1))) out.add(logs.get(i));
        return out;
    }

    private static void read(ServerPlayer player, Site site, String number) {
        var logs = HangingFoundry.logs(site.key(), player.getUUID());
        for (int i = 0; i < logs.size(); i++) {
            if (!number.equals(String.valueOf(i + 1))) continue;
            ExpeditionRuntime.say(player, site, "Work log " + number + ", the last good pour: " + logs.get(i).text() + ".");
            ExpeditionRuntime.sound(player, SoundEvents.BOOK_PAGE_TURN, 1.0f, 0.9f);
            ExpeditionRuntime.report(player, site, HangingFoundry.LOGS, number);
        }
    }

    private static void keep(ServerPlayer player, Visit visit, Pour pour) {
        visit.dials = new ArrayList<>(pour.save());
        ExpeditionRecords.get(player.server).setDirty();
        ExpeditionRuntime.moved(player);
    }

    private void open(ServerPlayer player, ServerLevel level, BlockPos pos, Site site, Visit visit, Valve valve) {
        if (done(visit, HangingFoundry.CAST)) {
            if (!visit.beaten.contains(Expedition.LEAD)) GarrisonRuntime.ensurePost(level, site.key(), Expedition.LEAD);
            ExpeditionRuntime.tell(player, "The Ball is cast. This valve has done its work.", ChatFormatting.GRAY);
            return;
        }
        var left = Foreman.left(visit.beaten);
        if (!left.isEmpty()) {
            ExpeditionRuntime.refuse(player, "Three locks hold this valve. Still missing: the key of " + left.stream().map(Foreman::title).collect(Collectors.joining(", ")) + ".");
            for (var foreman : left) GarrisonRuntime.ensurePost(level, site.key(), foreman.post());
            return;
        }
        expire(player, level, site, visit);
        long now = level.getGameTime();
        var before = pour(visit);
        if (before.opened().contains(valve)) {
            ExpeditionRuntime.tell(player, "The " + valve.title() + " is open already.", ChatFormatting.GRAY);
            return;
        }
        var pour = before.open(valve, now);
        if (!pour.full()) {
            keep(player, visit, pour);
            paint(player, level, site, Set.copyOf(pour.opened()));
            burst(player, level, pos);
            if (before.opened().isEmpty()) ExpeditionRuntime.say(player, site, "The " + valve.title() + " is open and the metal runs. You have " + Pour.SECONDS + " seconds to open the other three.");
            else ExpeditionRuntime.tell(player, "The " + valve.title() + " is open. " + (Valve.values().length - pour.opened().size()) + " to go!", ChatFormatting.GOLD);
            ExpeditionRuntime.sound(player, SoundEvents.BUCKET_EMPTY_LAVA, 1.0f, 0.8f);
        } else if (pour.right(HangingFoundry.order(site.key(), player.getUUID()))) {
            keep(player, visit, Pour.NONE);
            burst(player, level, pos);
            ExpeditionRuntime.say(player, site, "The last of the metal runs in, and the seams close. The great Poke Ball is cast!");
            ExpeditionRuntime.sound(player, SoundEvents.ANVIL_USE, 0.8f, 0.6f);
            ExpeditionRuntime.report(player, site, HangingFoundry.CAST, Expedition.DONE);
            draw(player, level, site, visit);
            middle(player, site).ifPresent(at -> level.sendParticles(player, ParticleTypes.FIREWORK, true, at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, 80, 5, 5, 5, 0.12));
        } else {
            keep(player, visit, Pour.NONE);
            paint(player, level, site, Set.of());
            ExpeditionRuntime.say(player, site, "The colours run into each other and the casting cracks: that was not the order in the logs. The mould is empty again, so take your time and plan the next pour.");
            ExpeditionRuntime.sound(player, SoundEvents.GLASS_BREAK, 1.0f, 0.6f);
        }
    }

    /** Ends a pour whose time is up. */
    private void expire(ServerPlayer player, ServerLevel level, Site site, Visit visit) {
        if (visit.dials.isEmpty() || done(visit, HangingFoundry.CAST) || !pour(visit).set(level.getGameTime())) return;
        keep(player, visit, Pour.NONE);
        paint(player, level, site, Set.of());
        ExpeditionRuntime.say(player, site, "The metal set before every valve was open. It drains back into the crucible. Plan the order first, then open all four without a stop.");
        ExpeditionRuntime.sound(player, SoundEvents.LAVA_EXTINGUISH, 1.0f, 0.8f);
    }

    @Override
    void tick(ServerPlayer player, ServerLevel level, Site site, Visit visit) {
        if (visit.dials.isEmpty()) return;
        expire(player, level, site, visit);
        var pour = pour(visit);
        if (pour.running() && pour.left(level.getGameTime()) <= 15) ExpeditionRuntime.sound(player, SoundEvents.NOTE_BLOCK_HAT.value(), 0.7f, 1.0f);
    }

    @Override
    void beaten(ServerPlayer player, Site site, String post) {
        ExpeditionRuntime.report(player, site, HangingFoundry.KEYS, post);
        var left = Foreman.left(ExpeditionRecords.get(player.server).visit(site.key(), player.getUUID()).beaten);
        if (!left.isEmpty()) ExpeditionRuntime.say(player, site, "You have a valve key. Next: " + left.getFirst().title() + ", " + left.getFirst().where() + ".");
    }

    private static void burst(ServerPlayer player, ServerLevel level, BlockPos at) {
        level.sendParticles(player, ParticleTypes.LAVA, true, at.getX() + 0.5, at.getY() + 1.2, at.getZ() + 0.5, 12, 0.4, 0.3, 0.4, 0.1);
    }

    // ------------------------------------------------------------------ what only this player sees
    @Override
    void draw(ServerPlayer player, ServerLevel level, Site site, Visit visit) {
        Set<Valve> poured = done(visit, HangingFoundry.CAST) ? EnumSet.allOf(Valve.class) : Set.copyOf(pour(visit).opened());
        if (!poured.isEmpty()) paint(player, level, site, poured);
    }

    private static Optional<BlockPos> middle(ServerPlayer player, Site site) {
        for (var fixture : ExpeditionRecords.get(player.server).fixtures(site.key()).values())
            if (fixture.table().endsWith("/secret_" + INSIDE)) return Optional.of(fixture.pos().above(MIDDLE_UP));
        return Optional.empty();
    }

    /** The Ball as this player sees it: the parts they poured in colour, the rest in the bare metal that is really there. One packet, or it would build up in rows. */
    private static void paint(ServerPlayer player, ServerLevel level, Site site, Set<Valve> poured) {
        middle(player, site).ifPresent(middle -> {
            var packets = new ArrayList<Packet<? super ClientGamePacketListener>>();
            for (var at : BlockPos.betweenClosed(middle.offset(-BALL, -BALL, -BALL), middle.offset(BALL, BALL, BALL))) {
                if (!level.isLoaded(at)) continue;
                var state = level.getBlockState(at);
                part(state.getBlock()).ifPresent(valve -> packets.add(new ClientboundBlockUpdatePacket(at.immutable(), poured.contains(valve) ? colour(valve).defaultBlockState() : state)));
            }
            if (!packets.isEmpty()) player.connection.send(new ClientboundBundlePacket(packets));
        });
    }

    /** Which valve pours the part of the Ball that is made of this (tools/expeditions/hanging_foundry.py). */
    private static Optional<Valve> part(Block bare) {
        if (bare == Blocks.POLISHED_ANDESITE) return Optional.of(Valve.RED);
        if (bare == Blocks.SMOOTH_STONE) return Optional.of(Valve.WHITE);
        if (bare == Blocks.POLISHED_DEEPSLATE) return Optional.of(Valve.BLACK);
        return bare == Blocks.CHISELED_DEEPSLATE ? Optional.of(Valve.GOLD) : Optional.empty();
    }

    private static Block colour(Valve valve) {
        return switch (valve) {
            case RED -> Blocks.RED_CONCRETE;
            case WHITE -> Blocks.WHITE_CONCRETE;
            case BLACK -> Blocks.BLACK_CONCRETE;
            case GOLD -> Blocks.OCHRE_FROGLIGHT;
        };
    }

    @Override
    List<String> answer(String site, UUID player) { return HangingFoundry.order(site, player).stream().map(Valve::id).toList(); }
}
