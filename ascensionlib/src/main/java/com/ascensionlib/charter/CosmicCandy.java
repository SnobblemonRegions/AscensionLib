package com.ascensionlib.charter;

import com.ascensionlib.AscensionApi;
import com.ascensionlib.CraftLocks;
import com.ascensionlib.PrestigeRank;
import com.ascensionlib.wallet.WalletItems;
import com.cobbleascend.domain.v1.CraftException;
import com.cobbleascend.domain.v1.MaterialId;
import com.cobbleascend.store.StoreException;
import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.Priority;
import com.cobblemon.mod.common.api.callback.PartySelectCallbacks;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.events.pokemon.ExperienceGainedEvent;
import com.cobblemon.mod.common.api.pokemon.experience.SidemodExperienceSource;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.pokemon.Pokemon;
import java.util.ArrayList;
import java.util.UUID;
import java.util.function.Consumer;
import kotlin.Unit;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Eating a Cosmic Candy: right-click, choose a prestiged Pokemon on its way back to level 100, and it gains a tenth of that whole way.
 *
 * <p>Threat model:
 * <ul>
 * <li>Copied stacks: a candy is a voucher, and each one eaten is taken out of its batch in the store before the experience is given.</li>
 * <li>A choice made on an old screen (the Pokemon traded, stored, released, already at 100, or the candy gone): everything is looked at again
 * when the answer comes in, from the player's own party and inventory. The client only names a slot.</li>
 * <li>Getting past the server's level cap: the experience goes the way all experience does, so whatever limits that limits this. If the whole
 * amount would not fit under the cap the candy is refused rather than half wasted.</li>
 * <li>Stacking with the threefold experience of a prestiged Pokemon, or any other bonus: the amount is put back last of all.</li>
 * <li>In a battle, or on a Pokemon that is only lent: refused.</li>
 * </ul>
 */
public final class CosmicCandy {
    private static final Logger LOG = LoggerFactory.getLogger("AscensionLib/Charters");
    /** One candy is worth this part of all the experience between nothing and level 100. */
    private static final int SHARE = 10, TOP = 100;

    /** One candy on its way down, from the call that gives the experience to the events inside it. */
    private static final class Bite {
        final ServerPlayer player;
        final Pokemon pokemon;
        final int amount;
        final UUID batch;
        String refusal;
        boolean eaten;

        Bite(ServerPlayer player, Pokemon pokemon, int amount, UUID batch) {
            this.player = player;
            this.pokemon = pokemon;
            this.amount = amount;
            this.batch = batch;
        }
    }

    private static Bite bite;

    private CosmicCandy() {}

    public static void register() {
        UseItemCallback.EVENT.register((player, world, hand) -> {
            var stack = player.getItemInHand(hand);
            if (!candy(stack)) return InteractionResultHolder.pass(stack);
            if (player instanceof ServerPlayer hungry) choose(hungry);
            return InteractionResultHolder.success(stack);
        });
        // first of all: what the level cap has left of it, before anyone multiplies it. Last of all: the candy goes, and the amount is its own.
        CobblemonEvents.EXPERIENCE_GAINED_EVENT_PRE.subscribe(Priority.HIGHEST, (Consumer<ExperienceGainedEvent.Pre>) event -> {
            if (bite == null || event.getPokemon() != bite.pokemon || event.getExperience() >= bite.amount) return;
            bite.refusal = CAPPED;
            event.cancel();
        });
        CobblemonEvents.EXPERIENCE_GAINED_EVENT_PRE.subscribe(Priority.LOWEST, (Consumer<ExperienceGainedEvent.Pre>) event -> {
            if (bite == null || event.getPokemon() != bite.pokemon || event.isCanceled() || bite.eaten) return;
            bite.refusal = burn(bite);
            if (bite.refusal != null) event.cancel();
            else {
                bite.eaten = true;
                event.setExperience(bite.amount);
            }
        });
    }

    private static final String CAPPED = "Your level cap leaves no room for a whole candy. Raise the cap first.";

    private static boolean candy(ItemStack stack) {
        return WalletItems.parse(stack).filter(held -> held.material() == MaterialId.COSMIC_CANDY && held.batch() != null).isPresent();
    }

    /** What one candy gives this Pokemon: a tenth of the whole way, or the rest of it when less is left. */
    static int worth(int current, int whole) { return Math.max(0, Math.min((whole + SHARE - 1) / SHARE, whole - current)); }

    private static int worth(Pokemon pokemon) { return worth(pokemon.getExperience(), pokemon.getExperienceGroup().getExperience(TOP)); }

    /** Why this Pokemon may not have one, or null when it may. */
    private static String refusal(Pokemon pokemon) {
        if (PrestigeRank.of(pokemon) == 0) return "Only a prestiged Pokemon can eat a Cosmic Candy.";
        if (pokemon.getLevel() >= TOP || worth(pokemon) == 0) return pokemon.getDisplayName(false).getString() + " is at level 100 already.";
        return CraftLocks.locked(pokemon) ? "This Pokemon is on loan." : null;
    }

    private static void choose(ServerPlayer player) {
        if (BattleRegistry.getBattleByParticipatingPlayer(player) != null) { tell(player, "Not during a battle."); return; }
        var party = new ArrayList<Pokemon>();
        for (var pokemon : Cobblemon.INSTANCE.getStorage().getParty(player)) party.add(pokemon);
        if (party.stream().noneMatch(p -> refusal(p) == null)) {
            tell(player, "No Pokemon in your party can eat this: it is for prestiged ones on their way back to level 100.");
            return;
        }
        PartySelectCallbacks.INSTANCE.createFromPokemon(player, Component.literal("Feed a Cosmic Candy"), party, p -> refusal(p) == null, chosen -> {
            feed(player, chosen.getUuid());
            return Unit.INSTANCE;
        });
    }

    /** Feeds one candy the player carries to one of their party; both are found afresh. */
    public static void feed(ServerPlayer player, UUID id) {
        if (com.ascensionlib.Departures.gone(player) || !player.isAlive()) return;
        if (BattleRegistry.getBattleByParticipatingPlayer(player) != null) { tell(player, "Not during a battle."); return; }
        Pokemon pokemon = null;
        for (var each : Cobblemon.INSTANCE.getStorage().getParty(player)) if (each.getUuid().equals(id)) pokemon = each;
        if (pokemon == null) { tell(player, "That Pokemon is not in your party."); return; }
        var why = refusal(pokemon);
        if (why != null) { tell(player, why); return; }
        ItemStack stack = null;
        for (int slot = 0; slot < player.getInventory().getContainerSize() && stack == null; slot++)
            if (candy(player.getInventory().getItem(slot))) stack = player.getInventory().getItem(slot);
        if (stack == null) { tell(player, "You have no Cosmic Candy left."); return; }
        int before = pokemon.getLevel(), amount = worth(pokemon);
        var name = pokemon.getDisplayName(false).getString();
        var now = new Bite(player, pokemon, amount, WalletItems.parse(stack).orElseThrow().batch());
        try {
            bite = now;
            pokemon.addExperienceWithPlayer(player, new SidemodExperienceSource("ascensionlib"), amount);
        } finally {
            bite = null;
        }
        if (!now.eaten) {
            tell(player, now.refusal == null ? CAPPED : now.refusal);                          // no event at all: the cap left nothing of it
            return;
        }
        stack.shrink(1);
        player.getInventory().setChanged();
        player.level().playSound(null, player.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.7f, 1.5f);
        player.displayClientMessage(Component.literal(name + " ate a Cosmic Candy: level " + before + " to " + pokemon.getLevel()).withStyle(ChatFormatting.LIGHT_PURPLE), true);
        LOG.info("{} fed a Cosmic Candy to {} ({}): {} experience, level {} to {}", player.getGameProfile().getName(), name, id, amount, before, pokemon.getLevel());
    }

    /** Takes one out of its batch; the reason when it cannot be. */
    private static String burn(Bite bite) {
        var store = AscensionApi.store().orElse(null);
        if (store == null) return "Progression is unavailable.";
        try {
            store.eatCandy(UUID.randomUUID(), bite.player.getUUID(), bite.pokemon.getUuid(), bite.batch);
            return null;
        } catch (CraftException refused) {
            return "This candy was already eaten.";
        } catch (StoreException failure) {
            LOG.warn("Could not take a Cosmic Candy of {}: {}", bite.player.getGameProfile().getName(), failure.getMessage());
            return failure.code() == StoreException.Code.UNKNOWN_VOUCHER ? "This candy is not real." : "It cannot be eaten right now. Nothing was taken.";
        }
    }

    private static void tell(ServerPlayer player, String line) { player.displayClientMessage(Component.literal(line).withStyle(ChatFormatting.RED), true); }
}
