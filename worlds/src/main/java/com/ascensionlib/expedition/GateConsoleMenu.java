package com.ascensionlib.expedition;

import com.ascensionlib.expedition.Expeditions.Site;
import com.cobbleascend.domain.v1.MeridianGate;
import com.cobbleascend.domain.v1.MeridianGate.Symbol;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;

/**
 * The gate console: an ordinary chest window with four dials and a lever. A click on a dial shows its next symbol, the lever tries the setting. Nothing in it
 * can be taken, and nothing put in: every click is answered here and the window drawn again. The dials are this player's own and stay as they left them.
 */
final class GateConsoleMenu extends AbstractContainerMenu {
    private static final int SIZE = 27, LEVER = 22, HELP = 4;
    private static final int[] DIALS = {10, 12, 14, 16};

    private final SimpleContainer window = new SimpleContainer(SIZE);
    private final ServerPlayer player;
    private final ServerLevel level;
    private final BlockPos pos;
    private final Site site;
    private final ExpeditionRecords.Visit visit;
    private String result = "";

    static void open(ServerPlayer player, ServerLevel level, BlockPos pos, Site site, ExpeditionRecords.Visit visit) {
        player.openMenu(new SimpleMenuProvider((id, inventory, viewer) -> new GateConsoleMenu(id, inventory, player, level, pos, site, visit), Component.literal("Gate Console")));
    }

    private GateConsoleMenu(int id, Inventory inventory, ServerPlayer player, ServerLevel level, BlockPos pos, Site site, ExpeditionRecords.Visit visit) {
        super(MenuType.GENERIC_9x3, id);
        this.player = player;
        this.level = level;
        this.pos = pos;
        this.site = site;
        this.visit = visit;
        for (int slot = 0; slot < SIZE; slot++) addSlot(new Slot(window, slot, 8 + slot % 9 * 18, 18 + slot / 9 * 18));
        for (int slot = 0; slot < 27; slot++) addSlot(new Slot(inventory, slot + 9, 8 + slot % 9 * 18, 85 + slot / 9 * 18));
        for (int slot = 0; slot < 9; slot++) addSlot(new Slot(inventory, slot, 8 + slot * 18, 143));
        draw();
    }

    /** How this player left the dials; one that was never touched, or cannot be read, shows the first symbol. */
    static List<Symbol> dials(ExpeditionRecords.Visit visit) {
        var out = new ArrayList<Symbol>();
        for (int i = 0; i < MeridianGate.DIALS; i++) {
            var symbol = Symbol.POKE;
            try {
                if (i < visit.dials.size()) symbol = Symbol.valueOf(visit.dials.get(i));
            } catch (IllegalArgumentException unknown) {
                // back to the first symbol
            }
            out.add(symbol);
        }
        return out;
    }

    private void draw() {
        var found = visit.progress.of(MeridianGate.SYMBOLS);
        var code = MeridianGate.code(site.key(), player.getUUID());
        for (int slot = 0; slot < SIZE; slot++) window.setItem(slot, item(Items.BLACK_STAINED_GLASS_PANE, " "));
        var known = new ArrayList<String>();
        known.add("Set each dial to its symbol, then pull the lever.");
        for (int i = 0; i < DIALS.length; i++) known.add("Dial " + (i + 1) + ": " + (found.contains(String.valueOf(i + 1)) ? code.get(i).title() : "not found yet"));
        window.setItem(HELP, item(Items.WRITTEN_BOOK, "Survey notes", known.toArray(String[]::new)));
        for (int i = 0; i < DIALS.length; i++) {
            var symbol = dials(visit).get(i);
            window.setItem(DIALS[i], item(ball(symbol), "Dial " + (i + 1) + ": " + symbol.title(), "Click for the next symbol"));
        }
        window.setItem(LEVER, result.isEmpty() ? item(Items.LEVER, "Set the gate") : item(Items.LEVER, "Set the gate", result));
    }

    private static Item ball(Symbol symbol) {
        var item = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("cobblemon", symbol.item()));
        return item == Items.AIR ? Items.SNOWBALL : item;
    }

    private static ItemStack item(Item item, String name, String... lore) {
        var stack = new ItemStack(item);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(name).withStyle(style -> style.withItalic(false).withColor(ChatFormatting.WHITE)));
        List<Component> lines = new ArrayList<>();
        for (var line : lore) lines.add(Component.literal(line).withStyle(style -> style.withItalic(false).withColor(ChatFormatting.GRAY)));
        if (!lines.isEmpty()) stack.set(DataComponents.LORE, new ItemLore(lines));
        return stack;
    }

    @Override
    public void clicked(int slot, int button, ClickType type, Player who) {
        if (type == ClickType.PICKUP || type == ClickType.QUICK_MOVE) {
            for (int i = 0; i < DIALS.length; i++) {
                if (slot != DIALS[i]) continue;
                var dials = dials(visit);
                dials.set(i, dials.get(i).next());
                visit.dials = new ArrayList<>(dials.stream().map(Enum::name).toList());
                ExpeditionRecords.get(player.server).setDirty();
                result = "";
                ExpeditionRuntime.sound(player, SoundEvents.UI_BUTTON_CLICK.value(), 0.4f, 1.4f);
            }
            if (slot == LEVER && pull()) return;
        }
        draw();
        sendAllDataToRemote();      // the client has already moved the stack on its own screen: put it right
    }

    private boolean pull() {
        int right = MeridianGate.right(MeridianGate.code(site.key(), player.getUUID()), dials(visit));
        if (right < MeridianGate.DIALS) {
            result = right + " of " + MeridianGate.DIALS + " dials are right";
            ExpeditionRuntime.sound(player, SoundEvents.NOTE_BLOCK_BASS.value(), 0.8f, 0.7f);
            return false;
        }
        player.closeContainer();
        if (ExpeditionRuntime.report(player, site, MeridianGate.LOCK, MeridianGate.DONE)) level.playSound(null, pos, SoundEvents.END_PORTAL_SPAWN, net.minecraft.sounds.SoundSource.BLOCKS, 0.5f, 1.2f);
        return true;
    }

    @Override public ItemStack quickMoveStack(Player who, int index) { return ItemStack.EMPTY; }

    @Override
    public boolean stillValid(Player who) {
        return who.level() == level && who.canInteractWithBlock(pos, 4.0) && Expeditions.thingOf(level.getBlockEntity(pos)).isPresent();
    }
}
