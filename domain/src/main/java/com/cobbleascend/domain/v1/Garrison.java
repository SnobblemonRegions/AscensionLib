package com.cobbleascend.domain.v1;

import java.util.Locale;
import java.util.Optional;

/**
 * The rules of a guarded laboratory's trainers (docs/LABORATORY-DESIGN.md, "The Security Lab"): who they are, how they notice a player, and how a
 * challenge plays out. Pure arithmetic with no Minecraft types, so the whole of it is unit tested; the mod only supplies positions, line of sight and
 * the clock. A trainer holds a post or walks a short patrol; when it sees a player it shouts, walks up and challenges them to a battle, as in the games.
 */
public final class Garrison {
    private Garrison() {}

    /** The three ranks. The id is part of a spawned trainer's entity tag and its NPC class ({@code ascensionlib:lab_<id>}): never rename. */
    public enum Rank {
        GRUNT("grunt", "Security Guard", 36, 8),
        LIEUTENANT("lieutenant", "Security Lieutenant", 48, 8),
        HEAD("head", "Head of Security", 60, 0);

        private final String id;
        private final String title;
        private final int level;
        private final int levelSpread;

        Rank(String id, String title, int level, int levelSpread) {
            this.id = id;
            this.title = title;
            this.level = level;
            this.levelSpread = levelSpread;
        }

        public String id() { return id; }
        public String title() { return title; }
        /** The level the trainer is created at, and the lowest its pool Pokemon come at. The Head's party is fixed and names its own levels. */
        public int level() { return level; }
        /** How far above {@link #level()} a pool Pokemon can be: the party entries' {@code levelVariation} in {@code npcs/lab_<id>.json}. */
        public int levelSpread() { return levelSpread; }

        public static Rank fromId(String id) {
            for (var rank : values()) if (rank.id.equals(id.toLowerCase(Locale.ROOT))) return rank;
            throw new IllegalArgumentException("Unknown garrison rank: " + id);
        }
    }

    /** What a marker in a structure template stands for: a trainer of this rank, holding a post or walking a patrol. */
    public record Marker(Rank rank, boolean patrol) {}

    /**
     * The marker blocks are {@code minecraft:light} blocks, which a survival player cannot obtain: level 1 a guard's post, 2 a lieutenant's, 3 the head's,
     * 5 a guard's patrol, 4 a lieutenant's patrol. The mod replaces each with air and puts a trainer there when the chunk loads.
     */
    public static Optional<Marker> markerFor(int lightLevel) {
        return switch (lightLevel) {
            case 1 -> Optional.of(new Marker(Rank.GRUNT, false));
            case 2 -> Optional.of(new Marker(Rank.LIEUTENANT, false));
            case 3 -> Optional.of(new Marker(Rank.HEAD, false));
            case 4 -> Optional.of(new Marker(Rank.LIEUTENANT, true));
            case 5 -> Optional.of(new Marker(Rank.GRUNT, true));
            default -> Optional.empty();
        };
    }

    // ---- noticing a player
    /** How far a trainer sees a standing player; a sneaking one is only noticed half as far. */
    public static final double SIGHT_RANGE = 12.0;
    public static final double SNEAK_RANGE = 6.0;
    /** The whole width of the cone a trainer looks through, in degrees. */
    public static final double FIELD_OF_VIEW = 110.0;
    /** How far above or below itself a trainer notices a player. */
    public static final double MAX_VERTICAL = 5.0;

    public static double rangeFor(boolean sneaking) {
        return sneaking ? SNEAK_RANGE : SIGHT_RANGE;
    }

    /**
     * Whether a trainer standing at the origin and looking along {@code yawDegrees} (Minecraft's yaw: 0 faces south, 90 west) notices a player
     * {@code (dx, dy, dz)} away. Line of sight is the caller's to test, since that needs the world.
     */
    public static boolean notices(double dx, double dy, double dz, float yawDegrees, boolean playerSneaking) {
        double flat = Math.sqrt(dx * dx + dz * dz);
        double range = rangeFor(playerSneaking);
        if (flat > range || Math.abs(dy) > MAX_VERTICAL) return false;
        if (flat < 1.5) return true;           // right beside it: never missed
        double yaw = Math.toRadians(yawDegrees);
        double lookX = -Math.sin(yaw), lookZ = Math.cos(yaw);
        double cos = (dx * lookX + dz * lookZ) / flat;
        return cos >= Math.cos(Math.toRadians(FIELD_OF_VIEW / 2.0));
    }

    /** The yaw that faces a direction given as a flat offset (what a trainer turns to when it spots someone). */
    public static float yawToward(double dx, double dz) {
        return (float) Math.toDegrees(Math.atan2(-dx, dz));
    }

    // ---- a challenge
    /** What an alerted trainer does next. */
    public enum Step { WAIT, CHASE, BATTLE, GIVE_UP }

    /** A beat of surprise before the trainer moves: 15 ticks. */
    public static final int SURPRISE_TICKS = 15;
    /** The battle starts once the trainer is this close. */
    public static final double CHALLENGE_DISTANCE = 3.0;
    /** A trainer that cannot reach a player (a gap, a door) squares up from this far after {@link #IMPATIENCE_TICKS}. */
    public static final double IMPATIENT_DISTANCE = 6.5;
    public static final int IMPATIENCE_TICKS = 120;
    /** A trainer gives up a chase that lasts this long, or loses sight of the player for this long. */
    public static final int MAX_CHASE_TICKS = 200;
    public static final int MAX_BLIND_TICKS = 60;
    public static final double GIVE_UP_DISTANCE = 26.0;

    /**
     * @param ticksSinceSpotted ticks since the trainer noticed the player
     * @param distance          flat distance between them now
     * @param blindTicks        ticks in a row the trainer has had no line of sight
     */
    public static Step next(int ticksSinceSpotted, double distance, int blindTicks) {
        if (distance > GIVE_UP_DISTANCE || ticksSinceSpotted > MAX_CHASE_TICKS || blindTicks > MAX_BLIND_TICKS) return Step.GIVE_UP;
        if (ticksSinceSpotted < SURPRISE_TICKS) return Step.WAIT;
        if (distance <= CHALLENGE_DISTANCE) return Step.BATTLE;
        if (ticksSinceSpotted >= IMPATIENCE_TICKS && distance <= IMPATIENT_DISTANCE) return Step.BATTLE;
        return Step.CHASE;
    }

    // ---- afterwards
    /** How long a trainer leaves one player alone after a battle with them, win or lose: 3 minutes. The Head of Security never challenges a player who has beaten them. */
    public static final long REST_TICKS = 3 * 60 * 20L;
    /** How long a trainer that gave up a chase leaves that player alone: 10 seconds, so a player can walk away. */
    public static final long GIVE_UP_REST_TICKS = 10 * 20L;
    /** After a battle with one trainer, how long the others leave that player alone: time to heal, or to back off. */
    public static final long BREATHER_TICKS = 10 * 20L;

    /** Whether a player whose last trainer battle ended at {@code battleEnded} (null: none yet) still has their breather. */
    public static boolean breathing(Long battleEnded, long now) {
        return battleEnded != null && now >= battleEnded && now - battleEnded < BREATHER_TICKS;
    }

    /** How far from their opponent a player in a trainer battle is still left alone by monsters, in blocks. */
    public static final double SHELTER_RANGE = 24;

    /**
     * Whether monsters leave a player in a trainer battle alone: nobody can dodge while they look at a battle menu. It ends a little way from the trainer,
     * so that an unfinished battle is no free walk through the Nether.
     */
    public static boolean sheltered(boolean inBattle, double distanceToTrainer) {
        return inBattle && distanceToTrainer <= SHELTER_RANGE;
    }

    /** How long a player who just joined is left alone, at the least. */
    public static final long ARRIVAL_TICKS = 10 * 20L;

    /**
     * Whether a player who joined the server {@code ticksSinceJoin} ago may be challenged. A client that is still loading does not know the Pokemon species
     * yet, and the first packet of a battle would throw it off the server; one that has moved or looked around since it joined has finished loading.
     */
    public static boolean settledIn(long ticksSinceJoin, boolean movedOrLooked) {
        return ticksSinceJoin >= ARRIVAL_TICKS && movedOrLooked;
    }

    /** A name no other trainer here has, out of {@code names}; {@code pick} may be any number. When all are taken, one of them again. */
    public static <T> T unusedName(java.util.List<T> names, java.util.Set<String> taken, int pick) {
        var free = names.stream().filter(name -> !taken.contains(String.valueOf(name))).toList();
        var from = free.isEmpty() ? names : free;
        return from.get(Math.floorMod(pick, from.size()));
    }

    public static boolean mayChallenge(Rank rank, boolean playerBeatTheHead, long ticksSinceLastWithThisPlayer, boolean everFought) {
        if (rank == Rank.HEAD && playerBeatTheHead) return false;
        return !everFought || ticksSinceLastWithThisPlayer >= REST_TICKS;
    }

    // ---- the patrol
    /** The longest a patrol walks out from its post along one line, in blocks. */
    public static final int PATROL_LENGTH = 8;

    /** How far along its patrol line (0..length) a patroller should aim for after {@code legs} legs: out, back, out, back. */
    public static int patrolTarget(int legs, int length) {
        return legs % 2 == 0 ? length : 0;
    }
}
