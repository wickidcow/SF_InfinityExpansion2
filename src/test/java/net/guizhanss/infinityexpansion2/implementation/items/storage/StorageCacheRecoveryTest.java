package net.guizhanss.infinityexpansion2.implementation.items.storage;

import static org.junit.jupiter.api.Assertions.*;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;

class StorageCacheRecoveryTest {
    private final StorageCacheRecovery recovery = StorageCacheRecovery.INSTANCE;
    private ItemStack diamond;

    @BeforeEach void setup() {
        MockBukkit.mock();
        diamond = new ItemStack(Material.DIAMOND);
    }

    @AfterEach void teardown() { MockBukkit.unmock(); }

    @Test void restartRequiresAnExactInRangeLongBalanceAndMatchingCache() {
        long limit = 137_438_953_472L;
        var full = recovery.restore(Long.toString(limit), "true", null, limit, diamond, null, false);
        assertEquals(limit, full.getAmountLong());
        assertEquals(limit, full.getLimitLong());
        assertSame(full, recovery.restore(Long.toString(limit), "true", null, limit, diamond, full, false));
        for (String damaged : new String[]{"137438953473", "9223372036854775808", "-4294967296"}) {
            assertThrows(IllegalStateException.class,
                () -> recovery.restore(damaged, "true", null, limit, diamond, null, false));
        }
        // Both numbers have the same low 32 bits.
        assertThrows(IllegalStateException.class,
            () -> recovery.restore("0", "true", null, limit, diamond, full, false));
        assertEquals(limit, full.getAmountLong());
    }

    @Test void onlyNewEmptyUnitsMayOmitBothKeys() {
        var fresh = recovery.restore(null, null, null, 1024, null, null, false);
        assertTrue(fresh.isEmpty());
        assertFalse(fresh.hasBlockedTransfer());
        assertThrows(IllegalStateException.class, () -> recovery.restore(null, null, "731", 1024, null, null, false));
        assertThrows(IllegalStateException.class, () -> recovery.restore(null, null, null, 1024, diamond, null, false));
    }

    @Test void invalidCountsAndFlagsNeverDefaultToAvailableStorage() {
        for (String value : new String[]{null, "", "-1", "731x", "2147483648", "1025"}) {
            assertThrows(IllegalStateException.class,
                () -> recovery.restore(value, "true", null, 1024, diamond, null, false));
        }
        for (String flag : new String[]{null, "", "1", "false "}) {
            assertThrows(IllegalStateException.class,
                () -> recovery.restore("731", flag, null, 1024, diamond, null, false));
        }
        assertThrows(IllegalStateException.class, () -> recovery.restore("9", "false", null, 1024, null, null, false));
        diamond.setAmount(3);
        assertThrows(IllegalStateException.class, () -> recovery.restore("9", "true", null, 1024, diamond, null, false));
        assertEquals(3, diamond.getAmount());
    }

    @Test void matchingLiveCacheSurvivesAndConflictingStateIsNeverReassigned() {
        var live = new StorageCache(diamond, 731, 1024, true);
        assertSame(live, recovery.restore("731", "true", null, 1024, diamond.clone(), live, false));
        assertThrows(IllegalStateException.class, () -> recovery.restore("730", "true", null, 1024, diamond, live, false));
        assertThrows(IllegalStateException.class, () -> recovery.restore("731", "false", null, 1024, diamond, live, false));
        assertThrows(IllegalStateException.class, () -> recovery.restore("731", "true", null, 2048, diamond, live, false));
        assertThrows(IllegalStateException.class, () -> recovery.restore("731", "true", null, 1024,
            new ItemStack(Material.EMERALD), live, false));
        assertTrue(live.beginInputReceipt());
        assertThrows(IllegalStateException.class, () -> recovery.restore("731", "true", null, 1024, diamond, live, false));
        assertEquals(731, live.getAmount());
        assertSame(diamond, live.getItemStack());
        assertTrue(live.hasBlockedTransfer());
    }

    @Test void drainedAndFullUnitsKeepExactBalances() {
        var drained = recovery.restore("0", "false", null, 1024, diamond, null, false);
        assertSame(drained, recovery.restore("0", "false", null, 1024, null, drained, false));
        assertEquals(0, drained.getAmount());
        assertFalse(drained.getVoidExcess());
        var full = recovery.restore("1600000000", "true", null, 1600000000, diamond, null, false);
        assertEquals(1600000000, full.getAmount());
        assertTrue(full.getVoidExcess());
        assertFalse(full.hasBlockedTransfer());
    }
}
