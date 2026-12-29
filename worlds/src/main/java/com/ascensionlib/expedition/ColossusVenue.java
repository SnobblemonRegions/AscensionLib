package com.ascensionlib.expedition;

import com.ascensionlib.laboratory.BossFight;
import com.ascensionlib.expedition.ExpeditionRecords.Visit;
import com.ascensionlib.expedition.Expeditions.Site;
import com.ascensionlib.expedition.Expeditions.Thing;
import com.ascensionlib.expedition.Props.Shape;
import com.ascensionlib.laboratory.GarrisonRuntime;
import com.cobbleascend.domain.v1.Expedition;
import com.cobbleascend.domain.v1.Garrison.Marker;
import com.cobbleascend.domain.v1.Garrison.Rank;
import com.cobbleascend.domain.v1.SleepingColossus;
import com.cobbleascend.domain.v1.SleepingColossus.Finder;
import com.cobbleascend.domain.v1.SleepingColossus.Game;
import com.cobbleascend.domain.v1.SleepingColossus.Picture;
import com.cobbleascend.domain.v1.SleepingColossus.Stones;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleOptions;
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
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** The Sleeping Colossus: three stolen stones, a sliding picture between a stone giant's feet, and a heart that beats again once it is whole. */
final class ColossusVenue extends Venue {
    /** Slow at first (its Slow Start), so there is time to hurt it before it calls. The NPC class colossus_boss has the same team, for players without the battle mod. */
    static final BossFight.Boss REGIGIGAS = new BossFight.Boss("regigigas level=64 moves=bodypress,rockslide,earthquake,heavyslam held_item=cobblemon:focus_sash",
            List.of("regirock level=60", "regice level=60", "registeel level=60"));
    private static final String CHIEF = "dagmar";
    private static final String EXPLORER = "nesta", FOLK = "folk_", ASKED = "asked_nesta", RULES = "rules";
    /** Kept with the visit: they were told why Regigigas kneels; they have chosen a Pokemon here. */
    private static final String KNELT = "knelt", CHOSEN = "chosen";
    static final String POWER = "colossal_will";
    /** Ticks an offer stands before it has to be made again, and how long Regigigas stays once it has given its strength. */
    private static final int OFFER = 600, FAREWELL = 80;
    // the plan, from the picture's middle on the ground (tools/expeditions/sleeping_colossus.py)
    private static final int RULES_X = 6, RULES_Z = -10, APART = 4, WALL_Z = 14, WALL_FOOT = 2, WALL_SIDE = 12;
    private static final int DOOR = 9, DOOR_Z = 40, DOOR_LOW = 27, DOOR_HIGH = 32, DOOR_WIDE = 3;
    private static final int GIANT_WIDE = 34, GIANT_HIGH = 80, GIANT_DEEP = 72;
    private static final Vec3 HEART = new Vec3(0, 36, 57), EYE = new Vec3(4.5, 65.5, 45);
    /** After this many moves the next stone sparkles by itself: nobody has to leave with the picture broken. */
    private static final int GLOW = 40;
    /** Ticks a stone takes to slide; ticks between two moves of the heart's rings, and how far they turn. */
    private static final int SLIDE = 8, BEAT = 20, DEGREES = 24;
    private static final float RING = 5.7f;
    /** How high the drawing over the notes begins: over the console's sign. */
    private static final double NOTE = 2.6;

    private static final class Sight {
        final Props props = new Props();
        Map<String, Shape> court = Map.of();
        Middle middle;
        boolean awake;
        int on = -1;                                                      // the place they stand on
        boolean spent;                                                    // one stone for one crouch
    }

    private final Map<UUID, Sight> sights = new HashMap<>();
    /** What Regigigas has offered a player, and until when: the next click on it accepts, if nothing has changed. */
    private record Offer(UUID pokemon, long revision, long until) {}
    private final Map<UUID, Offer> offers = new HashMap<>();
    /** The Pokemon that is just being given the power, and until when. */
    private record Gift(net.minecraft.world.entity.Entity pokemon, long until) {}
    private final Map<UUID, Gift> gifts = new HashMap<>();

    ColossusVenue() {
        super(SleepingColossus.EXPEDITION, List.of(
                new Person(1, "", new Marker(Rank.GRUNT, false), "", "Relic Hunter", "relic_grunt", "relic_hunter", false, false),
                new Person(5, "", new Marker(Rank.GRUNT, true), "", "Relic Hunter", "relic_grunt", "relic_hunter", false, false),
                finder(2, Finder.BRANNOC, Direction.NORTH), finder(4, Finder.TAMSIN, Direction.WEST), finder(6, Finder.HEDDA, Direction.SOUTH),
                new Person(3, Expedition.LEAD, new Marker(Rank.HEAD, false), "", "Regigigas", "colossus_boss", "relic_dagmar", false, false).looking(Direction.NORTH),
                new Person(8, CHIEF, new Marker(Rank.GRUNT, false), "Chief Dagmar", "Chief Dagmar", "relic_folk", "relic_dagmar", true, false).looking(Direction.NORTH),
                new Person(7, EXPLORER, new Marker(Rank.GRUNT, false), "Nesta", "Nesta", "relic_folk", "relic_nesta", true, false).looking(Direction.NORTH)));
    }

    private static Person finder(int level, Finder who, Direction look) {
        return new Person(level, who.post(), new Marker(Rank.LIEUTENANT, false), "", who.title(), "relic_" + who.post(), "relic_" + who.post(), false, false).looking(look);
    }

    @Override public BossFight.Boss boss(Person person) { return person.post().equals(Expedition.LEAD) ? REGIGIGAS : null; }

    @Override
    public String shout(Person person, int pick) {
        return switch (person.post()) {
            case "brannoc" -> new String[] {"Out of my camp! This hand is taken!", "Finders, keepers! And I found it first!"}[pick];
            case "tamsin" -> new String[] {"You climbed all the way up here? Then I will send you all the way back down!", "Careful, the shoulder is slippery. So am I!"}[pick];
            case "hedda" -> new String[] {"Shh! You will wake it up. Let us settle this quietly!", "This stone is older than your whole family. Hands off!"}[pick];
            case Expedition.LEAD -> new String[] {"The floor shakes. Regigigas turns to you, slowly, and raises its fists!", "Stone grinds on stone. The guardian of the heart steps in your way!"}[pick];
            default -> new String[] {"This is our dig! Go and find your own giant!", "Another treasure hunter! We were here first!"}[pick];
        };
    }

    @Override public String waits(Person person) { return "It stands as still as a statue. As long as the giant sleeps, its guardian sleeps too."; }
    @Override public String tooEarly(Person person) { return "It sinks back into its sleep. Wake the giant first, and its guardian will wake for good."; }

    @Override
    public String yields(Person person) {
        return switch (person.post()) {
            case "brannoc" -> "Fine, take your pebble. My tent stays.";
            case "tamsin" -> "All that climbing, for nothing. Here is the stone.";
            case "hedda" -> "Take it. But put it back gently, it is very old.";
            default -> "Regigigas lowers its fists, and the floor shakes once more as it sinks to one knee before you. The way behind the heart is free.";
        };
    }

    // ------------------------------------------------------------------ where a player is
    private boolean done(Visit visit, String step) { return expedition().finished(expedition().step(step), visit.progress); }

    private static Game game(Site site, ServerPlayer player, Visit visit) { return Game.load(visit.dials, SleepingColossus.start(site.key(), player.getUUID())); }

    @Override
    String tracker(Visit visit) {
        var step = expedition().current(visit.progress).map(Expedition.Step::id).orElse("");
        var left = Finder.left(visit.beaten);
        if (step.equals(SleepingColossus.STONES) && !left.isEmpty())
            return "Get the stone from " + left.getFirst().title() + ", " + left.getFirst().where() + " " + (Finder.values().length - left.size()) + "/" + Finder.values().length;
        if (step.equals(SleepingColossus.PICTURE)) return super.tracker(visit) + ": crouch on a stone beside the gap";
        return waits(visit) ? super.tracker(visit) + " | Regigigas kneels: send a Pokemon to it" : super.tracker(visit);
    }

    // ------------------------------------------------------------------ being chosen
    private static boolean waits(Visit visit) { return visit.beaten.contains(Expedition.LEAD) && !visit.notes.contains(CHOSEN); }

    @Override boolean kneels(ServerPlayer player, Visit visit) { return waits(visit) || gifts.containsKey(player.getUUID()); }

    private static void explain(ServerPlayer player, Site site) {
        ExpeditionRuntime.say(player, site, "Regigigas kneels before you. No ball can hold it: it is the heart of this Colossus, and without it the giant would crumble.");
        aside(player, "But hardly anybody ever stands up to it. It offers its strength to one of your Pokemon: a Unique that nothing else in the world can give.");
        aside(player, "Look at Regigigas and send out the Pokemon it should choose, or right-click it when that Pokemon is out already. Take your time: it waits for you, even if you leave and come back.");
    }

    @Override
    void kneeling(ServerPlayer player, ServerLevel level, Site site, Visit visit, net.minecraft.world.entity.Entity boss, UUID named) {
        var service = com.ascensionlib.AscensionApi.service().orElse(null);
        if (service == null || !waits(visit)) return;
        if (com.cobblemon.mod.common.battles.BattleRegistry.getBattleByParticipatingPlayer(player) != null) {
            ExpeditionRuntime.refuse(player, "Finish your battle first.");
            return;
        }
        try {
            if (service.hasBestowed(player, site.key())) {                // the server stopped before this was written down
                chosen(player, visit);
                aside(player, "Regigigas has given you its strength here already.");
                return;
            }
            var offered = offers.get(player.getUUID());
            com.cobblemon.mod.common.pokemon.Pokemon pokemon = null;
            for (var member : com.cobblemon.mod.common.Cobblemon.INSTANCE.getStorage().getParty(player)) {
                if (named != null) {
                    if (!member.getUuid().equals(named)) continue;
                    pokemon = member;
                    if (member.getEntity() == null) sendOut(player, level, member);
                    break;
                }
                var out = member.getEntity();
                if (out == null || out.isRemoved() || out.level() != level || out.distanceTo(boss) > 32) continue;
                if (offered != null && offered.pokemon.equals(member.getUuid())) {
                    pokemon = member;                                     // the one it is looking at, wherever the others stand
                    break;
                }
                if (pokemon == null || out.distanceToSqr(boss) < pokemon.getEntity().distanceToSqr(boss)) pokemon = member;
            }
            if (pokemon == null) {
                explain(player, site);
                return;
            }
            var profile = service.reconcile(pokemon).orElse(null);
            String name = pokemon.getDisplayName(false).getString();
            if (profile == null) {
                ExpeditionRuntime.refuse(player, name + " has no ascension profile. An Ascension Sigil gives it one.");
                return;
            }
            var offer = offers.remove(player.getUUID());
            long now = level.getGameTime();
            if (named != null || offer == null || !offer.pokemon.equals(pokemon.getUuid()) || offer.revision != profile.revision() || now > offer.until) {
                if (offer(player, site, service, pokemon, profile, name)) offers.put(player.getUUID(), new Offer(pokemon.getUuid(), profile.revision(), now + OFFER));
                return;
            }
            boolean first = service.store().chosenPokemon(player.getUUID()).isEmpty();
            service.bestow(player, pokemon, POWER, site.key(), profile.revision());
            chosen(player, visit);
            if (pokemon.getEntity() != null) gifts.put(player.getUUID(), new Gift(pokemon.getEntity(), now + FAREWELL));
            ExpeditionRuntime.say(player, site, "High above, the eyes of the giant blaze. Regigigas lays its strength into " + name + ": it now holds Colossal Will!");
            aside(player, "Regigigas will watch over the heart again. If you stand up to it in another Colossus, you may choose anew.");
            ExpeditionRuntime.sound(player, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 0.7f);
            ExpeditionRuntime.sound(player, SoundEvents.WARDEN_HEARTBEAT, 2.0f, 0.5f);
            if (first) player.server.getPlayerList().broadcastSystemMessage(Component.literal("Regigigas has acknowledged " + player.getGameProfile().getName() + ".").withStyle(ChatFormatting.GOLD), false);
            org.slf4j.LoggerFactory.getLogger("ascensionlib").info("Regigigas gave {} to {} of {} at {}", POWER, pokemon.getUuid(), player.getGameProfile().getName(), site.key());
        } catch (IllegalStateException | com.cobbleascend.store.StoreException | com.cobbleascend.domain.v1.CraftException refused) {
            ExpeditionRuntime.refuse(player, refused.getMessage());
        }
    }

    /** Beside the player, where there is room: before them kneels Regigigas. */
    private static void sendOut(ServerPlayer player, ServerLevel level, com.cobblemon.mod.common.pokemon.Pokemon pokemon) {
        if (pokemon.isFainted()) return;
        var ahead = Vec3.directionFromRotation(0, player.getYRot());
        var side = new Vec3(-ahead.z, 0, ahead.x);
        var at = player.position();
        for (var way : List.of(side.scale(2), side.scale(-2), ahead.scale(-2))) {
            var there = player.position().add(way);
            if (!level.noCollision(new AABB(there, there).inflate(0.7, 0, 0.7).expandTowards(0, 1.8, 0).move(0, 0.05, 0))) continue;
            at = there;
            break;
        }
        pokemon.sendOutWithAnimation(player, level, at, null, true, null, out -> kotlin.Unit.INSTANCE);
    }

    /** Says what would happen to this Pokemon, before anything does. False when it cannot be chosen. */
    private static boolean offer(ServerPlayer player, Site site, com.ascensionlib.ProfileService service, com.cobblemon.mod.common.pokemon.Pokemon pokemon, com.cobbleascend.domain.v1.ProfileV1 profile, String name) {
        if (service.isFused(pokemon.getUuid())) {
            ExpeditionRuntime.refuse(player, name + " is fused, and a Transcendent takes no other power. Choose another Pokemon.");
            return false;
        }
        var before = service.store().chosenPokemon(player.getUUID()).orElse(null);
        boolean holds = profile.unique() != null && profile.unique().uniqueId().equals(POWER);
        if (holds && pokemon.getUuid().equals(before)) {
            ExpeditionRuntime.refuse(player, name + " holds this power already. Choose another Pokemon, or keep the choice for later.");
            return false;
        }
        var power = service.rules().unique(POWER).orElseThrow();
        ExpeditionRuntime.say(player, site, "Regigigas looks at " + name + ". It would give it the Unique " + power.name() + ".");
        aside(player, "+ " + power.benefit());
        aside(player, "- " + power.drawback());
        aside(player, "It only works for you: it sleeps if this Pokemon is traded away.");
        if (profile.unique() != null && !holds) warn(player, name + " would lose its Unique " + service.rules().unique(profile.unique().uniqueId()).map(u -> u.name()).orElse("") + " for good.");
        if (before != null && !before.equals(pokemon.getUuid()) && !service.isFused(before))
            warn(player, "The power would leave " + com.ascensionlib.ProfileService.owned(player, before).map(old -> old.getDisplayName(false).getString()).orElse("the Pokemon you chose before") + ", which would have no Unique.");
        player.sendSystemMessage(Component.literal(" Right-click Regigigas again to accept.").withStyle(ChatFormatting.GREEN));
        ExpeditionRuntime.sound(player, SoundEvents.WARDEN_HEARTBEAT, 1.0f, 0.7f);
        return true;
    }

    private static void warn(ServerPlayer player, String text) { player.sendSystemMessage(Component.literal(" Careful: " + text).withStyle(ChatFormatting.RED)); }

    private static void chosen(ServerPlayer player, Visit visit) {
        visit.notes.add(CHOSEN);
        ExpeditionRecords.get(player.server).setDirty();
        ExpeditionRuntime.moved(player);
    }

    /** The eyes high above blaze, and light runs from the heart into the Pokemon. */
    private void give(ServerPlayer player, ServerLevel level, Sight sight) {
        var gift = gifts.get(player.getUUID());
        if (gift == null) return;
        if (level.getGameTime() > gift.until) {
            gifts.remove(player.getUUID());
            return;
        }
        for (int s = -1; s <= 1; s += 2) burst(player, level, sight.middle.point(new Vec3(EYE.x * s, EYE.y, EYE.z)), ParticleTypes.END_ROD, 40, 1.2);
        if (gift.pokemon.isRemoved()) return;
        var from = sight.middle.point(HEART);
        var to = gift.pokemon.getBoundingBox().getCenter();
        for (int i = 0; i <= 24; i++) burst(player, level, from.lerp(to, i / 24.0), ParticleTypes.END_ROD, 2, 0.12);
        burst(player, level, to, ParticleTypes.TOTEM_OF_UNDYING, 14, 0.6);
    }

    @Override
    Optional<String[]> mark(String thing) {
        return thing.equals(RULES) ? Optional.of(new String[] {SleepingColossus.PICTURE, Expedition.DONE}) : Optional.empty();
    }

    @Override
    boolean wants(Visit visit, Thing thing) {
        if (thing.id().equals(FOLK + EXPLORER)) return visit.progress.marks().isEmpty() && !visit.notes.contains(ASKED);
        return super.wants(visit, thing) && visit.dials.isEmpty();        // the notes sparkle until the first stone is pushed
    }

    // ------------------------------------------------------------------ doing things
    @Override
    void use(ServerPlayer player, ServerLevel level, BlockPos pos, Site site, Visit visit, Thing thing) {
        if (thing.id().equals(FOLK + EXPLORER)) talk(player, level, site, visit);
        else if (thing.id().equals(FOLK + CHIEF)) chief(player, site, visit);
        else if (thing.id().equals(RULES)) rules(player, site, visit);
    }

    private static String names(List<Finder> left, String between) { return left.stream().map(who -> who.title() + ", " + who.where()).collect(Collectors.joining(between)); }

    private void talk(ServerPlayer player, ServerLevel level, Site site, Visit visit) {
        GarrisonRuntime.ensurePost(level, site.key(), EXPLORER);
        GarrisonRuntime.turnTo(site.key(), EXPLORER, player);
        var left = Finder.left(visit.beaten);
        if (visit.notes.add(ASKED)) {
            ExpeditionRecords.get(player.server).setDirty();
            speak(player, "Look up! It is not a hill, it is a giant, and I think it is only sleeping. The picture at its feet is what wakes it.");
            aside(player, "But relic hunters have broken three stones out of it. " + names(left, "; ") + ".");
            aside(player, "Start with the steps beside the orange tent. One path leads from the hand over both shoulders and back down here.");
        } else if (expedition().complete(visit.progress)) speak(player, "It looked at me! I am sure it did. What a day. Thank you!");
        else if (visit.beaten.contains(Expedition.LEAD)) speak(player, "You stood up to Regigigas? Then go back in. The giant's treasure lies behind its heart.");
        else if (done(visit, SleepingColossus.PICTURE)) speak(player, "Its eyes! And the seal in its chest is open! Take the stairs beside the picture. But something in there is moving, so rest your team first.");
        else if (!left.isEmpty()) speak(player, "The picture still lacks " + (left.size() == 1 ? "a stone. It is with " : left.size() + " stones. They are with ") + names(left, "; and with ") + ".");
        else {
            var game = game(site, player, visit);
            speak(player, "All the stones are back! Now slide them until the picture is whole. Stand on a stone beside the gap and crouch.");
            aside(player, "It should show " + SleepingColossus.picture(site.key(), player.getUUID()).title() + ". There is a drawing over my notes, on the other side of the court.");
            if (game.moves() < SleepingColossus.STUCK) aside(player, "Start with the top row, the one nearest to the giant. If you get stuck, come back to me.");
            else game.stones().next().ifPresent(place -> {
                aside(player, "Stuck? I would push the stone " + side(place, game.stones().gap()) + " next. " + SleepingColossus.way(game.stones()).size() + " good moves are enough from here.");
                point(player, level, site, place);
            });
        }
        for (var who : left) GarrisonRuntime.ensurePost(level, site.key(), who.post());
        ExpeditionRuntime.sound(player, SoundEvents.NOTE_BLOCK_BELL.value(), 0.7f, 1.2f);
    }

    /** The hunters' chief wanted the heart, met what guards it, and has not dared to move since. */
    private void chief(ServerPlayer player, Site site, Visit visit) {
        GarrisonRuntime.turnTo(site.key(), CHIEF, player);
        if (visit.beaten.contains(Expedition.LEAD)) say(player, "It bowed to you! Twenty years I have dug for this heart, and now I do not want it any more. Take what is behind it. You have earned it.");
        else if (!done(visit, SleepingColossus.PICTURE)) {
            say(player, "Shut! Twenty years I have dug for the heart behind this seal, and now it will not open.");
            aside(player, "My hunters broke the stones out of the picture down there, and not one of them can put it back together. Do not look at me like that.");
        } else {
            say(player, "Shh! Not so loud! I only wanted the heart, and then that statue looked at me. It is Regigigas!");
            aside(player, "It is slow at first, so hit it hard right away. When it is hurt it calls Regirock, Regice and Registeel to its side, one after the other.");
            aside(player, "Fighting moves hurt all four of them. Heal your team before you go near it, and do not bother with Poke Balls.");
        }
        ExpeditionRuntime.sound(player, SoundEvents.VILLAGER_AMBIENT, 0.6f, 0.7f);
    }

    private static void say(ServerPlayer player, String text) {
        player.sendSystemMessage(Component.literal("[Chief Dagmar] ").withStyle(ChatFormatting.AQUA).append(Component.literal(text).withStyle(ChatFormatting.WHITE)));
    }

    /** Where a stone lies, seen from the gap by whoever looks at the giant. */
    private static String side(int place, int gap) {
        return place == gap - 1 ? "left of the gap" : place == gap + 1 ? "right of the gap" : place < gap ? "above the gap, towards the giant" : "below the gap, away from the giant";
    }

    private static void speak(ServerPlayer player, String text) {
        player.sendSystemMessage(Component.literal("[Nesta] ").withStyle(ChatFormatting.AQUA).append(Component.literal(text).withStyle(ChatFormatting.WHITE)));
    }

    private static void aside(ServerPlayer player, String text) { player.sendSystemMessage(Component.literal(" " + text).withStyle(ChatFormatting.GRAY)); }

    private void rules(ServerPlayer player, Site site, Visit visit) {
        ExpeditionRuntime.say(player, site, "Nesta's notes: The stones on the ground are a picture, and one stone is missing on purpose. Stand on a stone beside the gap and crouch, and it slides into the gap.");
        aside(player, "The big wall shows the same picture upright. The small drawing over these notes shows how it has to look: " + SleepingColossus.picture(site.key(), player.getUUID()).title() + ".");
        if (done(visit, SleepingColossus.PICTURE)) {
            aside(player, "The picture is whole, and the giant is awake.");
            return;
        }
        var left = Finder.left(visit.beaten);
        if (!left.isEmpty()) aside(player, "Relic hunters have three of its stones. Still to get: " + names(left, "; ") + ".");
    }

    @Override
    void beaten(ServerPlayer player, Site site, String post) {
        ExpeditionRuntime.report(player, site, SleepingColossus.STONES, post);
        var visit = ExpeditionRecords.get(player.server).visit(site.key(), player.getUUID());
        var left = Finder.left(visit.beaten);
        if (!left.isEmpty()) ExpeditionRuntime.say(player, site, "A stone of the picture! Next: " + left.getFirst().title() + ", " + left.getFirst().where() + ".");
        else ExpeditionRuntime.say(player, site, "That was the last stone. Follow the planks down to the stairs: the picture lies in the court between the giant's feet.");
        draw(player, player.serverLevel(), site, visit);
    }

    // ------------------------------------------------------------------ the picture
    /** The middle of the picture on the ground, and which way the plan's south points: a structure may stand turned. */
    private record Middle(BlockPos at, Direction south) {
        BlockPos cell(int x, int y, int z) { return at.relative(south.getCounterClockWise(), x).relative(south, z).above(y); }

        /** From the middle of the block there to these plan coordinates, along the world's axes. */
        Vec3 way(double x, double y, double z) {
            var east = south.getCounterClockWise();
            return new Vec3(east.getStepX() * x + south.getStepX() * z, y, east.getStepZ() * x + south.getStepZ() * z);
        }

        Vec3 point(Vec3 plan) { return at.getCenter().add(way(plan.x, plan.y, plan.z)); }

        /** A box between two corners on the plan. Every box hangs on the same point, so one that moves glides. */
        Shape box(Block block, Vec3 one, Vec3 other, int ease) {
            var a = way(one.x, one.y, one.z);
            var b = way(other.x, other.y, other.z);
            var low = new Vector3f((float) Math.min(a.x, b.x), (float) Math.min(a.y, b.y), (float) Math.min(a.z, b.z));
            var size = new Vector3f((float) Math.abs(a.x - b.x), (float) Math.abs(a.y - b.y), (float) Math.abs(a.z - b.z));
            return new Shape(block.defaultBlockState(), at.getCenter(), low, size, new Quaternionf(), ease);
        }

        /** The place of the picture this block is part of, counted from the top left as somebody sees it who looks at the giant. */
        OptionalInt under(BlockPos block) {
            if (block.getY() != at.getY()) return OptionalInt.empty();
            int dx = block.getX() - at.getX(), dz = block.getZ() - at.getZ();
            var east = south.getCounterClockWise();
            int x = dx * east.getStepX() + dz * east.getStepZ() + APART + 1, z = dx * south.getStepX() + dz * south.getStepZ() + APART + 1;
            int side = SleepingColossus.SIDE, column = side - 1 - Math.floorDiv(x, APART), row = side - 1 - Math.floorDiv(z, APART);
            if (Math.floorMod(x, APART) > 2 || Math.floorMod(z, APART) > 2 || column < 0 || column >= side || row < 0 || row >= side) return OptionalInt.empty();
            return OptionalInt.of(row * side + column);
        }

        static Vec3 lies(int place) { return new Vec3((1 - place % SleepingColossus.SIDE) * APART, 0.5, (1 - place / SleepingColossus.SIDE) * APART); }
    }

    private static Optional<Middle> middle(ServerPlayer player, ServerLevel level, Site site) {
        for (var fixture : ExpeditionRecords.get(player.server).fixtures(site.key()).values())
            if (fixture.table().endsWith("/" + RULES)) return front(level, fixture.pos()).map(Direction::getOpposite).map(south ->
                    new Middle(fixture.pos().below().relative(south, -RULES_Z).relative(south.getClockWise(), RULES_X), south));
        return Optional.empty();
    }

    /** Every tick, or a quick crouch would be missed. */
    @Override
    void step(ServerPlayer player, ServerLevel level, Site site, Visit visit) {
        var sight = sights.get(player.getUUID());
        if (sight == null || sight.middle == null) return;
        if (!player.isCrouching()) sight.spent = false;
        if (!player.onGround() || player.isSpectator() || sight.awake) return;
        int before = sight.on;
        sight.on = sight.middle.under(player.getOnPos()).orElse(-1);
        if (sight.on < 0) return;
        var left = Finder.left(visit.beaten);
        if (!left.isEmpty()) {
            if (sight.on != before) ExpeditionRuntime.tell(player, "Stones are missing. Still to get: " + left.stream().map(who -> who.title() + "'s").collect(Collectors.joining(", ")) + ".", ChatFormatting.RED);
            return;
        }
        var game = game(site, player, visit);
        boolean slides = game.stones().slides(sight.on);
        if (sight.on != before || level.getGameTime() % 20 == 0)
            ExpeditionRuntime.tell(player, slides ? "Crouch to slide this stone into the gap." : sight.on == game.stones().gap() ? "This is the gap. Stand on a stone beside it." : "This stone cannot move. Try one beside the gap.", slides ? ChatFormatting.GREEN : ChatFormatting.GRAY);
        if (!player.isCrouching() || sight.spent) return;
        sight.spent = true;
        if (slides) slide(player, level, site, visit, game, sight);
    }

    private void slide(ServerPlayer player, ServerLevel level, Site site, Visit visit, Game game, Sight sight) {
        if (com.cobblemon.mod.common.battles.BattleRegistry.getBattleByParticipatingPlayer(player) != null) {
            ExpeditionRuntime.refuse(player, "Finish your battle first.");
            return;
        }
        var after = game.slide(sight.on);
        visit.dials = new ArrayList<>(after.save());
        ExpeditionRecords.get(player.server).setDirty();
        ExpeditionRuntime.moved(player);
        ExpeditionRuntime.sound(player, SoundEvents.GRINDSTONE_USE, 0.5f, 0.6f);
        if (after.stones().whole()) {
            ExpeditionRuntime.say(player, site, "The last stone slides home, and the ground trembles. High above you two eyes light up. The giant is awake, and the seal in its chest opens!");
            ExpeditionRuntime.sound(player, SoundEvents.WARDEN_HEARTBEAT, 2.0f, 0.6f);
            ExpeditionRuntime.sound(player, SoundEvents.BEACON_ACTIVATE, 1.0f, 0.6f);
            for (int s = -1; s <= 1; s += 2) burst(player, level, sight.middle.point(new Vec3(EYE.x * s, EYE.y, EYE.z)), ParticleTypes.END_ROD, 60, 1.2);
            ExpeditionRuntime.report(player, site, SleepingColossus.PICTURE, Expedition.DONE);
        } else if (after.moves() == GLOW) ExpeditionRuntime.say(player, site, "The giant stirs in its sleep. From now on the stone you should push next sparkles.");
        draw(player, level, site, visit);
    }

    private static void burst(ServerPlayer player, ServerLevel level, Vec3 at, ParticleOptions what, int count, double wide) {
        level.sendParticles(player, what, true, at.x, at.y, at.z, count, wide, wide, wide, 0.06);
    }

    private static void point(ServerPlayer player, ServerLevel level, Site site, int place) {
        middle(player, level, site).ifPresent(middle -> {
            var at = middle.point(Middle.lies(place));
            level.sendParticles(player, ParticleTypes.HAPPY_VILLAGER, true, at.x, at.y + 0.5, at.z, 14, 0.9, 0.3, 0.9, 0.0);
        });
    }

    // ------------------------------------------------------------------ what only this player sees
    /** One stone of a picture: its body, and on it whatever is cut or inlaid, a run of the same at a time. */
    private interface Face {
        /** A box on it: from the left and the top, in points, and how far it stands out. */
        Shape at(Block block, double left, double top, double right, double bottom, double out);
    }

    private static void stone(Map<String, Shape> out, String name, Picture picture, int stone, boolean awake, Face face) {
        out.put(name, face.at(Blocks.SMOOTH_STONE, 0.05, 0.05, SleepingColossus.GRAIN - 0.05, SleepingColossus.GRAIN - 0.05, 1));
        for (int y = 0; y < SleepingColossus.GRAIN; y++) {
            for (int x = 0; x < SleepingColossus.GRAIN; x++) {
                char what = picture.at(stone, x, y);
                if (what == '.' || x > 0 && picture.at(stone, x - 1, y) == what) continue;
                int end = x;
                while (end < SleepingColossus.GRAIN && picture.at(stone, end, y) == what) end++;
                var block = what == 'o' ? Blocks.GOLD_BLOCK : awake ? Blocks.OCHRE_FROGLIGHT : Blocks.WAXED_OXIDIZED_COPPER;
                out.put(name + "_" + x + y, face.at(block, Math.max(x, 0.05), Math.max(y, 0.05), Math.min(end, SleepingColossus.GRAIN - 0.05), Math.min(y + 1, SleepingColossus.GRAIN - 0.05), 1.6));
            }
        }
    }

    /** The picture on the ground, the same upright on the wall, and the drawing over the notes. */
    private static Map<String, Shape> court(Middle middle, Picture picture, Stones stones, Set<Integer> missing, boolean awake) {
        var out = new LinkedHashMap<String, Shape>();
        double flat = 3.0 / SleepingColossus.GRAIN, small = 0.2;
        for (int place = 0; place < stones.places().size(); place++) {
            int stone = stones.places().get(place), column = place % SleepingColossus.SIDE, row = place / SleepingColossus.SIDE;
            int drawn = place;
            stone(out, "note" + place, picture, place, false, (block, left, top, right, bottom, thick) -> {
                double x = RULES_X + small * (WALL_SIDE / 2.0 - column * SleepingColossus.GRAIN), y = NOTE + small * (WALL_SIDE - drawn / SleepingColossus.SIDE * SleepingColossus.GRAIN);
                return middle.box(block, new Vec3(x - left * small, y - top * small, RULES_Z), new Vec3(x - right * small, y - bottom * small, RULES_Z - 0.06 * thick), 0);
            });
            if (stone == SleepingColossus.GAP && !awake || missing.contains(stone)) continue;
            var lies = Middle.lies(place);
            stone(out, "flat" + stone, picture, stone, awake, (block, left, top, right, bottom, thick) -> middle.box(block, new Vec3(lies.x + 1.5 - left * flat, 0.5, lies.z + 1.5 - top * flat),
                    new Vec3(lies.x + 1.5 - right * flat, 0.5 + 0.05 * thick, lies.z + 1.5 - bottom * flat), SLIDE));
            double x = WALL_SIDE / 2.0 - column * SleepingColossus.GRAIN + 0.5, y = WALL_FOOT + WALL_SIDE - row * SleepingColossus.GRAIN - 0.5;
            stone(out, "wall" + stone, picture, stone, awake, (block, left, top, right, bottom, thick) -> middle.box(block, new Vec3(x - left, y - top, WALL_Z - 0.5), new Vec3(x - right, y - bottom, WALL_Z - 0.5 - 0.2 * thick), SLIDE));
        }
        double half = small * WALL_SIDE / 2;
        out.put("note", middle.box(Blocks.STRIPPED_SPRUCE_WOOD, new Vec3(RULES_X + half + 0.12, NOTE - 0.12, RULES_Z), new Vec3(RULES_X - half - 0.12, NOTE + 0.12 + 2 * half, RULES_Z + 0.12), 0));
        return out;
    }

    @Override
    void draw(ServerPlayer player, ServerLevel level, Site site, Visit visit) {
        var found = middle(player, level, site);
        if (found.isEmpty()) return;
        var middle = found.get();
        var sight = sights.computeIfAbsent(player.getUUID(), key -> new Sight());
        sight.middle = middle;
        sight.awake = done(visit, SleepingColossus.PICTURE);
        var missing = sight.awake ? Set.<Integer>of() : Finder.left(visit.beaten).stream().map(Finder::stone).collect(Collectors.toSet());
        sight.court = court(middle, SleepingColossus.picture(site.key(), player.getUUID()), sight.awake ? Stones.WHOLE : game(site, player, visit).stones(), missing, sight.awake);
        show(player, level, sight);

        var seen = new LinkedHashMap<BlockPos, BlockState>();
        if (sight.awake) {
            var one = middle.cell(-GIANT_WIDE, 0, 0);
            var two = middle.cell(GIANT_WIDE, GIANT_HIGH, GIANT_DEEP);
            for (var cell : cells(level, BlockPos.min(one, two), BlockPos.max(one, two), state -> state.is(Blocks.WAXED_OXIDIZED_COPPER_BULB)))
                seen.put(cell, Blocks.OCHRE_FROGLIGHT.defaultBlockState());
        }
        door(player, level, middle, sight.awake, seen);
        send(player, seen);
    }

    /** The seal is really open, and whoever has not woken the giant is shown stone there: their own game does not walk through it. */
    private static void door(ServerPlayer player, ServerLevel level, Middle middle, boolean open, Map<BlockPos, BlockState> seen) {
        var one = middle.cell(-DOOR_WIDE, DOOR_LOW, DOOR_Z);
        var two = middle.cell(DOOR_WIDE, DOOR_HIGH, DOOR_Z);
        var cells = lights(level, BlockPos.min(one, two), BlockPos.max(one, two), DOOR);
        var body = player.getBoundingBox().inflate(0.5);
        if (!open && cells.stream().anyMatch(cell -> body.intersects(new AABB(cell)))) return;       // never inside somebody
        for (var cell : cells) seen.put(cell, open ? level.getBlockState(cell) : Blocks.CHISELED_DEEPSLATE.defaultBlockState());
    }

    /** The court, and round the heart two golden rings, which turn once the giant is awake. */
    private static void show(ServerPlayer player, ServerLevel level, Sight sight) {
        var all = new LinkedHashMap<>(sight.court);
        var heart = sight.middle.point(HEART);
        double angle = sight.awake ? Math.toRadians(level.getGameTime() / BEAT * DEGREES % 360) : 0.6;
        float wide = (float) (2 * RING * Math.tan(Math.PI / 8)) + 0.15f;
        for (int ring = 0; ring < 2; ring++) {
            var turn = new Quaternionf().rotateY((float) (ring == 0 ? angle : -angle)).rotateX(ring == 0 ? 0.5f : -0.9f);
            for (int i = 0; i < 8; i++) all.put("ring" + ring + "_" + i, new Shape(Blocks.GOLD_BLOCK.defaultBlockState(), heart, new Vector3f(-wide / 2, RING - 0.2f + ring * 0.5f, -0.2f), new Vector3f(wide, 0.4f, 0.4f),
                    new Quaternionf(turn).rotateZ((float) (i * Math.PI / 4)), BEAT));
        }
        sight.props.show(player, all);
    }

    @Override
    void tick(ServerPlayer player, ServerLevel level, Site site, Visit visit) {
        var sight = sights.get(player.getUUID());
        if (sight == null || sight.middle == null) return;
        show(player, level, sight);
        long time = level.getGameTime();
        give(player, level, sight);
        if (waits(visit) && !com.ascensionlib.laboratory.BossFight.fights(player) && player.distanceToSqr(sight.middle.point(HEART)) < 20 * 20 && visit.notes.add(KNELT)) {
            ExpeditionRecords.get(player.server).setDirty();
            explain(player, site);
            com.ascensionlib.feature.FeatureEvents.COLOSSUS_BEATEN.invoker().beaten(player);
        }
        if (sight.awake) {
            var heart = sight.middle.point(HEART);
            if (time % 40 < 10 && player.distanceToSqr(heart) < 20 * 20) {
                ExpeditionRuntime.sound(player, SoundEvents.WARDEN_HEARTBEAT, 0.6f, 0.8f);
                burst(player, level, heart, ParticleTypes.WAX_ON, 20, 3.2);
            }
        } else if (time % 20 < 10 && Finder.left(visit.beaten).isEmpty()) {
            var game = game(site, player, visit);
            if (game.moves() >= GLOW) game.stones().next().ifPresent(place -> point(player, level, site, place));
        }
    }

    @Override
    void left(UUID player) {
        offers.remove(player);
        gifts.remove(player);
        var sight = sights.remove(player);
        if (sight != null) sight.props.clear();
    }

    @Override
    List<String> answer(String site, UUID player) {
        return List.of("picture " + SleepingColossus.picture(site, player), "push " + SleepingColossus.way(SleepingColossus.start(site, player)).stream().map(String::valueOf).collect(Collectors.joining(" ")));
    }
}
