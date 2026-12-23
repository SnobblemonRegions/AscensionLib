package com.ascensionlib.constellation;

import com.ascensionlib.AscensionApi;
import com.ascensionlib.ProfileService;
import com.ascensionlib.net.RateLimit;
import com.ascensionlib.wallet.WalletItems;
import com.cobbleascend.domain.v1.MaterialId;
import com.cobbleascend.domain.v1.StarDefinition;
import com.cobbleascend.domain.v1.StarRules;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Crafting a star at a vanilla crafting table (docs/STARS-DESIGN.md, "Crafting"): the star's own item in the middle, Star Core vouchers around it.
 * The result slot only ever shows a preview that cannot be picked up; clicking it crafts, which takes the cores out of their voucher batches and
 * writes the star's ledger row in one store transaction, then consumes the grid and hands the star over. Nothing is registered as a recipe, so no
 * auto-crafter can make one.
 *
 * <p>Recipes are secrets: until the star is in the player's book, the preview names nothing about it (no name, effect, family colour or id).
 *
 * <p>All calls are on the server thread.
 */
public final class StarCrafting {
    private static final Logger LOG = LoggerFactory.getLogger("ascensionlib");
    private static final String PREVIEW_KEY = "ascensionlib_star_preview";
    /** CraftingMenu's slots: the result is 0, the grid is 1 to 9 row by row. */
    private static final int GRID_FIRST = 1, GRID_LAST = 9, OFFHAND = 40;

    private StarCrafting() {}

    /** Puts the preview in the result slot when the grid makes a star and nothing else claimed the slot. */
    public static void showPreview(CraftingMenu menu, ServerPlayer player, CraftingContainer grid, ResultContainer result) {
        if (grid.getWidth() != 3 || grid.getHeight() != 3 || !result.getItem(0).isEmpty()) return;
        var service = AscensionApi.service().orElse(null);
        if (service == null) return;
        var definition = match(service, grid.getItems()).orElse(null);
        if (definition == null) return;
        boolean found = service.store().starBook(player.getUUID()).contains(definition.id());
        var preview = preview(found ? definition : null, service.starRules().craftCores(definition.id()));
        result.setItem(0, preview);
        menu.setRemoteSlot(0, preview);
        player.connection.send(new ClientboundContainerSetSlotPacket(menu.containerId, menu.incrementStateId(), 0, preview));
    }

    public static boolean isPreview(ItemStack stack) {
        if (stack.isEmpty() || !stack.is(Items.NETHER_STAR)) return false;
        var data = stack.get(DataComponents.CUSTOM_DATA);
        return data != null && data.copyTag().contains(PREVIEW_KEY);
    }

    /**
     * A click on the result slot while it shows a star (the caller has already cancelled vanilla's). A plain click puts the star on an empty
     * cursor, a shift click in a free slot, a number key in that empty slot; any other click, and a click with nowhere to put it, does nothing.
     */
    public static void take(ServerPlayer player, CraftingMenu menu, int button, ClickType click) {
        var service = AscensionApi.service().orElse(null);
        if (service == null) return;
        var cells = new ArrayList<ItemStack>(9);
        for (int i = GRID_FIRST; i <= GRID_LAST; i++) cells.add(menu.getSlot(i).getItem());
        var definition = match(service, cells).orElse(null);
        if (definition == null) return;
        var inventory = player.getInventory();
        boolean toCursor = click == ClickType.PICKUP && menu.getCarried().isEmpty();
        boolean toKey = click == ClickType.SWAP && (button >= 0 && button < 9 || button == OFFHAND) && inventory.getItem(button).isEmpty();
        boolean toInventory = click == ClickType.QUICK_MOVE && inventory.getFreeSlot() >= 0;
        if (!toCursor && !toKey && !toInventory) return;
        if (!RateLimit.allow(player.getUUID(), "star.table", 3, 2)) return;

        var batches = new HashMap<UUID, Long>();
        var used = new ArrayList<Integer>();
        for (int i = 0; i < cells.size(); i++) {
            if (cells.get(i).isEmpty()) continue;
            used.add(GRID_FIRST + i);
            WalletItems.parse(cells.get(i)).ifPresent(core -> batches.merge(core.batch(), 1L, Long::sum));
        }
        // read before the craft writes them, so the player can be told what is new
        boolean newToBook = !service.store().starBook(player.getUUID()).contains(definition.id());
        boolean firstEver = !service.store().starFirsts().containsKey(definition.id());
        UUID itemId;
        try {
            itemId = service.craftStar(player, definition.id(), batches, UUID.randomUUID());
        } catch (IllegalStateException refused) {
            player.sendSystemMessage(Component.literal("[Star] Not crafted: " + refused.getMessage()));
            return;
        } catch (RuntimeException exception) {
            LOG.warn("Star crafting failed for {}: {}", player.getGameProfile().getName(), exception.getMessage());
            player.sendSystemMessage(Component.literal("[Star] Not crafted: those Star Cores could not be read."));
            return;
        }
        for (int slot : used) menu.getSlot(slot).remove(1);
        var star = StarItems.create(itemId, definition);
        if (toCursor) menu.setCarried(star);
        else if (toKey) inventory.setItem(button, star);
        else if (!inventory.add(star)) player.drop(star, false);
        LOG.info("Player {} crafted star item {} ({}) at a crafting table", player.getUUID(), itemId, definition.id());
        com.ascensionlib.web.SeasonLink.post(player, "star.made");
        com.ascensionlib.atlas.SeasonRecords.changed(player.getUUID());
        if (firstEver) player.sendSystemMessage(Component.literal("[Star] You are the first to make the " + definition.name() + " Star."));
        else if (newToBook) player.sendSystemMessage(Component.literal("[Star] The " + definition.name() + " Star is now in your star book."));
    }

    private static Optional<StarDefinition> match(ProfileService service, List<ItemStack> grid) {
        var cells = grid.stream().map(StarCrafting::cell).toList();
        return service.starRules().matchRecipe(cells).map(service.starRules()::star);
    }

    /** What a grid cell holds, as the recipe reads it. Only an unmodified item counts as a plain one: gear and mod items are never eaten. */
    private static String cell(ItemStack stack) {
        if (stack.isEmpty()) return "";
        var currency = WalletItems.parse(stack);
        if (currency.isPresent())
            return currency.get().material() == MaterialId.STAR_CORE && currency.get().batch() != null ? StarRules.CORE_CELL : "#other";
        return stack.getComponentsPatch().isEmpty() ? BuiltInRegistries.ITEM.getKey(stack.getItem()).toString() : "#other";
    }

    /** The stand-in shown in the result slot; {@code definition} is null for a star the player has not found. */
    private static ItemStack preview(StarDefinition definition, int cores) {
        var stack = new ItemStack(Items.NETHER_STAR);
        var tag = new CompoundTag();
        tag.putBoolean(PREVIEW_KEY, true);          // a marker only: item data reaches the client
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        var plain = Style.EMPTY.withItalic(false);
        var name = definition == null ? Component.literal("Unknown Star").withStyle(plain.withColor(net.minecraft.ChatFormatting.GRAY))
                : Component.literal(definition.name() + " Star").withStyle(plain.withColor(TextColor.fromRgb(StarItems.familyColor(definition.family()))));
        stack.set(DataComponents.CUSTOM_NAME, name);
        stack.set(DataComponents.LORE, new ItemLore(List.of(
                Component.literal(definition == null ? "Not in your star book yet." : definition.phrase())
                        .withStyle(plain.withColor(net.minecraft.ChatFormatting.WHITE)),
                Component.literal("Click to craft. Uses " + cores + " Star Cores.").withStyle(plain.withColor(net.minecraft.ChatFormatting.YELLOW)))));
        return stack;
    }
}
