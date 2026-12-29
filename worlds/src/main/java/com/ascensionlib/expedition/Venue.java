package com.ascensionlib.expedition;

import com.ascensionlib.expedition.ExpeditionRecords.Visit;
import com.ascensionlib.expedition.Expeditions.Site;
import com.ascensionlib.expedition.Expeditions.Thing;
import com.cobbleascend.domain.v1.Expedition;
import com.cobbleascend.domain.v1.Garrison;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * What only one expedition has: its people and their words, and what its working blocks do. Everything the expeditions share (the tracker, the hints, the
 * chests, the battles) is in {@link ExpeditionRuntime} and {@link com.ascensionlib.laboratory.GarrisonRuntime} and asks here.
 */
public abstract class Venue {
    /**
     * Someone who stands at an expedition.
     *
     * @param level    the light level of their marker in the templates
     * @param post     who they are, for someone a player deals with once ("" for a guard); written into saves: never rename
     * @param name     their name, or "" to take one from their NPC class
     * @param title    how they sign what they say
     * @param npcClass their NPC class under {@code ascensionlib:}
     * @param skin     their kind of skin (TrainerLooks)
     * @param friendly never battles; a click on them is a click on their {@code folk_<post>} console
     * @param backToWay stands with their back to the longest way out: they guard it
     * @param look     which way they look in the plan, before the place was turned, or null to work it out from what is around them. On open ground several ways
     *                 out are equally long, and which one wins depends on how the place was turned: whoever stands there needs this
     */
    public record Person(int level, String post, Garrison.Marker marker, String name, String title, String npcClass, String skin, boolean friendly, boolean backToWay, Direction look) {
        public Person(int level, String post, Garrison.Marker marker, String name, String title, String npcClass, String skin, boolean friendly, boolean backToWay) {
            this(level, post, marker, name, title, npcClass, skin, friendly, backToWay, null);
        }

        public Person looking(Direction look) { return new Person(level, post, marker, name, title, npcClass, skin, friendly, backToWay, look); }
    }

    /** Light blocks brighter than this are never a person's marker. */
    public static final int HIGHEST_MARKER = 8;

    /** Bundles hold at most 4096 packets. */
    private static final int BUNDLE = 4000;

    private final Expedition expedition;
    private final List<Person> people;

    protected Venue(Expedition expedition, List<Person> people) {
        this.expedition = expedition;
        this.people = List.copyOf(people);
    }

    public final Expedition expedition() { return expedition; }

    public final List<Person> people() { return people; }

    public final Optional<Person> person(int lightLevel) {
        return people.stream().filter(person -> person.level() == lightLevel).findFirst();
    }

    public final Optional<Person> person(String post) {
        return people.stream().filter(person -> !post.isEmpty() && person.post().equals(post)).findFirst();
    }

    /** Whoever has this post, or a guard of this rank, of this NPC class where a place has several kinds: someone is always found for a trainer that stands here. */
    public final Person personFor(String post, Garrison.Rank rank, String npcClass) {
        var guards = people.stream().filter(person -> person.post().isEmpty() && person.marker().rank() == rank).toList();
        return person(post).or(() -> guards.stream().filter(person -> person.npcClass().equals(npcClass)).findFirst()).or(() -> guards.stream().findFirst()).orElse(people.getFirst());
    }

    // ---- what the people say
    /** The Pokemon that stands at this person's post as the boss, in their stead; null for a person. */
    public com.ascensionlib.laboratory.BossFight.Boss boss(Person person) { return null; }

    /** Shouted when a trainer has spotted a player; {@code pick} is 0 or 1. */
    public abstract String shout(Person person, int pick);
    /** What someone with a post says to a player whose turn with them has not come ({@link #notYet}). */
    public abstract String waits(Person person);
    /** What they say to a player who beat them too early. */
    public abstract String tooEarly(Person person);
    /** What someone with a post says when beaten. */
    public abstract String yields(Person person);

    // ---- what the blocks do
    /** The step a working block belongs to and its mark there, if it has one. */
    abstract Optional<String[]> mark(String thing);

    /** A player used a working block (or spoke to its owner). Not called for the briefing, for chests, or during a battle. */
    abstract void use(ServerPlayer player, ServerLevel level, BlockPos pos, Site site, Visit visit, Thing thing);

    /** Somebody with a post, other than the lead, was beaten when it counted. */
    abstract void beaten(ServerPlayer player, Site site, String post);

    /** Whether this person will battle the player later, but not yet: the lead, until the steps before are done. */
    boolean notYet(Visit visit, Person person) {
        return person.post().equals(Expedition.LEAD) && expedition.missing(expedition.step(Expedition.LEAD), visit.progress).isPresent();
    }

    /** Whether the guards leave this player alone from now on. */
    boolean standsDown(Visit visit) { return visit.beaten.contains(Expedition.LEAD); }

    /** Whether the boss, beaten, kneels before this player and waits for them. */
    boolean kneels(ServerPlayer player, Visit visit) { return false; }

    /** The player clicked the kneeling boss, or pressed the send-out key at it with the Pokemon {@code named} selected (null for a click). */
    void kneeling(ServerPlayer player, ServerLevel level, Site site, Visit visit, net.minecraft.world.entity.Entity boss, UUID named) {}

    /** What the tracker reads. */
    String tracker(Visit visit) { return expedition.tracker(visit.progress); }

    /** What the tracker reads at this game tick, for a place with something that runs against the clock. */
    String tracker(Visit visit, long now) { return tracker(visit); }

    /** Called twice a second while the player is here. */
    void tick(ServerPlayer player, ServerLevel level, Site site, Visit visit) {}

    /** Called every tick while the player is here, for a place that has to notice something quick. */
    void step(ServerPlayer player, ServerLevel level, Site site, Visit visit) {}

    /** The player has gone: from the place, or from the server. */
    void left(UUID player) {}

    /** Why a hidden chest will not open to this player yet; empty when it does. */
    Optional<String> shut(Visit visit, String secret) { return Optional.empty(); }

    /** Whether using this block would bring the player further now: it sparkles. */
    boolean wants(Visit visit, Thing thing) {
        var mark = mark(thing.id());
        if (mark.isEmpty()) return false;
        var step = expedition.step(mark.get()[0]);
        return !expedition.finished(step, visit.progress) && !visit.progress.of(step.id()).contains(mark.get()[1]) && expedition.missing(step, visit.progress).isEmpty();
    }

    /** Draws what only this player sees, on arrival, after every step and now and then in between: a chunk that comes back shows the real blocks again. */
    void draw(ServerPlayer player, ServerLevel level, Site site, Visit visit) {}

    /** This player's answer to the puzzle, for tests. */
    abstract List<String> answer(String site, UUID player);

    // ------------------------------------------------------------------ what only one player sees
    /** The side a console is used from, if it stands there and its chunk is loaded. */
    static Optional<Direction> front(ServerLevel level, BlockPos console) {
        if (!level.isLoaded(console) || !level.getBlockState(console).hasProperty(BlockStateProperties.ORIENTATION)) return Optional.empty();
        return Optional.of(level.getBlockState(console).getValue(BlockStateProperties.ORIENTATION).front()).filter(front -> front.getAxis().isHorizontal());
    }

    /** The light blocks of this level in a box: cells a generator has marked for something only one player will see there. Chunks that are not loaded are skipped. */
    static List<BlockPos> lights(ServerLevel level, BlockPos from, BlockPos to, int light) {
        var out = new ArrayList<BlockPos>();
        for (var at : BlockPos.betweenClosed(from, to)) {
            if (!level.isLoaded(at)) continue;
            var state = level.getBlockState(at);
            if (state.is(Blocks.LIGHT) && state.getValue(BlockStateProperties.LEVEL) == light) out.add(at.immutable());
        }
        return out;
    }

    /** Every block like this in a big box. Chunks that are not loaded are skipped, and so is every section that holds none. */
    static List<BlockPos> cells(ServerLevel level, BlockPos from, BlockPos to, Predicate<BlockState> like) {
        var out = new ArrayList<BlockPos>();
        for (int cx = from.getX() >> 4; cx <= to.getX() >> 4; cx++) for (int cz = from.getZ() >> 4; cz <= to.getZ() >> 4; cz++) {
            var chunk = level.getChunkSource().getChunkNow(cx, cz);
            if (chunk == null) continue;
            for (int cy = Math.max(from.getY() >> 4, chunk.getMinSection()); cy <= Math.min(to.getY() >> 4, chunk.getMaxSection() - 1); cy++) {
                var section = chunk.getSection(chunk.getSectionIndexFromSectionY(cy));
                if (section.hasOnlyAir() || !section.maybeHas(like)) continue;
                for (int i = 0; i < 4096; i++) {
                    int x = (cx << 4) + (i & 15), y = (cy << 4) + (i >> 8), z = (cz << 4) + (i >> 4 & 15);
                    if (x < from.getX() || x > to.getX() || y < from.getY() || y > to.getY() || z < from.getZ() || z > to.getZ()) continue;
                    if (like.test(section.getBlockState(x & 15, y & 15, z & 15))) out.add(new BlockPos(x, y, z));
                }
            }
        }
        return out;
    }

    /** Many blocks as this player should see them, all at once. */
    static void send(ServerPlayer player, Map<BlockPos, BlockState> seen) {
        var packets = new ArrayList<Packet<? super ClientGamePacketListener>>();
        seen.forEach((cell, state) -> packets.add(new ClientboundBlockUpdatePacket(cell, state)));
        for (int from = 0; from < packets.size(); from += BUNDLE) player.connection.send(new ClientboundBundlePacket(packets.subList(from, Math.min(packets.size(), from + BUNDLE))));
    }

    /** One block as this player should see it; {@code null} for what is really there. */
    static void send(ServerPlayer player, ServerLevel level, BlockPos at, Block block) {
        if (level.isLoaded(at)) player.connection.send(new ClientboundBlockUpdatePacket(at, block == null ? level.getBlockState(at) : block.defaultBlockState()));
    }
}
