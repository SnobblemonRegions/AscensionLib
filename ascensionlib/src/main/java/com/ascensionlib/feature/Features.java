package com.ascensionlib.feature;

import com.ascensionlib.ProfileService;
import com.cobbleascend.domain.v1.BattleFx;
import com.cobbleascend.domain.v1.Origin;
import com.cobbleascend.domain.v1.ProfileV1;
import com.cobbleascend.domain.v1.StarDefinition;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * What the feature mods put into the library, and what the library asks them. Each {@code add} or {@code set} is called from
 * {@link AscensionFeature#register}; without a feature mod, every question here has the plain answer.
 */
public final class Features {
    private static final Logger LOG = LoggerFactory.getLogger("ascensionlib");
    /** The feature mods a full Snobblemon server runs, by id. Existing worlds need all of them: their structures and items live there. */
    public static final List<String> EXPECTED = List.of("ascensionworlds", "ascensionarena", "ascensioncharters");

    private static final List<Supplier<LiteralArgumentBuilder<CommandSourceStack>>> PLAYER = new ArrayList<>(), ADMIN = new ArrayList<>(), TEST = new ArrayList<>();
    private static final List<Function<Pokemon, Optional<String>>> BUSY = new ArrayList<>();
    private static final List<Function<Pokemon, List<BattleFx.Effect>>> BOSS_RULES = new ArrayList<>();
    private static final List<ToIntFunction<Entity>> TIERS = new ArrayList<>();
    private static final List<Supplier<Map<String, byte[]>>> PACK_FILES = new ArrayList<>();
    private static WildCatch wildCatch = (service, player, pokemon, origin, tier) -> null;
    private static StarItem starItem;
    private static Research research = new Research() {};

    private Features() {}

    /** Starts every feature mod. One that fails stops the server, as a failing part of the library itself always did. */
    public static void registerAll() {
        for (var feature : FabricLoader.getInstance().getEntrypoints(AscensionFeature.ENTRYPOINT, AscensionFeature.class)) feature.register();
    }

    /** Says loudly which feature mods are missing; run at every server start. */
    public static void reportMissing() {
        var missing = EXPECTED.stream().filter(id -> !FabricLoader.getInstance().isModLoaded(id)).toList();
        if (!missing.isEmpty()) LOG.warn("AscensionLib runs WITHOUT {}. A world made with them needs them: without them its structures, dimensions and "
                + "items stop working. Stop the server and add the missing jars unless this is meant.", String.join(", ", missing));
    }

    // ---- commands ---------------------------------------------------------------------------------------------------------------------------

    /** A part of {@code /ascend}. Built anew every time the commands are. */
    public static void addCommand(Supplier<LiteralArgumentBuilder<CommandSourceStack>> node) { PLAYER.add(node); }

    /** A part of {@code /ascend admin}. */
    public static void addAdminCommand(Supplier<LiteralArgumentBuilder<CommandSourceStack>> node) { ADMIN.add(node); }

    /** A command of its own for tests; it may give null when tests are off. */
    public static void addTestCommand(Supplier<LiteralArgumentBuilder<CommandSourceStack>> node) { TEST.add(node); }

    public static void eachCommand(Consumer<LiteralArgumentBuilder<CommandSourceStack>> to) { PLAYER.forEach(node -> to.accept(node.get())); }

    public static void eachAdminCommand(Consumer<LiteralArgumentBuilder<CommandSourceStack>> to) { ADMIN.forEach(node -> to.accept(node.get())); }

    public static void eachTestCommand(Consumer<LiteralArgumentBuilder<CommandSourceStack>> to) {
        for (var supplier : TEST) {
            var node = supplier.get();
            if (node != null) to.accept(node);
        }
    }

    // ---- Pokemon that are busy --------------------------------------------------------------------------------------------------------------

    /** Says why a Pokemon may not be crafted, fused or cleared out just now, or nothing. */
    public static void addBusy(Function<Pokemon, Optional<String>> reason) { BUSY.add(reason); }

    public static Optional<String> busy(Pokemon pokemon) {
        for (var one : BUSY) {
            var reason = one.apply(pokemon);
            if (reason.isPresent()) return reason;
        }
        return Optional.empty();
    }

    /** @throws IllegalStateException with the reason when the Pokemon is busy */
    public static void requireFree(Pokemon pokemon) {
        busy(pokemon).ifPresent(reason -> { throw new IllegalStateException(reason); });
    }

    // ---- battles and catches ----------------------------------------------------------------------------------------------------------------

    /** The least rating tier of an opponent, whatever the place gives; 0 for one that is not yours. */
    public static void addOpponentTier(ToIntFunction<Entity> tier) { TIERS.add(tier); }

    public static int opponentTier(Entity entity) {
        int most = 0;
        for (var tier : TIERS) most = Math.max(most, tier.applyAsInt(entity));
        return most;
    }

    /** The rules a boss of the mod's own fights by; none for any other Pokemon. */
    public static void addBossRules(Function<Pokemon, List<BattleFx.Effect>> rules) { BOSS_RULES.add(rules); }

    public static List<BattleFx.Effect> bossRules(Pokemon pokemon) {
        for (var one : BOSS_RULES) {
            var rules = one.apply(pokemon);
            if (!rules.isEmpty()) return rules;
        }
        return List.of();
    }

    /** Makes the profile of a fresh wild catch in a way of its own, or gives null to leave it to the library. */
    @FunctionalInterface public interface WildCatch {
        ProfileV1 acquire(ProfileService service, ServerPlayer player, Pokemon pokemon, Origin origin, int tier);
    }

    public static void setWildCatch(WildCatch rule) { wildCatch = rule; }

    public static WildCatch wildCatch() { return wildCatch; }

    // ---- items ------------------------------------------------------------------------------------------------------------------------------

    @FunctionalInterface public interface StarItem { ItemStack create(UUID itemId, StarDefinition star); }

    public static void setStarItem(StarItem maker) { starItem = maker; }

    /** Makes the item of a star, when a mod that has them is installed. */
    public static Optional<StarItem> starItem() { return Optional.ofNullable(starItem); }

    /** Files for the server's resource pack, by their path in it. */
    public static void addPackFiles(Supplier<Map<String, byte[]>> files) { PACK_FILES.add(files); }

    public static void eachPackFile(java.util.function.BiConsumer<String, byte[]> to) { PACK_FILES.forEach(files -> files.get().forEach(to)); }

    // ---- research ---------------------------------------------------------------------------------------------------------------------------

    /** The answers behind {@link com.ascensionlib.AscensionResearch}; these are the ones of a server without Field Research. */
    public interface Research {
        default double raidCatchChance(UUID player, String speciesId, double base) { return base > 0 ? Math.min(base, 1.0) : 0; }      // NaN gives 0

        default int familyLevel(UUID player, String speciesId) { return 0; }

        default boolean fullyResearched(UUID player, String speciesId) { return false; }
    }

    public static void setResearch(Research answers) { research = answers; }

    public static Research research() { return research; }

    // ---- season -----------------------------------------------------------------------------------------------------------------------------

    /** What the Charting Atlas knows of a player's season (season/SeasonParts); these are the answers of a server without it. */
    public interface SeasonAtlas {
        /** A JSON list of the Torn Charters it knows: n, owned, used, finished. */
        default String torn(UUID player) { return "[]"; }

        /** A small JSON object: owed, paid, type. */
        default String firstCharter(UUID player) { return "{\"owed\":false,\"paid\":false,\"type\":\"\"}"; }

        default List<String> keepersMet(UUID player) { return List.of(); }

        /** Gives a Torn Charter back unused, for a season begun anew. */
        default void resetTorn(UUID player, int number) {}
    }

    private static SeasonAtlas seasonAtlas = new SeasonAtlas() {};

    public static void setSeasonAtlas(SeasonAtlas answers) { seasonAtlas = answers; }

    public static SeasonAtlas seasonAtlas() { return seasonAtlas; }
}
