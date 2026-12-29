package com.ascensionlib.signature;

import com.ascensionlib.AscensionApi;
import com.ascensionlib.CraftLocks;
import com.ascensionlib.wallet.WalletItems;
import com.cobbleascend.domain.v1.MaterialId;
import com.cobbleascend.domain.v1.Tunables;
import com.cobbleascend.store.ProgressionStore.MoveChange;
import com.cobbleascend.store.StoreException;
import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.CobblemonItemComponents;
import com.cobblemon.mod.common.CobblemonItems;
import com.cobblemon.mod.common.CobblemonSounds;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.item.components.TMMoveComponent;
import com.cobblemon.mod.common.pokemon.Pokemon;
import java.util.UUID;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Players' own moves as TMs (docs/SIGNATURE-MOVES.md): Cobblemon's own TM item with the move on it, printed on one of its Blank TMs. Cobblemon would refuse to
 * teach it, for no species has the move on its list, so using one on a Pokemon is answered here. Also the Master Discs that let a player make another move.
 */
public final class CustomTms {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/Signature");

    private CustomTms() {}

    static void register() {
        com.ascensionlib.feature.CharterFinished.EVENT.register(CustomTms::payCharter);
        UseEntityCallback.EVENT.register((user, world, hand, entity, hit) -> {
            if (!(user instanceof ServerPlayer player) || !(entity instanceof PokemonEntity target) || player.isSpectator()) return InteractionResult.PASS;
            var entry = on(player.getItemInHand(hand));
            if (entry == null) return InteractionResult.PASS;
            // a click arrives once for the exact spot and once for the Pokemon: only one of them teaches
            if (hit == null && hand == InteractionHand.MAIN_HAND) use(player, hand, target.getPokemon(), entry);
            return InteractionResult.SUCCESS;
        });
    }

    static ItemStack tm(SignatureBook.Entry entry, int count) {
        var stack = new ItemStack(CobblemonItems.TECHNICAL_MACHINE, count);
        stack.set(CobblemonItemComponents.TM_MOVE, new TMMoveComponent(entry.id()));
        return stack;
    }

    /** The custom move on this TM, or null. */
    static SignatureBook.Entry on(ItemStack stack) {
        if (!stack.is(CobblemonItems.TECHNICAL_MACHINE)) return null;
        var move = stack.get(CobblemonItemComponents.TM_MOVE);
        var entry = move == null ? null : SignatureBook.named(move.getMoveName());
        return entry != null && entry.real() ? entry : null;
    }

    /** Why this Pokemon cannot learn the move, or "". {@code short}er than a sentence: the page shows it under the Pokemon. */
    static String refusal(Pokemon pokemon, SignatureBook.Entry entry) {
        if (entry.row.disabled()) return "Taken down";
        if (CraftLocks.locked(pokemon)) return "On loan";
        if (!SignatureWeb.types(pokemon).contains(entry.spec.type())) return "Not a " + entry.spec.type() + " type";
        return SignatureBook.known(pokemon) == entry ? "Knows it" : "";
    }

    static boolean use(ServerPlayer player, InteractionHand hand, Pokemon pokemon, SignatureBook.Entry entry) {
        String name = pokemon.getDisplayName(false).getString();
        if (!player.getUUID().equals(pokemon.getOwnerUUID())) return say(player, false, "That is not your Pokémon.");
        if (AscensionApi.store().isEmpty()) return say(player, false, "Ascension progression is not running.");
        if (BattleRegistry.INSTANCE.getBattleByParticipatingPlayer(player) != null) return say(player, false, "Not during a battle.");
        String why = refusal(pokemon, entry);
        if (!why.isEmpty()) return say(player, false, name + " cannot learn " + entry.row.name() + ": " + why.toLowerCase(java.util.Locale.ROOT) + ".");
        var other = SignatureBook.known(pokemon);
        // one custom move for each Pokemon; the old one is only given up on purpose
        if (other != null && !player.isShiftKeyDown()) return say(player, false, name + " already knows " + other.row.name() + ". Sneak and use the TM to replace it.");
        SignatureBook.teach(pokemon, entry);
        if (!player.hasInfiniteMaterials() && !Cobblemon.INSTANCE.getConfig().getInfiniteTmUses()) player.getItemInHand(hand).shrink(1);
        player.playNotifySound(CobblemonSounds.MOVE_LEARN, SoundSource.MASTER, 1, 1);
        boolean ready = SignatureBook.slotOf(pokemon.getMoveSet(), entry.id()) >= 0;
        return say(player, true, name + " learned " + entry.row.name() + "!" + (ready ? "" : " Swap it in from its moves."));
    }

    private static boolean say(ServerPlayer player, boolean ok, String text) {
        player.displayClientMessage(Component.literal(text).withStyle(ok ? ChatFormatting.GREEN : ChatFormatting.RED), true);
        return ok;
    }

    static int blanks(ServerPlayer player) { return player.getInventory().countItem(CobblemonItems.BLANK_TM); }

    /** Prints one TM on a Blank TM from the player's pockets. "" when done, else why not. */
    static String print(ServerPlayer player, SignatureBook.Entry entry) {
        if (entry.row.disabled()) return "Staff took this move down.";
        if (!entry.row.shared() && !entry.row.authorId().equals(player.getUUID())) return "That move is not shared any more.";
        if (!player.hasInfiniteMaterials() && blanks(player) < 1) return "You need a Blank TM. Craft them from amethyst and glass panes.";
        if (!entry.row.locked()) entry = SignatureBook.changed(entry, MoveChange.PRESS);          // before the TM exists
        if (!player.hasInfiniteMaterials()) player.getInventory().clearOrCountMatchingItems(s -> s.is(CobblemonItems.BLANK_TM), 1, player.inventoryMenu.getCraftSlots());
        player.getInventory().placeItemBackInInventory(tm(entry, 1));
        player.playNotifySound(CobblemonSounds.TM_USE, SoundSource.MASTER, 1, 1);
        return "";
    }

    // ---- Master Discs -----------------------------------------------------------------------------------------------------------------------------

    /** Discs in the wallet and in the player's pockets. */
    static long discs(ServerPlayer player) {
        long n = AscensionApi.store().map(s -> s.wallet(player.getUUID()).balance(MaterialId.MASTER_DISC)).orElse(0L);
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) if (disc(inventory.getItem(i))) n += inventory.getItem(i).getCount();
        return n;
    }

    private static boolean disc(ItemStack stack) { return WalletItems.parse(stack).filter(p -> p.material() == MaterialId.MASTER_DISC && p.batch() != null).isPresent(); }

    /** Sees to it that the wallet has a disc to pay with: takes one from the player's pockets when it is empty. */
    static boolean discReady(ServerPlayer player) {
        var store = AscensionApi.store().orElseThrow();
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize() && store.wallet(player.getUUID()).balance(MaterialId.MASTER_DISC) < 1; i++) {
            var stack = inventory.getItem(i);
            if (!disc(stack)) continue;
            try {
                store.redeemVoucher(UUID.randomUUID(), player.getUUID(), WalletItems.parse(stack).orElseThrow().batch(), 1);
                stack.shrink(1);
            } catch (StoreException unknown) {
                LOG.warn("A Master Disc {} carries could not be used: {}", player.getGameProfile().getName(), unknown.getMessage());
            }
        }
        return store.wallet(player.getUUID()).balance(MaterialId.MASTER_DISC) > 0;
    }

    /**
     * A finished Route Charter holds a Master Disc now and then. Safe to repeat for the same run: rolled and paid once. Never throws, so it cannot stop the
     * Charter's own reward. {@code run} is the operation the Charter's reward is paid under.
     */
    public static void payCharter(MinecraftServer server, UUID run, UUID owner, int tier) {
        try {
            var store = AscensionApi.store().orElse(null);
            var operation = UUID.nameUUIDFromBytes(("master-disc|" + run).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            if (store == null || !store.payMasterDisc(operation, owner, Tunables.current().customMoves().percent(tier))) return;
            LOG.info("{} found a Master Disc in a tier {} Charter", owner, tier);
            var player = server.getPlayerList().getPlayer(owner);
            if (player == null) return;                                       // it waits, and is delivered when they join
            player.sendSystemMessage(Component.literal("You found a Master Disc! It lets you make one more move of your own. ").withStyle(ChatFormatting.GOLD).append(MasterCard.button()));
            WalletItems.deliverPending(player);
        } catch (RuntimeException failure) {
            LOG.error("The Master Disc roll of Charter run {} for {} failed", run, owner, failure);
        }
    }
}
