package com.ascensionlib.atlas;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.cobblemon.mod.common.item.MoomooMilk;
import com.cobblemon.mod.common.item.PokeBallItem;
import com.cobblemon.mod.common.item.RevivalHerbItem;
import com.cobblemon.mod.common.item.battle.DireHitItem;
import com.cobblemon.mod.common.item.battle.GuardSpecItem;
import com.cobblemon.mod.common.item.battle.XStatItem;
import com.cobblemon.mod.common.item.berry.HealingBerryItem;
import com.cobblemon.mod.common.item.berry.PPRestoringBerryItem;
import com.cobblemon.mod.common.item.berry.PortionHealingBerryItem;
import com.cobblemon.mod.common.item.berry.StatusCuringBerryItem;
import com.cobblemon.mod.common.item.interactive.BerryJuiceItem;
import com.cobblemon.mod.common.item.interactive.ElixirItem;
import com.cobblemon.mod.common.item.interactive.EnergyRootItem;
import com.cobblemon.mod.common.item.interactive.EtherItem;
import com.cobblemon.mod.common.item.interactive.HealPowderItem;
import com.cobblemon.mod.common.item.interactive.PotionItem;
import com.cobblemon.mod.common.item.interactive.RemedyItem;
import com.cobblemon.mod.common.item.interactive.ReviveItem;
import com.cobblemon.mod.common.item.interactive.StatusCureItem;
import java.util.List;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import org.junit.jupiter.api.Test;

/** What a player may not use from the bag in a legendary's fight. */
class LegendItemsTest {
    @Test
    void everyHealingItemOfCobblemonIsBarred() {
        for (var item : List.of(PotionItem.class, ReviveItem.class, RevivalHerbItem.class, StatusCureItem.class, EtherItem.class, ElixirItem.class,
                RemedyItem.class, HealPowderItem.class, EnergyRootItem.class, BerryJuiceItem.class, MoomooMilk.class, HealingBerryItem.class,
                PortionHealingBerryItem.class, StatusCuringBerryItem.class, PPRestoringBerryItem.class))
            assertTrue(LegendRuns.restores(item), item.getSimpleName());
    }

    @Test
    void ballsAndBattleItemsAreNot() {
        for (var item : List.of(PokeBallItem.class, XStatItem.class, DireHitItem.class, GuardSpecItem.class, Item.class, BlockItem.class))
            assertFalse(LegendRuns.restores(item), item.getSimpleName());
    }
}
