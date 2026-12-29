package com.ascensionlib.wallet;

import com.cobbleascend.domain.v1.CharterRules;
import com.cobbleascend.domain.v1.CraftException;
import com.cobbleascend.domain.v1.CurrencyItems;
import com.cobbleascend.domain.v1.MaterialId;
import com.cobbleascend.store.ProgressionStore;
import com.cobbleascend.store.StoreException;
import com.cobbleascend.store.Voucher;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The steps that turn waiting voucher batches into items, in an order that survives a stop of the server at any point: first the items go into the
 * inventory, then the player is saved with them, and only then the store records them as delivered. Stopped before the save, neither happened and all
 * comes again. Stopped after it, the items are found in the inventory at the next login and are not given twice. If a player has moved them
 * elsewhere in between, the second stack is worth nothing: a batch never pays more than it has outstanding. No Minecraft in here.
 */
final class Delivery {
    private Delivery() {}

    /** The player's inventory, and the way to write it to the disk. */
    interface Bag {
        int freeSlots();
        /** Whether any voucher of this material is carried, of whatever batch. */
        boolean carries(MaterialId material);
        /** How many units of this batch are carried. */
        long carried(UUID batch);
        /** How many more units of this batch fit. */
        long room(MaterialId material, UUID batch);
        void give(MaterialId material, int units, UUID batch);
        /** Throws when nothing was written: then nothing may be recorded either. */
        void save();
    }

    /** One batch that reached the player: {@code items} as items of batch {@code into}, {@code deposited} into the wallet. */
    record Given(Voucher voucher, long items, long deposited, UUID into) {}

    record Done(List<Given> given, List<String> problems) {}

    /**
     * Hands over what waits for this player.
     *
     * @param unconfirmed batches whose items were given while the store could not record it; kept by the caller for as long as the server runs
     */
    static Done run(ProgressionStore store, UUID player, Bag bag, Set<UUID> unconfirmed) {
        var waiting = store.undeliveredVouchers(player);
        if (waiting.isEmpty()) return new Done(List.of(), List.of());
        return store.together(() -> {
            var problems = new ArrayList<String>();
            var given = new ArrayList<Given>();
            var joined = new EnumMap<MaterialId, UUID>(MaterialId.class);         // the batch this delivery's items of a material carry
            var expected = new HashMap<UUID, Long>();                            // the units of such a batch that are already the player's
            for (var voucher : waiting) {
                var material = voucher.material();
                long outstanding = voucher.outstanding();
                if (CharterRules.ITEMS_ONLY.contains(material)) {
                    // Items only: nothing may go to the wallet, so the batch waits until all of it fits. It joins the player's earlier batch, to stack.
                    var into = joined.containsKey(material) ? joined.get(material) : store.stackingBatch(voucher.batchId());
                    long before = expected.computeIfAbsent(into, id -> id.equals(voucher.batchId()) ? 0L : store.voucher(id).orElseThrow().outstanding());
                    if (!unconfirmed.contains(voucher.batchId()) && bag.carried(into) < before + outstanding) {
                        if (outstanding > bag.room(material, into)) continue;
                        bag.give(material, (int) outstanding, into);
                    }
                    joined.put(material, into);
                    expected.put(into, before + outstanding);
                    given.add(new Given(voucher, outstanding, 0, into));
                    continue;
                }
                // given before but not on record: a stack at least, and all of a withdrawal that is still carried
                long held = Math.max(bag.carried(voucher.batchId()), unconfirmed.contains(voucher.batchId()) ? Math.min(outstanding, CurrencyItems.STACK) : 0);
                // No free slot means the stack would drop at the player's feet (lost in a tower), so all of it goes to the wallet.
                long items = held > 0 ? Math.min(outstanding, held)
                        : bag.carries(material) || bag.freeSlots() == 0 ? 0 : Math.min(outstanding, CurrencyItems.STACK);
                long rest = outstanding - items, got = 0;
                if (rest > 0) {
                    try {
                        // with what is outstanding in it: after a stop the split between items and wallet may be another one
                        var operation = UUID.nameUUIDFromBytes(("voucher_overflow|" + voucher.batchId() + "|" + outstanding).getBytes(StandardCharsets.UTF_8));
                        got = store.redeemVoucher(operation, player, voucher.batchId(), rest).cost().getOrDefault(material, 0L);
                    } catch (StoreException | CraftException failure) {
                        problems.add("The overflow of voucher batch " + voucher.batchId() + " waits for the next delivery: " + failure.getMessage());
                        continue;
                    }
                }
                if (items > 0 && held == 0) {
                    bag.give(material, (int) items, voucher.batchId());
                }
                given.add(new Given(voucher, items, got, voucher.batchId()));
            }
            for (var each : given) if (each.items() > 0) unconfirmed.add(each.voucher().batchId());
            // also when nothing new was given: the items may be from a try whose save or record did not finish
            if (given.stream().anyMatch(each -> each.items() > 0)) bag.save();
            for (var each : given) {
                if (CharterRules.ITEMS_ONLY.contains(each.voucher().material())) store.stackVoucher(each.voucher().batchId());
                else store.markVoucherDelivered(each.voucher().batchId());
                unconfirmed.remove(each.voucher().batchId());
            }
            return new Done(given, problems);
        });
    }
}
