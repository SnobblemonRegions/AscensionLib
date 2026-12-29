package com.ascensionlib.research;

import static org.junit.jupiter.api.Assertions.*;

import com.ascensionlib.dex.DexItem;
import com.ascensionlib.wallet.WalletItems;
import com.cobbleascend.domain.v1.CurrencyItems;
import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class ResearchJournalTest {
    @BeforeAll static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test void theJournalIsANamedBookWithOurTagAndModel() {
        var journal = ResearchJournal.create();
        assertTrue(ResearchJournal.isJournal(journal));
        assertEquals(Items.KNOWLEDGE_BOOK, journal.getItem());
        assertEquals("Research Journal", journal.get(DataComponents.CUSTOM_NAME).getString());
        assertEquals(CurrencyItems.journal().model(), journal.get(DataComponents.CUSTOM_MODEL_DATA).value());
        assertEquals(1, journal.get(DataComponents.MAX_STACK_SIZE));
    }

    @Test void theJournalAndTheDexNeverPassForEachOtherOrForCurrency() {
        assertFalse(DexItem.isDex(ResearchJournal.create()));
        assertFalse(ResearchJournal.isJournal(DexItem.create()));
        assertFalse(ResearchJournal.isJournal(new ItemStack(Items.KNOWLEDGE_BOOK)));
        assertTrue(WalletItems.parse(ResearchJournal.create()).isEmpty());
        assertNotEquals(CurrencyItems.dex().model(), CurrencyItems.journal().model());
        for (var spec : CurrencyItems.all().values()) {
            assertNotEquals(CurrencyItems.journal().model(), spec.model());
            assertNotEquals(CurrencyItems.journal().model(), spec.model() + CurrencyItems.VOUCHER_MODEL_OFFSET);
        }
    }
}
