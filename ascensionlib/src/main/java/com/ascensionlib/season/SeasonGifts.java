package com.ascensionlib.season;

import com.ascensionlib.AscensionApi;
import com.ascensionlib.AscensionLib;
import com.cobbleascend.domain.v1.SeasonDates;
import com.cobbleascend.store.ProgressionStore;
import com.cobbleascend.store.SeasonView.Gift;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Hands over what the store says a player is owed: items (when there is room) and the board's rewards, once asked for. Each is marked after it arrived,
 * so one that cannot arrive yet (a full inventory, a missing mod) waits. All of it works without a season: what was earned is kept for good.
 */
final class SeasonGifts {
    private static final Logger LOG = LoggerFactory.getLogger(AscensionLib.MOD_ID);
    /** Players who may still be owed something; the others cost no read. */
    private static final Set<UUID> WAITING = ConcurrentHashMap.newKeySet();
    /** Players told that their inventory is too full, so they hear it once a visit. */
    private static final Set<UUID> TOLD = ConcurrentHashMap.newKeySet();
    /** Whose turn is coming: a gift for everybody is handed to a few players a tick, because each is saved with it. */
    private static final Set<UUID> ASKED = ConcurrentHashMap.newKeySet();
    private static final Set<String> SAID = ConcurrentHashMap.newKeySet();
    private static Handing handing = new Handing();

    private SeasonGifts() {}

    /** Something may wait for this player. */
    static void look(UUID player) { WAITING.add(player); }

    /** On a player from the moment they get a gift until it is marked, so that it is saved in the same file as the items: they have either both or neither. */
    private static final String GIVEN = "ascension_gift:";

    static void joined(ServerPlayer player) {
        var gifts = new java.util.HashSet<String>();
        for (var tag : player.getTags()) if (tag.startsWith(GIVEN)) gifts.add(tag.substring(GIVEN.length()));
        handing.back(player.getUUID().toString(), gifts);
        look(player.getUUID());
    }

    static void clear() { WAITING.clear(); ASKED.clear(); TOLD.clear(); SAID.clear(); handing = new Handing(); }

    static void tick(MinecraftServer server) {
        if (WAITING.isEmpty()) return;
        for (var id : Set.copyOf(WAITING)) {
            var player = server.getPlayerList().getPlayer(id);
            if (player == null) { WAITING.remove(id); TOLD.remove(id); }
            else if (!player.isDeadOrDying() && ASKED.add(id)) com.ascensionlib.wallet.HandOvers.soon(id, () -> {
                ASKED.remove(id);
                var now = server.getPlayerList().getPlayer(id);
                if (now != null && !now.isDeadOrDying() && WAITING.contains(id))
                    SeasonCalendar.guarded("handing over a gift", () -> { if (handOver(now)) WAITING.remove(id); });
            });
        }
    }

    /** Hands over all that can arrive now. True when nothing is left that could arrive later in this visit. */
    static boolean handOver(ServerPlayer player) {
        var store = AscensionApi.store().orElse(null);
        if (store == null) return true;
        boolean all = true;
        var id = player.getUUID();
        // the board is closed now, so what was earned there comes by itself
        boolean over = !SeasonCalendar.isRunning() || SeasonCalendar.moment().phase() == SeasonDates.Phase.AFTER;
        for (var gift : store.seasonGifts(id)) {
            if (gift.handed()) { player.removeTag(GIVEN + gift.gift()); continue; }
            boolean step = gift.item().isEmpty();
            if (!gift.claimed() && !(step && over && store.claimSeasonStep(id, Integer.parseInt(gift.gift().substring("step:".length()))))) continue;
            Runnable mark = () -> store.seasonGiftHanded(id, gift.gift());
            if (step) { if (step(player, gift)) mark.run(); }       // a look or a title may be given twice
            else if (!handing.hand(id + "|" + gift.gift(), () -> room(player, gift),
                    () -> store.seasonState("giving", id + "|" + gift.gift() + "|" + System.currentTimeMillis()), () -> { item(player, gift); player.addTag(GIVEN + gift.gift()); }, () -> com.ascensionlib.wallet.PlayerSave.now(player),
                    () -> { mark.run(); player.removeTag(GIVEN + gift.gift()); })
                    && !unknown(gift.item())) all = false;
        }
        return all;
    }

    // --- items ----------------------------------------------------------------------------------------

    private static boolean unknown(String id) { return itemOf(id) == null; }

    private static Item itemOf(String id) {
        var name = ResourceLocation.tryParse(id);
        return name == null ? null : BuiltInRegistries.ITEM.getOptional(name).orElse(null);
    }

    private static boolean room(ServerPlayer player, Gift gift) {
        var item = itemOf(gift.item());
        if (item == null) { say("no item " + gift.item() + "; the gift is kept", null); return false; }
        int most = item.getDefaultMaxStackSize();
        long free = player.getInventory().items.stream().filter(ItemStack::isEmpty).count();
        if (free < (gift.amount() + most - 1) / most) {
            if (TOLD.add(player.getUUID())) player.sendSystemMessage(Component.literal("A gift is waiting for you. Make some room in your bag."));
            return false;
        }
        return true;
    }

    private static void item(ServerPlayer player, Gift gift) {
        var item = itemOf(gift.item());
        int most = item.getDefaultMaxStackSize();
        for (int left = gift.amount(); left > 0; ) {
            var stack = new ItemStack(item, Math.min(left, most));
            left -= stack.getCount();
            if (!player.getInventory().add(stack) && !stack.isEmpty()) player.drop(stack, false);
        }
    }

    // --- the board's rewards --------------------------------------------------------------------------

    private static boolean step(ServerPlayer player, Gift gift) {
        var config = SeasonConfig.current();
        // a glow for the lamp of step 10, so whoever has no lamp gets one with it
        if (gift.gift().equals(ProgressionStore.FINALE_GIFT)) return cosmetic(player, config.cosmetics().get(10)) & cosmetic(player, config.finaleGift());
        int step = Integer.parseInt(gift.gift().substring("step:".length()));
        if (step == 20) return title(player, config.title());
        if (step == 30) return true;                            // a look for the player's Pip: whoever draws Pip reads it from the view
        return cosmetic(player, config.cosmetics().get(step));
    }

    /** CobbleTowers keeps the titles. Owning one twice changes nothing there, so giving it again is safe. */
    private static boolean title(ServerPlayer player, String title) {
        try {
            var award = method("com.cobbletowers.season.CosmeticsService", "award", 3);
            if (award == null) return false;
            award.invoke(null, player.server, player.getUUID(), Set.of(title));
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            say("the title " + title + " could not be given; it is kept", cause(failure));
            return false;
        }
    }

    /** Snobble Cosmetics keeps the looks. It must know the ID; until its art is installed the reward waits. */
    private static boolean cosmetic(ServerPlayer player, String id) {
        if (id == null) return false;
        try {
            var get = method("net.snobblemon.cosmetics.core.CosmeticRegistry", "get", 1);
            var grant = method("net.snobblemon.cosmetics.core.CosmeticManager", "grant", 2);
            if (get == null || grant == null) return false;
            var look = get.invoke(null, id);
            if (look == null) { say("Snobble Cosmetics has no '" + id + "' yet; the reward is kept", null); return false; }
            grant.invoke(null, player.getUUID(), look);
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            say("the look " + id + " could not be given; it is kept", cause(failure));
            return false;
        }
    }

    /** A public method of another mod by its name and number of parameters; null when that mod is not installed. */
    private static Method method(String owner, String name, int parameters) throws NoSuchMethodException {
        try {
            return Arrays.stream(Class.forName(owner).getMethods()).filter(m -> m.getName().equals(name) && m.getParameterCount() == parameters).findFirst()
                    .orElseThrow(() -> new NoSuchMethodException(owner + "." + name));
        } catch (ClassNotFoundException absent) {
            return null;
        }
    }

    private static Throwable cause(Throwable failure) { return failure instanceof InvocationTargetException wrapped ? wrapped.getCause() : failure; }

    private static void say(String problem, Throwable failure) {
        if (SAID.size() < 100 && SAID.add(problem)) LOG.warn("Season: {}", problem, failure);
    }
}
