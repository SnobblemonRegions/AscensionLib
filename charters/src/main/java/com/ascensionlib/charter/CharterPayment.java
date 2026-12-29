package com.ascensionlib.charter;

import com.ascensionlib.wallet.WalletItems;
import com.cobbleascend.domain.v1.CharterCost;
import com.cobbleascend.domain.v1.MaterialId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * The voucher stacks one paid change to a Charter would take from a player. The store burns the batches first; {@link #take} shrinks the stacks
 * only after that has committed, and on the same server tick, so nothing else can spend them in between.
 */
public record CharterPayment(Map<UUID, Long> batches, List<ItemStack> stacks, List<Integer> units) {
    /** The stacks that would pay, or null when the player does not carry enough. */
    public static CharterPayment find(ServerPlayer player, CharterCost cost) {
        var material = MaterialId.fromId(cost.item());
        var stacks = new ArrayList<ItemStack>();
        var batches = new LinkedHashMap<UUID, Long>();
        var units = new ArrayList<Integer>();
        int needed = cost.count();
        for (var stack : player.getInventory().items) {
            if (needed == 0) break;
            var parsed = WalletItems.parse(stack);
            if (parsed.isEmpty() || parsed.get().batch() == null || parsed.get().material() != material) continue;
            int take = Math.min(needed, stack.getCount());
            stacks.add(stack);
            units.add(take);
            batches.merge(parsed.get().batch(), (long) take, Long::sum);
            needed -= take;
        }
        return needed > 0 ? null : new CharterPayment(batches, stacks, units);
    }

    /** How many of a material the player carries as vouchers. */
    public static int carried(ServerPlayer player, MaterialId material) {
        int count = 0;
        for (var stack : player.getInventory().items) {
            var parsed = WalletItems.parse(stack);
            if (parsed.isPresent() && parsed.get().batch() != null && parsed.get().material() == material) count += stack.getCount();
        }
        return count;
    }

    public void take(ServerPlayer player) {
        for (int i = 0; i < stacks.size(); i++) stacks.get(i).shrink(units.get(i));
        player.getInventory().setChanged();
    }
}
