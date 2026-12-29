package com.ascensionlib;

import com.cobbleascend.domain.Rarity;
import com.cobbleascend.domain.v1.*;
import com.cobbleascend.store.CraftRequest;
import com.cobbleascend.store.ProgressionStore;
import com.cobbleascend.store.StoreException;
import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.random.RandomGenerator;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Server-thread application service between Cobblemon and the canonical store. The store is the authority;
 * the Pokemon's persistent data holds a schema-1 projection that is rewritten whenever it differs, so a crash
 * between commit and projection heals itself on the next reconcile. Schema-zero prototype data is imported
 * once. Anything that cannot be reconciled is quarantined (left untouched) rather than re-rolled.
 */
public final class ProfileService {
    // Data keys and operation-ID prefix predate the library and are persisted; changing them would orphan data.
    static final String KEY = "cobbleascend";
    static final String LEGACY_KEY = "cobbleascend_schema0";
    private static final Logger LOG = LoggerFactory.getLogger(AscensionLib.MOD_ID);

    private final AscensionRuntime runtime;
    private final ProgressionStore store;
    private final RankedRules rules;
    private final RankedProgression progression;
    private final ImprintRules imprintRules = ImprintRules.defaults();
    private final ProfileV1Codec codec;
    private final RandomGenerator random;
    private final Set<UUID> quarantined = new HashSet<>();

    public ProfileService(AscensionRuntime runtime, RankedRules rules) {
        this.runtime = runtime;
        this.store = runtime.store();
        this.rules = rules;
        this.progression = new RankedProgression(rules);
        this.codec = new ProfileV1Codec(rules);
        this.random = runtime.newRandom();
    }

    public RankedRules rules() { return rules; }
    public ProgressionStore store() { return store; }
    public Set<UUID> quarantined() { return Collections.unmodifiableSet(quarantined); }

    /** Deterministic so a repeated callback for the same subject resolves the same committed operation. */
    static UUID operationId(String purpose, String subject) {
        return UUID.nameUUIDFromBytes(("cobbleascend:" + purpose + ":" + subject).getBytes(StandardCharsets.UTF_8));
    }

    private static List<String> typesOf(Pokemon pokemon) {
        var types = new ArrayList<String>();
        pokemon.getTypes().forEach(type -> types.add(type.getShowdownId()));
        return types;
    }

    public Optional<ProfileV1> canonical(Pokemon pokemon) { return store.profile(pokemon.getUuid()); }

    /** The Pokemon's types as Showdown ids, the input an affix with a type parameter draws from (a reforge needs them). */
    public List<String> typesFor(Pokemon pokemon) { return typesOf(pokemon); }

    /**
     * Commits a confirmed craft (upgrade, refine or reforge) and rewrites the Pokemon's projection. The store checks the
     * operation id, both revisions and the wallet inside one transaction, so a duplicate returns the committed result and a
     * stale or unaffordable request changes nothing. The caller has already verified the player owns the Pokemon.
     */
    public com.cobbleascend.store.Outcome craft(Pokemon pokemon, CraftRequest request) {
        // The last line of defence: whichever way a request got here, a locked (lent) Pokemon is never crafted on.
        if (CraftLocks.locked(pokemon)) throw new IllegalStateException(CraftLocks.REASON);
        var outcome = store.craft(request);
        if (outcome.profile() != null) project(pokemon, outcome.profile());
        return outcome;
    }

    /**
     * Server-driven: first awards any level milestones the Pokemon has reached, then spends EVERY pending upgrade credit on
     * randomly chosen slots below rank V (one rank per credit), the way a player would have. For a Pokemon lent out with a
     * profile (a rental draft), where nobody will craft. No wallet cost, and the craft lock does not apply: this is not a player
     * craft. The slot picks are seeded from the Pokemon's id and its spent credits, so a repeat after a crash chooses the same
     * slot and the store's operation ids make it a replay, never a double spend.
     *
     * @return the profile after the upgrades, or empty when the Pokemon has no owner or no canonical profile
     */
    public Optional<ProfileV1> autoUpgrade(Pokemon pokemon) {
        var found = canonical(pokemon);
        if (found.isEmpty() || pokemon.getOwnerUUID() == null || pokemon.isBattleClone()) return Optional.empty();
        var profile = observeLevel(pokemon, found.get());
        UUID id = pokemon.getUuid();
        long seed = id.getMostSignificantBits() * 31L + id.getLeastSignificantBits();
        // A profile has at most 6 slots of 4 upgrades each; the guard only stops a broken store from looping.
        for (int guard = 0; guard < 24 && profile.pendingCredits() > 0; guard++) {
            var open = profile.ordinarySlots().stream().filter(slot -> slot.rank() < RankedAffix.RANKS).toList();
            if (open.isEmpty()) break;
            var slot = open.get(new java.util.Random(seed ^ (profile.spentUpgradeCredits() * 0x9E3779B97F4A7C15L)).nextInt(open.size()));
            var outcome = store.craft(CraftRequest.upgrade(
                    operationId("auto-upgrade", id + ":" + profile.spentUpgradeCredits() + ":" + slot.slotId()),
                    pokemon.getOwnerUUID(), id, slot.slotId(), profile.revision(), CraftRequest.ANY_REVISION));
            profile = outcome.profile();
        }
        project(pokemon, profile);
        return Optional.of(profile);
    }

    /**
     * Registers an owned Pokemon once. The rarity roll happens inside the store transaction only when this
     * Pokemon has no committed acquisition, so repeated callbacks and restarts never re-roll.
     */
    public ProfileV1 acquire(Pokemon pokemon, Origin origin, boolean rollRarity) { return acquire(pokemon, origin, rollRarity, 1); }

    /** As above for a capture in a profile zone of this tier: the rating is the one {@link #previewWild(Pokemon, int)} showed. */
    public ProfileV1 acquire(Pokemon pokemon, Origin origin, boolean rollRarity, int tier) {
        return register(pokemon, (id, level, types) -> {
            // Wild captures use the rating fixed for that Pokemon, so a Scouter preview equals the result.
            if (rollRarity && (origin.kind().equals("wild_capture") || origin.kind().equals("external_grant")))
                return progression.createWildWithFloor(store.wildSecret(), id, runtime.authority(), origin, level, types, Math.max(1, tier),
                        com.ascensionlib.battle.ProfileZones.floorOf(pokemon));
            Rarity rarity = rollRarity ? rules.base().rollRarity(random) : Rarity.COMMON;
            return progression.create(id, runtime.authority(), rarity, origin, level, types, random);
        });
    }

    /**
     * Registers an owned Pokemon whose rarity the operator fixed (a shop purchase): the rarity is never rolled,
     * the modifier slots are rolled for this Pokemon. Same once-only guarantee as {@link #acquire}.
     */
    public ProfileV1 acquireWithRarity(Pokemon pokemon, Origin origin, Rarity rarity) {
        Objects.requireNonNull(rarity, "rarity");
        return register(pokemon, (id, level, types) ->
                progression.create(id, runtime.authority(), rarity, origin, level, types, random));
    }

    /**
     * Balance phase 3: registers an owned Pokemon with a rarity rolled from the normal table but never below {@code floor}
     * (a captured raid boss). Same once-only guarantee as {@link #acquire}: a Pokemon that already has a profile keeps it.
     */
    public ProfileV1 acquireWithRarityFloor(Pokemon pokemon, Origin origin, Rarity floor) {
        Objects.requireNonNull(floor, "floor");
        return register(pokemon, (id, level, types) ->
                progression.create(id, runtime.authority(), atLeast(rules.base().rollRarity(random), floor), origin, level, types, random));
    }

    /**
     * Registers an owned Pokemon found in a profile zone of this tier (a Pokemon from a dungeon chest): its rarity is the zone's own
     * rating for this Pokemon, exactly as a wild one of that tier would be rated, but never below {@code floor}. Where the rating
     * already meets the floor it is the wild rating, slots and all; otherwise the floor is used and the slots are rolled for it.
     * Same once-only guarantee as {@link #acquire}.
     */
    public ProfileV1 acquireAtTierWithFloor(Pokemon pokemon, Origin origin, Rarity floor, int tier) {
        Objects.requireNonNull(floor, "floor");
        int zone = Math.max(1, tier);
        return register(pokemon, (id, level, types) -> {
            var rating = progression.rateWild(store.wildSecret(), id, types, level, zone);
            if (rating.rarity().ordinal() >= floor.ordinal())
                return progression.createWild(store.wildSecret(), id, runtime.authority(), origin, level, types, zone);
            return progression.create(id, runtime.authority(), floor, origin, level, types, random);
        });
    }

    /**
     * The rarity a capture of this Pokemon would get in a zone of this tier, by the same fixed rating {@link #acquire} uses for a wild capture, so a
     * capture ticket can tell whether its floor would raise it. Read only: nothing is created.
     */
    public Rarity naturalRarity(Pokemon pokemon, int tier) {
        return progression.rateWild(store.wildSecret(), pokemon.getUuid(), typesOf(pokemon), Math.max(1, pokemon.getLevel()), Math.max(1, tier)).rarity();
    }

    /** The higher of two rarities. Package-visible for the tests. */
    static Rarity atLeast(Rarity rolled, Rarity floor) {
        return rolled.ordinal() >= floor.ordinal() ? rolled : floor;
    }

    /**
     * Spends one Ascension Sigil to give a Pokemon of the player's that has no profile one, with a rarity rolled from the normal table.
     * The Sigil and the profile are one transaction, so a refusal costs nothing and a retry after a crash never charges twice.
     * Refused: not the player's own, on loan, in a battle, already profiled, quarantined, or no Sigil in the wallet.
     */
    public ProfileV1 useSigil(ServerPlayer player, Pokemon pokemon) {
        if (pokemon.isBattleClone() || !player.getUUID().equals(pokemon.getOwnerUUID()) || !owns(player, pokemon))
            throw new IllegalArgumentException("That Pokemon is not yours");
        if (CraftLocks.locked(pokemon)) throw new IllegalStateException(CraftLocks.REASON);
        if (com.cobblemon.mod.common.battles.BattleRegistry.INSTANCE.getBattleByParticipatingPlayer(player) != null)
            throw new IllegalStateException("Not during a battle");
        // Reconcile first: it imports a prototype profile and rewrites a stale projection, so only a truly unprofiled Pokemon proceeds.
        if (reconcile(pokemon).isPresent() || quarantined.contains(pokemon.getUuid()))
            throw new IllegalStateException("That Pokemon already has an ascension profile");
        if (DueRating.on(pokemon)) throw new IllegalStateException("That Pokemon is already waiting for its own ascension profile. No Sigil was used");
        UUID id = pokemon.getUuid();
        var types = typesOf(pokemon);
        int level = Math.max(1, pokemon.getLevel());
        try {
            var outcome = store.useSigil(operationId("sigil", id.toString()), player.getUUID(), id, () ->
                    progression.create(id, runtime.authority(), rules.base().rollRarity(random), Origin.of("sigil"), level, types, random));
            try {
                project(pokemon, outcome.profile());
            } catch (RuntimeException exception) {
                LOG.error("Sigil committed but {} could not be projected now; the next reconcile does it", id, exception);
            }
            return outcome.profile();
        } catch (CraftException exception) {
            if (exception.reason() == CraftException.Reason.INSUFFICIENT_FUNDS) throw new IllegalStateException("You have no Ascension Sigil");
            throw exception;
        }
    }

    /** The Haunting id this Pokemon holds, if any (docs/HALLOWEEN-EVENT-DESIGN.md). */
    public Optional<String> hauntingOf(UUID pokemonId) {
        return store.haunting(pokemonId).map(com.cobbleascend.store.HauntingRecord::hauntingId);
    }

    /** How many Haunting rolls this Pokemon has had (0 before its first). */
    public int hauntingRolls(UUID pokemonId) {
        return store.haunting(pokemonId).map(com.cobbleascend.store.HauntingRecord::rolls).orElse(0);
    }

    /** What the next Haunting roll on this Pokemon costs in Spooky Essence: 1, then 3, 5 and 8. */
    public long nextHauntingCost(UUID pokemonId) {
        return nextEventCost(pokemonId, com.cobbleascend.domain.v1.EventFamily.HAUNTING);
    }

    /** How many rolls this Pokemon has had in {@code family} (0 when its event power, if any, is of the other family). */
    public int eventRolls(UUID pokemonId, com.cobbleascend.domain.v1.EventFamily family) {
        return store.haunting(pokemonId)
                .map(record -> com.cobbleascend.domain.v1.EventFamily.rollsIn(family, record.hauntingId(), record.rolls())).orElse(0);
    }

    /** What the next roll in {@code family} on this Pokemon costs, in the family's currency. */
    public long nextEventCost(UUID pokemonId, com.cobbleascend.domain.v1.EventFamily family) {
        return family.cost(eventRolls(pokemonId, family));
    }

    /**
     * Spends Spooky Essence to give a Pokemon of the player's a random Haunting, or to re-roll the one it has. The price, the draw and the profile
     * revision are one store transaction, so a refusal costs nothing. Refused: not the player's own, on loan, in a battle, no profile, or too little
     * Spooky Essence.
     */
    public Hauntings.Haunting haunt(ServerPlayer player, Pokemon pokemon) {
        return haunt(player, pokemon, com.cobbleascend.domain.v1.EventFamily.HAUNTING);
    }

    /**
     * Spends the family's currency to give a Pokemon of the player's a random event power of that family (a Haunting, a Yuletide) in its one event
     * slot, replacing the one it has. Same rules and refusals as the Haunting roll.
     */
    public Hauntings.Haunting haunt(ServerPlayer player, Pokemon pokemon, com.cobbleascend.domain.v1.EventFamily family) {
        if (pokemon.isBattleClone() || !player.getUUID().equals(pokemon.getOwnerUUID()) || !owns(player, pokemon))
            throw new IllegalArgumentException("That Pokemon is not yours");
        if (CraftLocks.locked(pokemon)) throw new IllegalStateException(CraftLocks.REASON);
        if (com.cobblemon.mod.common.battles.BattleRegistry.INSTANCE.getBattleByParticipatingPlayer(player) != null)
            throw new IllegalStateException("Not during a battle");
        if (reconcile(pokemon).isEmpty()) throw new IllegalStateException("That Pokemon has no ascension profile");
        UUID id = pokemon.getUuid();
        long price = nextEventCost(id, family);
        try {
            var outcome = store.haunt(UUID.randomUUID(), player.getUUID(), id, store.wallet(player.getUUID()).revision(), family);
            try {
                project(pokemon, outcome.profile());
            } catch (RuntimeException exception) {
                LOG.error("Haunting committed but {} could not be projected now; the next reconcile does it", id, exception);
            }
        } catch (CraftException exception) {
            if (exception.reason() == CraftException.Reason.INSUFFICIENT_FUNDS)
                throw new IllegalStateException("You need " + price + " " + family.currencyName() + " for this roll");
            throw exception;
        }
        return store.haunting(id).flatMap(record -> com.cobbleascend.domain.v1.EventFamily.power(record.hauntingId()))
                .orElseThrow(() -> new IllegalStateException("The " + family.label() + " was recorded but could not be read"));
    }

    // ---- imprints: what a prestige unlocks (docs/IMPRINTS-DESIGN.md) ------------------------------------------------------

    public ImprintRules imprintRules() { return imprintRules; }

    /** The Imprints this Pokemon holds, by slot. */
    public List<ImprintSlot> imprintsOf(UUID pokemonId) { return store.imprints(pokemonId); }

    /** What a reroll of this Pokemon's Imprints costs in Imprint Shards now; 0 when it has never prestiged (nothing to reroll). */
    public long nextImprintCost(Pokemon pokemon, boolean lockingOne) {
        return imprintRules.rerollCost(PrestigeRank.of(pokemon), lockingOne);
    }

    /**
     * Grants the free Imprint for every prestige rank this Pokemon has reached whose slot is still empty, then returns the profile as it now stands.
     * The rank comes from the Pokemon ({@link PrestigeRank}); nothing tells this library that a prestige happened, so this runs wherever a Pokemon is
     * reconciled (login, the craft screens, the commands) and finds whatever a prestige, a trade or a crash left owing. Each grant has an operation ID of its
     * own rank, so a repeat is harmless. A failure is logged and leaves the Pokemon as it was; the next reconcile tries again.
     */
    private ProfileV1 grantDueImprints(Pokemon pokemon, ProfileV1 profile) {
        int rank = PrestigeRank.of(pokemon);
        if (rank < 1) return profile;
        UUID id = pokemon.getUuid();
        boolean granted = false;
        try {
            for (int unlock : imprintRules.dueGrantRanks(rank, store.imprints(id))) {
                try {
                    store.grantImprint(operationId("imprint-grant", id + ":" + unlock), id, unlock);
                    granted = true;
                    LOG.info("Pokemon {} (prestige rank {}) was granted its rank-{} Imprint", id, rank, unlock);
                } catch (CraftException exception) {
                    if (exception.reason() != CraftException.Reason.NOTHING_TO_GRANT) throw exception;
                }
            }
            if (!granted) return profile;
            var latest = store.profile(id).orElse(profile);
            project(pokemon, latest);
            return latest;
        } catch (RuntimeException exception) {
            LOG.error("Could not grant the due Imprints of Pokemon {}; the next reconcile tries again", id, exception);
            return store.profile(id).orElse(profile);
        }
    }

    /**
     * Spends Imprint Shards to reroll every Imprint of a Pokemon of the player's, keeping {@code lockedSlotId} (or none) exactly as it is. The price, the
     * draw and the profile revision are one store transaction, so a refusal costs nothing. Refused: not the player's own, on loan, in a battle, no profile,
     * never prestiged, nothing to lock, an unknown slot, or too few shards. Returns the Imprints as they now stand.
     */
    public List<ImprintSlot> rerollImprints(ServerPlayer player, Pokemon pokemon, String lockedSlotId) {
        return rerollImprints(player, pokemon, lockedSlotId, UUID.randomUUID(), store.wallet(player.getUUID()).revision());
    }

    /**
     * As above for a page's confirm: {@code operationId} is the page's own, so a repeated click replays the first result instead of charging again, and
     * {@code walletRevision} is the one the player was shown, so a balance that changed since is refused.
     */
    public List<ImprintSlot> rerollImprints(ServerPlayer player, Pokemon pokemon, String lockedSlotId, UUID operationId, long walletRevision) {
        if (pokemon.isBattleClone() || !player.getUUID().equals(pokemon.getOwnerUUID()) || !owns(player, pokemon))
            throw new IllegalArgumentException("That Pokemon is not yours");
        if (CraftLocks.locked(pokemon)) throw new IllegalStateException(CraftLocks.REASON);
        if (com.cobblemon.mod.common.battles.BattleRegistry.INSTANCE.getBattleByParticipatingPlayer(player) != null)
            throw new IllegalStateException("Not during a battle");
        if (reconcile(pokemon).isEmpty()) throw new IllegalStateException("That Pokemon has no ascension profile");
        int rank = PrestigeRank.of(pokemon);
        if (rank < 1) throw new IllegalStateException("That Pokemon has never prestiged, so it has no Imprints");
        UUID id = pokemon.getUuid();
        long price = imprintRules.rerollCost(rank, lockedSlotId != null);
        try {
            var outcome = store.rerollImprints(operationId, player.getUUID(), id, rank, lockedSlotId, walletRevision);
            try {
                project(pokemon, outcome.profile());
            } catch (RuntimeException exception) {
                LOG.error("Imprint reroll committed but {} could not be projected now; the next reconcile does it", id, exception);
            }
        } catch (CraftException exception) {
            switch (exception.reason()) {
                case INSUFFICIENT_FUNDS -> throw new IllegalStateException("You need " + price + " Imprint Shards for this reroll");
                case NOTHING_TO_LOCK -> throw new IllegalStateException("A single Imprint cannot be locked");
                case UNKNOWN_SLOT -> throw new IllegalArgumentException("That Pokemon has no such Imprint to lock");
                case NO_IMPRINT_SLOT -> throw new IllegalStateException("That Pokemon has no Imprint to reroll yet");
                default -> throw exception;
            }
        }
        return store.imprints(id);
    }

    // ---- stars: crafted stars set in constellation sockets (Season Design Bible, "Stars") ---------------------------------------

    public StarRules starRules() { return store.starRules(); }

    /** The stars set in this Pokemon's sockets. */
    public StarLayout starsOf(UUID pokemonId) { return store.stars(pokemonId); }

    /** The rule this Pokemon's stars make at its prestige rank, if both When and Then are filled with working stars. */
    public java.util.Optional<StarRules.ActiveRule> starRuleOf(Pokemon pokemon) {
        return store.starRules().activeRule(PrestigeRank.of(pokemon), store.stars(pokemon.getUuid()));
    }

    /** The checks every star change shares: the player's own Pokemon, not on loan, not in a battle, with a profile and at least one prestige. */
    private int starTarget(ServerPlayer player, Pokemon pokemon) {
        if (pokemon.isBattleClone() || !player.getUUID().equals(pokemon.getOwnerUUID()) || !owns(player, pokemon))
            throw new IllegalArgumentException("That Pokemon is not yours");
        if (CraftLocks.locked(pokemon)) throw new IllegalStateException(CraftLocks.REASON);
        if (com.cobblemon.mod.common.battles.BattleRegistry.INSTANCE.getBattleByParticipatingPlayer(player) != null)
            throw new IllegalStateException("Not during a battle");
        if (reconcile(pokemon).isEmpty()) throw new IllegalStateException("That Pokemon has no ascension profile");
        int rank = PrestigeRank.of(pokemon);
        if (rank < 1) throw new IllegalStateException("That Pokemon has never prestiged, so it has no star sockets");
        return rank;
    }

    private StarLayout finishStarChange(Pokemon pokemon, ProfileV1 committed, String what) {
        try {
            project(pokemon, committed);
        } catch (RuntimeException exception) {
            LOG.error("Star {} committed but {} could not be projected now; the next reconcile does it", what, pokemon.getUuid(), exception);
        }
        return store.stars(pokemon.getUuid());
    }

    private static RuntimeException starRefusal(CraftException exception) {
        return switch (exception.reason()) {
            case STAR_ITEM_SPENT, STAR_SOCKET_CLOSED, STAR_SOCKET_FILLED, STAR_SOCKET_EMPTY, STAR_ALREADY_CORRUPTED, STAR_DESTROYED, STAR_WRONG_SOCKET ->
                    new IllegalStateException(exception.getMessage());
            case UNKNOWN_STAR -> new IllegalArgumentException(exception.getMessage());
            default -> exception;
        };
    }

    /**
     * Sets a star into the socket its kind fits on a Pokemon of the player's. The caller has already taken the star item from the player and
     * gives it back on any exception, because a refusal changes nothing. {@code operationId} is the caller's own, so a repeat replays the first result.
     */
    public StarLayout placeStar(ServerPlayer player, Pokemon pokemon, Star star, UUID operationId) {
        int rank = starTarget(player, pokemon);
        try {
            var outcome = store.placeStar(operationId, pokemon.getUuid(), rank, star);
            return finishStarChange(pokemon, outcome.profile(), "placement");
        } catch (CraftException exception) {
            throw starRefusal(exception);
        }
    }

    /** Pries the star out of a socket. The star is destroyed and nothing is returned. */
    public StarLayout pryStar(ServerPlayer player, Pokemon pokemon, StarSocket socket, UUID operationId) {
        starTarget(player, pokemon);
        try {
            var outcome = store.pryStar(operationId, pokemon.getUuid(), socket);
            return finishStarChange(pokemon, outcome.profile(), "prying");
        } catch (CraftException exception) {
            throw starRefusal(exception);
        }
    }

    /**
     * Crafts one star from the Star Core voucher units taken from a crafting grid ({@code batches}: batch id to units) and returns the new item's
     * id. Refusals change nothing. {@code StarCrafting} consumes the grid and hands the item over.
     */
    public UUID craftStar(ServerPlayer player, String starId, java.util.Map<UUID, Long> batches, UUID operationId) {
        try {
            store.craftStarItem(operationId, player.getUUID(), player.getGameProfile().getName(), starId, batches);
        } catch (CraftException exception) {
            throw starRefusal(exception);
        }
        return com.cobbleascend.store.ProgressionStore.starItemId(operationId);
    }

    /** Records a new star item in the ledger and returns its item id. The caller hands the player the item. */
    public UUID mintStarItem(String starId, UUID operationId) {
        try {
            store.mintStarItem(operationId, starId);
        } catch (CraftException exception) {
            throw starRefusal(exception);
        }
        return com.cobbleascend.store.ProgressionStore.starItemId(operationId);
    }

    /**
     * Sets the star a ledger row stands for into its socket and marks the row used, in one store transaction. The caller removes the item from the
     * inventory only after this returns: a refusal changes nothing, and a copy of an item is refused because its row is already used.
     */
    public StarLayout placeStarItem(ServerPlayer player, Pokemon pokemon, UUID itemId, UUID operationId) {
        int rank = starTarget(player, pokemon);
        try {
            var outcome = store.placeStarItem(operationId, player.getUUID(), itemId, pokemon.getUuid(), rank);
            return finishStarChange(pokemon, outcome.profile(), "placement");
        } catch (CraftException exception) {
            throw starRefusal(exception);
        }
    }

    /** Corrupts the star in a socket, once, for one Voidglass from the player's wallet. Read the outcome from the returned layout. */
    public StarLayout corruptStar(ServerPlayer player, Pokemon pokemon, StarSocket socket, UUID operationId) {
        int rank = starTarget(player, pokemon);
        try {
            var outcome = store.corruptStar(operationId, player.getUUID(), pokemon.getUuid(), rank, socket);
            return finishStarChange(pokemon, outcome.profile(), "corruption");
        } catch (CraftException exception) {
            if (exception.reason() == CraftException.Reason.INSUFFICIENT_FUNDS) throw new IllegalStateException("Corrupting a star takes 1 Voidglass");
            throw starRefusal(exception);
        }
    }

    private interface ProfileFactory { ProfileV1 create(UUID pokemonId, int level, List<String> types); }

    private ProfileV1 register(Pokemon pokemon, ProfileFactory factory) {
        if (pokemon.isBattleClone() || pokemon.getOwnerUUID() == null)
            throw new IllegalArgumentException("Only an owned, non-battle Pokemon can be registered");
        UUID id = pokemon.getUuid();
        var types = typesOf(pokemon);
        int level = Math.max(1, pokemon.getLevel());
        try {
            var outcome = store.acquire(operationId("acquire", id.toString()), id, () -> factory.create(id, level, types));
            project(pokemon, outcome.profile());
            return outcome.profile();
        } catch (StoreException exception) {
            if (exception.code() != StoreException.Code.DUPLICATE_POKEMON) throw exception;
            return reconcile(pokemon).orElseThrow(() -> exception);
        }
    }

    /**
     * The rating an unowned wild Pokemon will have if caught. For Scouter and other scouting sources only: callers
     * must have verified the scout before showing it. Assumes a wild Pokemon keeps its UUID through capture
     * (to be confirmed in a live world).
     */
    public RankedProgression.WildRating previewWild(Pokemon wild) { return previewWild(wild, 1); }

    /** As above for a wild Pokemon standing in a profile zone of this tier. */
    public RankedProgression.WildRating previewWild(Pokemon wild, int tier) {
        if (wild.getOwnerUUID() != null || wild.isBattleClone())
            throw new IllegalArgumentException("Only an unowned wild Pokemon can be previewed");
        return progression.rateWildWithFloor(store.wildSecret(), wild.getUuid(), typesOf(wild), Math.max(1, wild.getLevel()), Math.max(1, tier),
                com.ascensionlib.battle.ProfileZones.floorOf(wild));
    }

    /**
     * The rating an opponent's Pokemon fights with in a battle: a wild Pokemon's, or an NPC trainer's (whose party Pokemon report the NPC as their
     * owner, so {@link #previewWild} would refuse them). The rating only reads the Pokemon's uuid, types and level, so it is the same for a given
     * Pokemon every time. Never for a player's own Pokemon: those have stored profiles.
     */
    public RankedProgression.WildRating previewOpponent(Pokemon opponent, int tier) {
        return progression.rateWild(store.wildSecret(), opponent.getUuid(), typesOf(opponent), Math.max(1, opponent.getLevel()), Math.max(1, tier));
    }

    /**
     * Brings one Pokemon in line with the store: imports prototype data, rewrites a stale projection and
     * catches up level milestones. Returns the canonical profile, or empty when there is none (or quarantined).
     */
    public Optional<ProfileV1> reconcile(Pokemon pokemon) {
        if (pokemon.isBattleClone()) return Optional.empty();
        UUID id = pokemon.getUuid();
        if (quarantined.contains(id)) return Optional.empty();
        String raw = pokemon.getPersistentData().contains(KEY) ? pokemon.getPersistentData().getString(KEY) : null;
        var canonical = store.profile(id);
        if (canonical.isEmpty()) {
            if (raw == null) return Optional.empty();
            return importPrototype(pokemon, raw);
        }
        var profile = canonical.get();
        if (!codec.encode(profile).equals(raw)) project(pokemon, profile);
        return Optional.of(grantDueImprints(pokemon, observeLevel(pokemon, profile)));
    }

    private Optional<ProfileV1> importPrototype(Pokemon pokemon, String raw) {
        UUID id = pokemon.getUuid();
        int schema;
        try {
            schema = JsonParser.parseString(raw).getAsJsonObject().get("schemaVersion").getAsInt();
        } catch (RuntimeException exception) {
            return quarantine(id, "stored data is not readable JSON", exception);
        }
        if (schema != com.cobbleascend.domain.Profile.SCHEMA)
            return quarantine(id, "stored schema " + schema + " has no canonical record in this world", null);
        int level = Math.max(1, pokemon.getLevel());
        try {
            var outcome = store.migrate(operationId("migrate", id + ":" + level), id, raw, level);
            PokemonData.change(pokemon, data -> data.putString(LEGACY_KEY, raw));
            project(pokemon, outcome.profile());
            LOG.info("Imported prototype profile for Pokemon {} (source preserved under {})", id, LEGACY_KEY);
            return Optional.of(outcome.profile());
        } catch (StoreException | IllegalArgumentException exception) {
            return quarantine(id, "prototype data failed validation or conflicts with the store", exception);
        }
    }

    private Optional<ProfileV1> quarantine(UUID id, String reason, Throwable cause) {
        quarantined.add(id);
        LOG.warn("Quarantined Pokemon {} (data left untouched): {}", id, reason, cause);
        return Optional.empty();
    }

    /** Awards any milestones the Pokemon's authoritative level has reached; idempotent. */
    public ProfileV1 observeLevel(Pokemon pokemon, ProfileV1 profile) {
        int level = Math.max(1, pokemon.getLevel());
        if (progression.observeLevel(profile, level).profile() == profile) return profile;
        var outcome = store.craft(CraftRequest.observeLevel(
                operationId("observe", profile.pokemonId() + ":" + profile.revision() + ":" + level),
                profile.pokemonId(), level, profile.revision()));
        SharedSave.soon();                                                     // a team levels together; what is lost is seen again at the next look
        project(pokemon, outcome.profile());
        return outcome.profile();
    }

    public Optional<ProfileV1> observeLevel(Pokemon pokemon) {
        return canonical(pokemon).map(profile -> observeLevel(pokemon, profile));
    }

    /**
     * Gives every profiled Pokemon in the player's party {@code points} attunement for one encounter. The operation ID is derived
     * from (encounter, Pokemon), so a repeated call or a post-crash retry changes nothing more. Failures are isolated per Pokemon.
     * Returns how many Pokemon were credited (including ones an earlier call already credited). Pokemon that fought are the ones credited
     * ({@link com.ascensionlib.battle.Participation}); one without a profile earns nothing and the player is told why.
     */
    public int awardPartyAttunement(ServerPlayer player, String encounterId, int points) {
        int credited = 0;
        // Only the Pokemon that fought count. With no battle seen (an award with no fight behind it, or after a restart) the whole party does, as before.
        var fought = com.ascensionlib.battle.Participation.consume(player.getUUID());
        var unprofiled = new ArrayList<String>();
        for (var pokemon : Cobblemon.INSTANCE.getStorage().getParty(player)) {
            if (pokemon.isBattleClone() || (!fought.isEmpty() && !fought.contains(pokemon.getUuid()))) continue;
            try {
                var profile = canonical(pokemon);
                if (profile.isEmpty()) {
                    if (!CraftLocks.locked(pokemon)) unprofiled.add(pokemon.getDisplayName(false).getString());
                    continue;
                }
                var outcome = store.craft(CraftRequest.awardAttunement(
                        operationId("attune", encounterId + ":" + pokemon.getUuid()), pokemon.getUuid(), points, profile.get().revision()));
                if (!outcome.replayed()) project(pokemon, outcome.profile());
                credited++;
            } catch (StoreException exception) {
                // The request hash includes the profile revision, so a retry after the profile moved on reads as a reused ID:
                // that means this encounter already credited the Pokemon.
                if (exception.code() == StoreException.Code.OPERATION_REUSED) { credited++; continue; }
                LOG.warn("Attunement for Pokemon {} in {} not recorded: {}", pokemon.getUuid(), encounterId, exception.getMessage());
            } catch (RuntimeException exception) {
                LOG.error("Attunement failed for Pokemon {}; nothing changed for it", pokemon.getUuid(), exception);
            }
        }
        if (!unprofiled.isEmpty())
            player.sendSystemMessage(net.minecraft.network.chat.Component.literal("[Ascend] " + String.join(", ", unprofiled)
                    + (unprofiled.size() == 1 ? " has" : " have") + " no ascension profile, so it earned no attunement. An Ascension Sigil gives one: open it in the inspector."));
        return credited;
    }

    /**
     * The Unique line a screen shows for this profile: the Unique's name, or for a Transcendent its own name with the recipe, "Fused from
     * Unique + Unique" (the Uniques it replaced are not active any more, so the hover tells the player what it was made of). Empty for none.
     */
    public String uniqueLabel(ProfileV1 profile) {
        var fusion = store.fusion(profile.pokemonId());
        if (fusion.isPresent()) {
            try {
                var made = Transcendence.shared().resolve(fusion.get().hostSpecies(), fusion.get().hostUnique(), fusion.get().donorSpecies(), fusion.get().donorUnique());
                String from = made.uniqueIds().stream().map(id -> rules.unique(id).map(UniqueDefinition::name).orElse(id)).reduce((a, b) -> a + " + " + b).orElse("");
                return made.name() + " (fused from " + from + ")";
            } catch (RuntimeException exception) {
                return "Transcendent";
            }
        }
        return profile.unique() == null ? "" : rules.unique(profile.unique().uniqueId()).map(UniqueDefinition::name).orElse("Unknown Unique");
    }

    /** As {@link #uniqueLabel(ProfileV1)} for a Pokemon at hand: it says so when the power sleeps. */
    public String uniqueLabel(ProfileV1 profile, Pokemon pokemon) {
        String label = uniqueLabel(profile);
        return sleeps(pokemon) ? label + " (asleep: it only works for the player Regigigas gave it to)" : label;
    }

    /** Whether this Pokemon's Unique or Transcendent sleeps: a power that was given works for nobody but the player it was given to. */
    public boolean sleeps(Pokemon pokemon) {
        var owner = pokemon.getOwnerUUID();
        if (owner == null) return false;
        var id = pokemon.getUuid();
        var fusion = store.fusion(id);
        boolean given = fusion.isPresent() ? given(fusion.get().hostUnique()) || given(fusion.get().donorUnique())
                : store.profile(id).map(profile -> profile.unique() != null && given(profile.unique().uniqueId())).orElse(false);
        return given && !store.worksFor(id, owner);
    }

    private boolean given(String uniqueId) { return rules.unique(uniqueId).map(UniqueDefinition::earnedOnly).orElse(false); }

    /** The one gift a player gets at a place: a retry after a crash is the same operation. */
    private static UUID giftId(ServerPlayer player, String place) { return operationId("bestow", place + ":" + player.getUUID()); }

    public boolean hasBestowed(ServerPlayer player, String place) { return store.hasBestowed(giftId(player, place)); }

    /**
     * Gives a Pokemon of the player's a Unique that is only ever given, as the one gift of {@code place}, and takes it from the Pokemon they chose before. Refused
     * with words for the player when it is not theirs, on loan, away on research, in a battle, fused, or holds the power already; the gift then stays open.
     */
    public void bestow(ServerPlayer player, Pokemon pokemon, String uniqueId, String place, long expectedRevision) {
        if (pokemon.isBattleClone() || !player.getUUID().equals(pokemon.getOwnerUUID()) || !inParty(player, pokemon)) throw new IllegalStateException("It is not in your party.");
        if (CraftLocks.locked(pokemon)) throw new IllegalStateException(CraftLocks.REASON);
        com.ascensionlib.feature.Features.requireFree(pokemon);
        if (com.cobblemon.mod.common.battles.BattleRegistry.INSTANCE.getBattleByParticipatingPlayer(player) != null) throw new IllegalStateException("Finish your battle first.");
        var before = store.chosenPokemon(player.getUUID()).orElse(null);
        var outcome = store.bestow(giftId(player, place), player.getUUID(), pokemon.getUuid(), uniqueId, expectedRevision);
        try {
            project(pokemon, outcome.profile());
            if (before != null && !before.equals(pokemon.getUuid())) owned(player, before).ifPresent(this::reconcile);
        } catch (RuntimeException exception) {
            LOG.error("{} was given to {} but could not be projected now; the next reconcile does it", uniqueId, pokemon.getUuid(), exception);
        }
    }

    public static final String SLEEPS = "Its power sleeps: it only works for the player Regigigas gave it to.";

    /** One of the player's own Pokemon, in the party or the PC. */
    public static Optional<Pokemon> owned(ServerPlayer player, UUID id) {
        var storage = Cobblemon.INSTANCE.getStorage();
        for (var pokemon : storage.getParty(player)) if (pokemon.getUuid().equals(id)) return Optional.of(pokemon);
        for (var pokemon : storage.getPC(player)) if (pokemon.getUuid().equals(id)) return Optional.of(pokemon);
        return Optional.empty();
    }

    /** The species id the fusion book knows (the Cobblemon id without its namespace), such as {@code charizard}. */
    static String speciesId(Pokemon pokemon) { return pokemon.getSpecies().getResourceIdentifier().getPath(); }

    /** As {@link #speciesId} for code outside this package. */
    public static String speciesIdOf(Pokemon pokemon) { return speciesId(pokemon); }

    /**
     * The frozen combat form of a Pokemon: its committed profile, with the Transcendent in place of the Unique when it was fused.
     * Empty when it has no profile or a stored fusion cannot be resolved (it then fights without a Unique, never with a guess).
     */
    public Optional<CombatSnapshot> snapshot(UUID pokemonId) {
        var profile = store.profile(pokemonId);
        if (profile.isEmpty()) return Optional.empty();
        var fusion = store.fusion(pokemonId);
        if (fusion.isEmpty()) return Optional.of(CombatSnapshot.ofProfile(profile.get()));
        try {
            var fused = Transcendence.shared().resolve(fusion.get().hostSpecies(), fusion.get().hostUnique(),
                    fusion.get().donorSpecies(), fusion.get().donorUnique()).toFused();
            return Optional.of(CombatSnapshot.ofFusedProfile(profile.get(), fused));
        } catch (RuntimeException exception) {
            LOG.error("Fusion of Pokemon {} cannot be resolved; it fights without a Unique", pokemonId, exception);
            return Optional.of(new CombatSnapshot(CombatSnapshot.Source.PLAYER, pokemonId.toString(), profile.get().rarity(),
                    profile.get().catalogVersion(), profile.get().ordinarySlots(), null));
        }
    }

    /**
     * As {@link #snapshot(UUID)} for a Pokemon at hand: a Project Fusion fusion that Genome Shift has turned head-for-body fights with
     * its Transcendent's offence and defence types traded, since the head's type now leads.
     */
    public Optional<CombatSnapshot> snapshot(Pokemon pokemon) {
        var snapshot = snapshot(pokemon.getUuid());
        if (sleeps(pokemon)) snapshot = snapshot.map(s -> new CombatSnapshot(s.source(), s.subjectId(), s.rarity(), s.catalogVersion(), s.slots(), null));
        return com.ascensionlib.compat.FusionNbt.shifted(pokemon) ? snapshot.map(CombatSnapshot::withSwappedTypes) : snapshot;
    }

    /**
     * The best item-reward bonus in the player's party, in percent: the plain 777 Unique gives its fixed percent, a Transcendent
     * built on 777 gives its signature's percent times its benefit share. Read from the canonical store.
     */
    public int itemRewardPercent(ServerPlayer player) {
        int best = 0;
        for (var pokemon : Cobblemon.INSTANCE.getStorage().getParty(player)) {
            var profile = store.profile(pokemon.getUuid());
            if (profile.isEmpty()) continue;
            if (store.fusion(pokemon.getUuid()).isPresent()) {
                var fused = snapshot(pokemon).map(CombatSnapshot::transcendent);
                if (fused.isPresent() && fused.get() != null && fused.get().signature() != null)
                    best = Math.max(best, ItemQuantityBonus.percentFor(fused.get().signature(), fused.get().benefitPercent()));
            } else if (profile.get().unique() != null && profile.get().unique().uniqueId().equals("triple_seven")) {
                best = Math.max(best, ItemQuantityBonus.PERCENT);
            }
        }
        return best;
    }

    /**
     * Fuses {@code donor} into {@code host} for the player: the host is kept and becomes a Transcendent, the donor is consumed.
     * Ownership, the craft lock and "not in a battle" are checked here; the rules, revisions and price are the store's, in one
     * transaction. The donor Pokemon is removed after the commit, and the login sweep finishes that if the server stopped in
     * between. Returns the Transcendent that was made.
     */
    public Transcendence.Transcendent fuse(ServerPlayer player, Pokemon host, Pokemon donor, long hostRevision, long donorRevision, long walletRevision) {
        for (var pokemon : List.of(host, donor)) {
            if (pokemon.isBattleClone() || !player.getUUID().equals(pokemon.getOwnerUUID()) || !owns(player, pokemon))
                throw new IllegalArgumentException("Both Pokemon must be yours");
            if (CraftLocks.locked(pokemon)) throw new IllegalStateException(CraftLocks.REASON);
            com.ascensionlib.feature.Features.requireFree(pokemon);
            if (pokemon == donor && com.ascensionlib.box.BoxLocks.locked(pokemon)) throw new IllegalStateException(com.ascensionlib.box.BoxLocks.REASON);
            if (sleeps(pokemon)) throw new IllegalStateException(SLEEPS);
        }
        if (com.cobblemon.mod.common.battles.BattleRegistry.INSTANCE.getBattleByParticipatingPlayer(player) != null)
            throw new IllegalStateException("Not during a battle");
        var hostProfile = store.profile(host.getUuid()).orElseThrow(() -> new IllegalArgumentException("The host has no profile"));
        var donorProfile = store.profile(donor.getUuid()).orElseThrow(() -> new IllegalArgumentException("The donor has no profile"));
        if (hostProfile.unique() == null || donorProfile.unique() == null)
            throw new CraftException(CraftException.Reason.NO_UNIQUE, "Both Pokemon must hold a Unique");
        var transcendent = Transcendence.shared().resolve(speciesId(host), hostProfile.unique().uniqueId(),
                speciesId(donor), donorProfile.unique().uniqueId());
        var outcome = store.fuse(new com.cobbleascend.store.FuseRequest(
                operationId("fuse", host.getUuid() + ":" + donor.getUuid()), player.getUUID(), host.getUuid(), donor.getUuid(),
                speciesId(host), speciesId(donor), hostRevision, donorRevision, walletRevision));
        // The fusion is committed and paid for: nothing after this may read as a failure. A removal or projection that goes wrong is
        // logged, and the login sweep (donor) and the next reconcile (host) finish them from the store.
        try {
            removeFromStorage(player, donor);
        } catch (RuntimeException exception) {
            LOG.error("Fusion committed but donor {} could not be removed now; the next login sweep removes it", donor.getUuid(), exception);
        }
        try {
            project(host, outcome.profile());
        } catch (RuntimeException exception) {
            LOG.error("Fusion committed but host {} could not be projected now; the next reconcile does it", host.getUuid(), exception);
        }
        return transcendent;
    }

    /**
     * The Fuser bond (owner decision 2026-11-20, "permanent bond"): the same checks, rules and price as {@link #fuse}, recorded as a
     * {@link com.cobbleascend.store.Bond}, but the donor is not removed: the caller hands both Pokemon to a Project Fusion Fuser, which
     * makes the donor the fusion's head. Both must be in the party, where the Fuser takes them from. If the Fuser cannot start, the
     * caller undoes this at once with {@link #unbond}; if it never finishes, Project Fusion's refund (or the login sweep) does.
     */
    public Transcendence.Transcendent bond(ServerPlayer player, Pokemon host, Pokemon donor, long hostRevision, long donorRevision, long walletRevision) {
        for (var pokemon : List.of(host, donor)) {
            if (pokemon.isBattleClone() || !player.getUUID().equals(pokemon.getOwnerUUID()) || !inParty(player, pokemon))
                throw new IllegalArgumentException("Both Pokemon must be in your party");
            if (CraftLocks.locked(pokemon)) throw new IllegalStateException(CraftLocks.REASON);
            com.ascensionlib.feature.Features.requireFree(pokemon);
            if (pokemon == donor && com.ascensionlib.box.BoxLocks.locked(pokemon)) throw new IllegalStateException(com.ascensionlib.box.BoxLocks.REASON);
            if (sleeps(pokemon)) throw new IllegalStateException(SLEEPS);
            if (com.ascensionlib.compat.FusionNbt.isFusion(pokemon)) throw new IllegalArgumentException("A fusion cannot be fused again");
        }
        if (com.cobblemon.mod.common.battles.BattleRegistry.INSTANCE.getBattleByParticipatingPlayer(player) != null)
            throw new IllegalStateException("Not during a battle");
        var hostProfile = store.profile(host.getUuid()).orElseThrow(() -> new IllegalArgumentException("The host has no profile"));
        var donorProfile = store.profile(donor.getUuid()).orElseThrow(() -> new IllegalArgumentException("The donor has no profile"));
        if (hostProfile.unique() == null || donorProfile.unique() == null)
            throw new CraftException(CraftException.Reason.NO_UNIQUE, "Both Pokemon must hold a Unique");
        var transcendent = Transcendence.shared().resolve(speciesId(host), hostProfile.unique().uniqueId(),
                speciesId(donor), donorProfile.unique().uniqueId());
        var outcome = store.bond(new com.cobbleascend.store.FuseRequest(
                operationId("bond", host.getUuid() + ":" + donor.getUuid()), player.getUUID(), host.getUuid(), donor.getUuid(),
                speciesId(host), speciesId(donor), hostRevision, donorRevision, walletRevision));
        try {
            project(host, outcome.profile());
        } catch (RuntimeException exception) {
            LOG.error("Bond committed but host {} could not be projected now; the next reconcile does it", host.getUuid(), exception);
        }
        return transcendent;
    }

    /**
     * Undoes the Fuser bond held by {@code hostId} and refunds its price, because the Fuser never finished. Safe to call again: the
     * operation ID is fixed per bond, so a repeat is a replay. Returns false when there is no bond to undo.
     */
    public boolean unbond(UUID hostId, String why) {
        var bond = store.bondOf(hostId).filter(b -> b.hostId().equals(hostId));
        if (bond.isEmpty()) return false;
        store.unbond(operationId("unbond", hostId + ":" + bond.get().fuseOperationId()), hostId);
        LOG.info("Fuser bond of Pokemon {} undone and refunded to {}: {}", hostId, bond.get().playerId(), why);
        return true;
    }

    /** The Fuser bond this Pokemon is the host or donor of, if any. */
    public Optional<com.cobbleascend.store.Bond> bondOf(UUID pokemonId) { return store.bondOf(pokemonId); }

    private static boolean inParty(ServerPlayer player, Pokemon pokemon) {
        for (var member : Cobblemon.INSTANCE.getStorage().getParty(player)) if (member == pokemon) return true;
        return false;
    }

    private static boolean owns(ServerPlayer player, Pokemon pokemon) {
        var storage = Cobblemon.INSTANCE.getStorage();
        for (var owned : storage.getParty(player)) if (owned == pokemon) return true;
        for (var owned : storage.getPC(player)) if (owned == pokemon) return true;
        return false;
    }

    private static void removeFromStorage(ServerPlayer player, Pokemon pokemon) {
        var storage = Cobblemon.INSTANCE.getStorage();
        if (!storage.getParty(player).remove(pokemon) && !storage.getPC(player).remove(pokemon))
            LOG.warn("Consumed Pokemon {} was in neither party nor PC of {}", pokemon.getUuid(), player.getGameProfile().getName());
    }

    /** Whether this Pokemon is a Transcendent (its Unique cannot be replaced) or was consumed by a fusion. */
    public boolean isFused(UUID pokemonId) {
        return store.fusion(pokemonId).isPresent() || store.consumedBy(pokemonId).isPresent();
    }

    /**
     * Operator grant of lifetime attunement to one Pokemon. Unlike the encounter awards this is meant to be repeatable, so every call
     * is its own operation (a fresh id): running the command twice grants twice.
     */
    public ProfileV1 grantAttunement(Pokemon pokemon, int points) {
        var profile = canonical(pokemon).orElseThrow(() -> new IllegalArgumentException("That Pokemon has no ascension profile"));
        if (pokemon.isBattleClone() || pokemon.getOwnerUUID() == null) throw new IllegalArgumentException("Only an owned, non-battle Pokemon");
        var outcome = store.craft(CraftRequest.awardAttunement(UUID.randomUUID(), pokemon.getUuid(), points, profile.revision()));
        project(pokemon, outcome.profile());
        return outcome.profile();
    }

    /** Login sweep over the player's party and PC. Failures are isolated per Pokemon. */
    public int sweep(ServerPlayer player) {
        int handled = 0;
        var storage = Cobblemon.INSTANCE.getStorage();
        var all = new ArrayList<Pokemon>();
        storage.getParty(player).forEach(all::add);
        storage.getPC(player).forEach(all::add);
        for (var pokemon : all) {
            try {
                // A Fuser bond's partner found on its own in storage: the Fuser never finished (a crash rolled the party back, or the
                // Fuser handed both back and the refund hook did not run). A finished bond's host is a fusion and its donor lives inside
                // it, so neither is ever here alone. Undo the bond and refund it; the donor stays, never removed.
                var bond = store.bondOf(pokemon.getUuid());
                if (bond.isPresent()) {
                    if (!com.ascensionlib.compat.FusionNbt.isFusion(pokemon)) unbond(bond.get().hostId(), "partner found unfused at login");
                    if (reconcile(pokemon).isPresent()) handled++;
                    continue;
                }
                // A donor whose fusion committed but whose removal was cut short: finish it, never let it fight or craft again.
                if (store.consumedBy(pokemon.getUuid()).isPresent()) {
                    removeFromStorage(player, pokemon);
                    LOG.info("Removed Pokemon {} consumed by an earlier fusion", pokemon.getUuid());
                    continue;
                }
                if (reconcile(pokemon).isPresent()) handled++;
            } catch (RuntimeException exception) {
                LOG.error("Reconcile failed for Pokemon {}; data preserved", pokemon.getUuid(), exception);
            }
        }
        return handled;
    }

    /** Writes the schema-1 projection and marks the Pokemon dirty; the store remains authoritative. */
    private void project(Pokemon pokemon, ProfileV1 profile) {
        PokemonData.change(pokemon, data -> data.putString(KEY, codec.encode(profile)));
        pokemon.onChange(null);
        store.markProjected(profile.profileId(), profile.revision());
    }
}
