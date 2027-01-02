package net.guizhanss.infinityexpansion2.implementation.items.storage;

import static org.junit.jupiter.api.Assertions.*;

import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;

class StorageReadoutTest {
    @BeforeEach void start() { MockBukkit.mock(); }
    @AfterEach void stop() { MockBukkit.unmock(); }

    @Test void outputOnlyAfterFirstItemAndAfterReload() {
        for (int n : new int[]{1, 16, 64}) {
            var output = new ItemStack(Material.STONE, n);
            for (ItemStack stale : new ItemStack[]{null, new ItemStack(Material.DIRT)}) {
                var cache = new StorageCache(stale, 0, 1024, false);
                var view = StorageReadout.read(cache, output);
                assertEquals(n, view.total());
                assertEquals(n, view.output());
                assertSame(stale, cache.getItemStack());
                assertEquals(0, cache.getAmount());
                assertEquals(n, output.getAmount());
            }
        }
    }

    @Test void allTiersIncludeOutputExactlyOnceEvenWithFullReserve() {
        for (long limit : new long[]{1024, 6400, 25600, 102400, 409600, 1_600_000_000L,
                2_147_483_648L, 4_294_967_296L, 8_589_934_592L, 137_438_953_472L}) {
            for (int n : new int[]{1, 16, 64}) {
                var item = new ItemStack(Material.STONE);
                var output = new ItemStack(Material.STONE, n);
                var cache = new StorageCache(item, limit - n, limit, false);
                assertEquals(limit, StorageReadout.read(cache, output).total());
                assertEquals(0, cache.increaseAmount(n));
                for (int i = 0; i < 5; i++) {
                    var view = StorageReadout.read(cache, output);
                    assertEquals(limit + n, view.total());
                    assertEquals(limit, view.capacity());
                    assertEquals(limit, cache.getAmountLong());
                    assertSame(item, cache.getItemStack());
                    assertEquals(n, output.getAmount());
                }
                assertEquals(n, cache.increaseAmount(n));
                assertEquals(limit, StorageReadout.read(cache, null).total());
            }
        }
    }

    @Test void depletedOutputIsNeverRememberedOrDoubleCredited() {
        var cache = new StorageCache(new ItemStack(Material.STONE), 1, 1024, false);
        var item = new ItemStack(Material.STONE, 64);
        assertEquals(65, StorageReadout.read(cache, item).total());
        item.setAmount(47);
        assertEquals(48, StorageReadout.read(cache, item).total());
        assertEquals(1, StorageReadout.read(cache, new ItemStack(Material.AIR)).total());
        assertEquals(1, StorageReadout.read(cache, null).total());
    }

    @Test void otherItemsDoNotBecomeStockOfTheReserve() {
        var original = new ItemStack(Material.STONE);
        original.editMeta(m -> {
            m.displayName(Component.text("Private"));
            m.getPersistentDataContainer().set(new NamespacedKey("probe","owner"), PersistentDataType.STRING, "alice");
        });
        var snapshot = original.clone();
        var cache = new StorageCache(original, 3, 1024, true);
        var output = new ItemStack(Material.DIRT, 5);
        var view = StorageReadout.read(cache, output);
        assertEquals(3, view.total());
        assertEquals(5, view.separateOutput());
        assertEquals(0, view.output());
        assertTrue(view.voidExcess());
        assertEquals(snapshot, original);
    }

    @Test void heldUnassignedAndInvalidBalancesNeverGetReseeded() {
        var output = new ItemStack(Material.STONE);
        var cache = new StorageCache(null, 1, 1024, false);
        assertNull(StorageReadout.read(cache, output));
        assertNull(cache.getItemStack());
        assertNull(StorageReadout.read(new StorageCache(output, 1025, 1024, true), output));
        var busy = new StorageCache(output, 42, 1024, false);
        assertTrue(busy.beginInputReceipt());
        try { assertNull(StorageReadout.read(busy, output)); }
        finally { busy.finishInputReceipt(); }
        assertEquals(43, StorageReadout.read(busy, output).total());
    }

    @Test void longTotalsStayExactAndReadable() {
        var cache = new StorageCache(new ItemStack(Material.STONE), Integer.MAX_VALUE, Integer.MAX_VALUE, false);
        var view = StorageReadout.read(cache, new ItemStack(Material.STONE, 64));
        assertEquals("2,147,483,711", StorageReadout.number(view.total()));
        assertEquals("1,600,000,000", StorageReadout.number(1600000000));
        assertEquals("0", StorageReadout.number(0));
    }
}
