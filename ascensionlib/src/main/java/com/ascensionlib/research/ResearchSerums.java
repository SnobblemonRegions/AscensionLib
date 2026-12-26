package com.ascensionlib.research;

import com.ascensionlib.AscensionApi;
import com.ascensionlib.wallet.WalletItems;
import com.cobbleascend.domain.v1.CraftException;
import com.cobbleascend.domain.v1.ResearchException;
import com.cobbleascend.domain.v1.ResearchFamilies;
import com.cobbleascend.domain.v1.Serums;
import com.cobbleascend.store.CraftRequest;
import com.cobbleascend.store.ProgressionStore;
import com.cobbleascend.store.StoreException;
import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.Priority;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.events.pokemon.PokemonCapturedEvent;
import com.cobblemon.mod.common.api.pokemon.stats.Stats;
import com.cobblemon.mod.common.pokemon.Pokemon;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Serums in the running game (docs/FIELD-RESEARCH-DESIGN.md, step 4): crafting, arming and disarming for a player, and the wild capture that uses
 * an armed serum. The store decides and records everything in one transaction keyed by the caught Pokemon; this class only writes the recorded
 * IVs onto the Pokemon and marks it {@code ascensionlib_serum}. A crash between the record and the write is repaired when the owner next joins:
 * the write only raises values, so repeating it is harmless.
 */
public final class ResearchSerums {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/Serums");
    /** The persistent key a serum catch carries: the serum's id. Never rename (decision 9). */
    public static final String SERUM_KEY = "ascensionlib_serum";
    /** CobbleRaids' tag on every raid boss entity: a boss is never a wild catch, even if a ball ever lands on one. */
    static final String RAID_BOSS_TAG = "cobbleraids_raid_boss";

    private ResearchSerums() {}

    public static void register() {
        // LOWEST: Cobblemon and other mods finish their own capture work (bait, natures, profiles are queued) before the serum raises values.
        CobblemonEvents.POKEMON_CAPTURED.subscribe(Priority.LOWEST, (Consumer<PokemonCapturedEvent>) event -> {
            var player = event.getPlayer();
            var server = player.getServer();
            if (server == null) return;
            boolean raidBoss = event.getPokemon().getEntity() != null && event.getPokemon().getEntity().getTags().contains(RAID_BOSS_TAG);
            var pokemon = event.getPokemon();
            // the next task: the Pokemon is in the party or PC by then, so the write is saved with it
            server.execute(() -> captured(player, pokemon, raidBoss));
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> server.execute(() -> repair(handler.getPlayer())));
    }

    // ---- capture ---------------------------------------------------------------------------------------------------------------------------

    static void captured(ServerPlayer player, Pokemon pokemon, boolean raidBoss) {
        var store = AscensionApi.store().orElse(null);
        if (store == null) return;
        try {
            if (store.armedSerums(player.getUUID()).isEmpty()) return;                         // the common case: one cheap read and out
            String species = FieldResearchRuntime.speciesOf(pokemon);
            var facts = new Serums.CaptureFacts(species, ResearchCatalog.legendary(species), ResearchCatalog.mythical(species),
                    ResearchCatalog.ultraBeast(species), raidBoss ? Serums.CaptureKind.RAID : Serums.CaptureKind.WILD);
            var use = store.useArmedSerum(player.getUUID(), ResearchCatalog.get(), facts, pokemon.getUuid(), ivsOf(pokemon));
            if (use.isEmpty()) return;
            project(store, pokemon, use.get());
            player.sendSystemMessage(Component.literal("[Research] ").withStyle(ChatFormatting.AQUA)
                    .append(Component.literal(name(use.get().kind()) + " used on " + pokemon.getSpecies().getName() + ": " + describe(use.get()) + ".")
                            .withStyle(ChatFormatting.WHITE)));
        } catch (RuntimeException failure) {
            LOG.error("A serum could not be applied to {}'s {} ({})", player.getGameProfile().getName(), pokemon.getSpecies().getName(), pokemon.getUuid(), failure);
        }
    }

    /** Writes a recorded serum's IVs onto the Pokemon (only ever raising them), marks it, and records the write. */
    static void project(ProgressionStore store, Pokemon pokemon, ProgressionStore.SerumUse use) {
        int[] target = use.ivs();
        var stats = Serums.Stat.values();
        for (int i = 0; i < stats.length && i < target.length; i++) {
            var stat = cobblemon(stats[i]);
            Integer current = pokemon.getIvs().get(stat);
            int value = Math.min(Serums.MAX_IV, Math.max(0, target[i]));
            if (current == null || current < value) pokemon.setIV(stat, value);
        }
        com.ascensionlib.PokemonData.change(pokemon, data -> data.putString(SERUM_KEY, use.kind().id));
        store.markSerumUseProjected(use.pokemonId());
    }

    /** A joining player's serum catches whose write never happened (the server stopped in between): write them now. */
    static void repair(ServerPlayer player) {
        var store = AscensionApi.store().orElse(null);
        if (store == null) return;
        try {
            for (var use : store.unprojectedSerumUses()) {
                if (!use.playerId().equals(player.getUUID())) continue;
                var pokemon = find(player, use.pokemonId());
                if (pokemon.isEmpty()) continue;                                              // released or traded since: nothing to write onto
                project(store, pokemon.get(), use);
                LOG.info("Wrote a pending {} onto {}'s {}", use.kind().id, player.getGameProfile().getName(), pokemon.get().getUuid());
            }
        } catch (RuntimeException failure) {
            LOG.error("Pending serum writes for {} failed", player.getGameProfile().getName(), failure);
        }
    }

    static int[] ivsOf(Pokemon pokemon) {
        var stats = Serums.Stat.values();
        int[] out = new int[stats.length];
        for (int i = 0; i < stats.length; i++) {
            Integer value = pokemon.getIvs().get(cobblemon(stats[i]));
            out[i] = value == null ? 0 : value;
        }
        return out;
    }

    static Stats cobblemon(Serums.Stat stat) {
        return switch (stat) {
            case HP -> Stats.HP;
            case ATTACK -> Stats.ATTACK;
            case DEFENCE -> Stats.DEFENCE;
            case SPECIAL_ATTACK -> Stats.SPECIAL_ATTACK;
            case SPECIAL_DEFENCE -> Stats.SPECIAL_DEFENCE;
            case SPEED -> Stats.SPEED;
        };
    }

    private static Optional<Pokemon> find(ServerPlayer player, UUID id) {
        if (com.ascensionlib.Departures.gone(player)) return Optional.empty();
        var storage = Cobblemon.INSTANCE.getStorage();
        for (var p : storage.getParty(player)) if (p.getUuid().equals(id)) return Optional.of(p);
        for (var p : storage.getPC(player)) if (p.getUuid().equals(id)) return Optional.of(p);
        return Optional.empty();
    }

    // ---- crafting and arming ---------------------------------------------------------------------------------------------------------------

    /** What a serum request did, for a chat line or a page. */
    public record Result(boolean ok, String message) {}

    /** Crafts {@code quantity} serums into the wallet; vouchers the player carries pay any shortfall. */
    public static Result craft(ServerPlayer player, Serums.Kind kind, int quantity) {
        var store = AscensionApi.store().orElse(null);
        if (store == null) return new Result(false, "Ascension progression is not running.");
        if (quantity < 1 || quantity > kind.limit) return new Result(false, "You can craft 1 to " + kind.limit + " at a time.");
        try {
            WalletItems.depositShortfall(player, Serums.costOf(kind, quantity));
            store.craftSerum(UUID.randomUUID(), player.getUUID(), ResearchCatalog.get(), kind, quantity, CraftRequest.ANY_REVISION);
            return new Result(true, "Crafted " + quantity + " " + name(kind) + (quantity == 1 ? "" : "s") + ". Arm it for a family with /ascend research arm.");
        } catch (ResearchException refused) {
            return new Result(false, switch (refused.detail()) {
                case "NEEDS_RESEARCH" -> name(kind) + " needs family level " + kind.level + " on any family.";
                case "LIMIT_REACHED" -> "You have crafted all " + kind.limit + " " + name(kind) + "s allowed this " + (kind.period == Serums.Period.DAY ? "day" : "week") + ".";
                case "NEEDS_BOSS_SAMPLE" -> name(kind) + " needs a Boss Sample (any species). Win raids to collect them.";
                default -> "Could not craft: " + refused.detail();
            });
        } catch (CraftException refused) {
            return new Result(false, refused.reason() == CraftException.Reason.INSUFFICIENT_FUNDS ? "Not enough materials: " + cost(kind, quantity) + "."
                    : "Could not craft: " + refused.getMessage());
        } catch (StoreException refused) {
            return new Result(false, "Could not craft: " + refused.getMessage());
        }
    }

    /** Arms one serum from the wallet for the family of {@code species}, with the stats the player chose. */
    public static Result arm(ServerPlayer player, Serums.Kind kind, String species, List<Serums.Stat> chosen) {
        var store = AscensionApi.store().orElse(null);
        if (store == null) return new Result(false, "Ascension progression is not running.");
        var catalog = ResearchCatalog.get();
        var family = catalog.familyOf(species);
        if (family.isEmpty()) return new Result(false, "Unknown species: " + species);
        String familyName = FieldResearchRuntime.display(family.get().id());
        try {
            WalletItems.depositShortfall(player, java.util.Map.of(kind.material(), 1L));
            store.armSerum(UUID.randomUUID(), player.getUUID(), catalog, kind, family.get().id(), chosen, excluded(family.get()));
            return new Result(true, name(kind) + " armed for the " + familyName + " line (" + statNames(chosen)
                    + "). It is used on your next wild catch of any Pokemon in that line.");
        } catch (ResearchException refused) {
            return new Result(false, switch (refused.detail()) {
                case "NEEDS_RESEARCH" -> name(kind) + " needs level " + kind.level + " on the " + familyName + " line.";
                case "ALREADY_ARMED" -> "A serum is already armed for the " + familyName + " line. Disarm it first.";
                case "EXCLUDED_FAMILY" -> "Serums never work on the " + familyName + " line (legendary, mythical, Ultra Beast or Ditto).";
                case "WRONG_STAT_COUNT", "DUPLICATE_STAT" -> name(kind) + " takes " + kind.chosen + " different stat" + (kind.chosen == 1 ? "" : "s") + ".";
                default -> "Could not arm: " + refused.detail();
            });
        } catch (CraftException refused) {
            return new Result(false, refused.reason() == CraftException.Reason.INSUFFICIENT_FUNDS ? "You have no " + name(kind) + ". Craft one first."
                    : "Could not arm: " + refused.getMessage());
        } catch (StoreException refused) {
            return new Result(false, "Could not arm: " + refused.getMessage());
        }
    }

    /** Disarms the serum armed for the family of {@code species} (or a family id a catalog change removed) back into the wallet. */
    public static Result disarm(ServerPlayer player, String speciesOrFamily) {
        var store = AscensionApi.store().orElse(null);
        if (store == null) return new Result(false, "Ascension progression is not running.");
        String family = ResearchCatalog.get().familyOf(speciesOrFamily).map(ResearchFamilies.Family::id).orElse(ResearchFamilies.normalise(speciesOrFamily));
        if (family == null) return new Result(false, "Unknown species: " + speciesOrFamily);
        try {
            store.disarmSerum(UUID.randomUUID(), player.getUUID(), family);
            return new Result(true, "Serum disarmed from the " + FieldResearchRuntime.display(family) + " line and back in your wallet.");
        } catch (ResearchException refused) {
            return new Result(false, "No serum is armed for the " + FieldResearchRuntime.display(family) + " line.");
        }
    }

    /** Whether no species of a family can ever take a serum (Ditto alone, a legendary line): arming it would only strand the serum. */
    static boolean excluded(ResearchFamilies.Family family) {
        for (var s : family.species())
            if (Serums.speciesEligible(s, ResearchCatalog.legendary(s), ResearchCatalog.mythical(s), ResearchCatalog.ultraBeast(s))) return false;
        return true;
    }

    // ---- words -------------------------------------------------------------------------------------------------------------------------------

    public static String name(Serums.Kind kind) {
        return switch (kind) {
            case FLOOR -> "Floor Serum";
            case FOCUS -> "Focus Serum";
            case PRIME -> "Prime Serum";
        };
    }

    public static String statName(Serums.Stat stat) {
        return switch (stat) {
            case HP -> "HP";
            case ATTACK -> "Attack";
            case DEFENCE -> "Defense";
            case SPECIAL_ATTACK -> "Sp. Atk";
            case SPECIAL_DEFENCE -> "Sp. Def";
            case SPEED -> "Speed";
        };
    }

    static String statNames(List<Serums.Stat> stats) {
        var names = new ArrayList<String>();
        for (var s : stats) names.add(statName(s));
        return String.join(" and ", names);
    }

    /** What a serum raised, e.g. {@code Attack 12 -> 20, Speed -> 31}. */
    static String describe(ProgressionStore.SerumUse use) {
        if (use.raised().isEmpty()) return "its IVs already met the serum";
        var parts = new ArrayList<String>();
        int[] ivs = use.ivs();
        for (var stat : use.raised()) parts.add(statName(stat) + " " + ivs[stat.ordinal()]);
        return String.join(", ", parts) + " IV";
    }

    static String cost(Serums.Kind kind, int quantity) {
        var parts = new ArrayList<String>();
        Serums.costOf(kind, quantity).forEach((m, n) -> parts.add(n + " " + com.cobbleascend.domain.v1.CurrencyItems.spec(m).name()));
        if (kind.bossSamples > 0) parts.add(kind.bossSamples * quantity + " Boss Sample" + (kind.bossSamples * quantity == 1 ? "" : "s"));
        return String.join(", ", parts);
    }

    /** Parses {@code floor}, {@code floor_serum}, {@code Floor Serum}. */
    public static Optional<Serums.Kind> kindOf(String text) {
        String t = text.trim().toLowerCase(Locale.ROOT).replace(' ', '_');
        for (var kind : Serums.Kind.values()) if (kind.id.equals(t) || kind.id.equals(t + "_serum")) return Optional.of(kind);
        return Optional.empty();
    }
}
