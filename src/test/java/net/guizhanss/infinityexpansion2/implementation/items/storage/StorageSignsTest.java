package net.guizhanss.infinityexpansion2.implementation.items.storage;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.Arrays;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.type.HangingSign;
import org.bukkit.block.data.type.WallHangingSign;
import org.bukkit.block.data.type.WallSign;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;

class StorageSignsTest {
    @BeforeEach void start() { MockBukkit.mock(); }
    @AfterEach void stop() { MockBukkit.unmock(); }

    @Test void onlyTheActualSupportOwnsEachWallSign() {
        WallSign wall = mock(WallSign.class);
        for (var facing : List.of(BlockFace.NORTH, BlockFace.SOUTH, BlockFace.WEST, BlockFace.EAST)) {
            when(wall.getFacing()).thenReturn(facing);
            for (var direction : List.of(BlockFace.NORTH, BlockFace.SOUTH, BlockFace.WEST, BlockFace.EAST)) {
                assertEquals(facing == direction, StorageSigns.supportedBy(direction, wall));
            }
            assertFalse(StorageSigns.supportedBy(BlockFace.UP, wall));
        }
    }

    @Test void standingAndHangingSupportsAreDistinct() {
        var standing = mock(org.bukkit.block.data.type.Sign.class);
        var hanging = mock(HangingSign.class);
        var crossbar = mock(WallHangingSign.class);
        when(crossbar.getFacing()).thenReturn(BlockFace.NORTH);
        assertTrue(StorageSigns.supportedBy(BlockFace.UP, standing));
        assertFalse(StorageSigns.supportedBy(BlockFace.DOWN, standing));
        assertTrue(StorageSigns.supportedBy(BlockFace.DOWN, hanging));
        assertFalse(StorageSigns.supportedBy(BlockFace.UP, hanging));
        assertTrue(StorageSigns.supportedBy(BlockFace.EAST, crossbar));
        assertFalse(StorageSigns.supportedBy(BlockFace.NORTH, crossbar));
    }

    @Test void earlierOutputDoesNotReplaceTheFirstNewItem() {
        var stale = new ItemStack(Material.DIRT);
        var cache = new StorageCache(stale, 0, 1024, false);
        var ready = new ItemStack(Material.DIAMOND);
        assertArrayEquals(new String[]{"Diamond", "", "Total", "1"}, StorageSigns.lines(cache, ready, false));
        assertArrayEquals(new String[]{"Empty", "", "Total", "0"}, StorageSigns.lines(cache, null, false));
        assertEquals(0, cache.getAmount());
        assertSame(stale, cache.getItemStack());
        assertEquals(1, ready.getAmount());
    }

    @Test void matchingAndForeignStacksNeverMix() {
        var cache = new StorageCache(new ItemStack(Material.STONE), 1600000000, 1600000000, true);
        var stack = new ItemStack(Material.STONE, 64);
        assertEquals("1,600,000,064", StorageSigns.lines(cache, stack, false)[3]);
        assertEquals("1600000064", StorageSigns.lines(cache, stack, true)[3]);
        assertArrayEquals(new String[]{"Stone", "", "Other +3", "1,600,000,000"},
            StorageSigns.lines(cache, new ItemStack(Material.DIRT, 3), false));
        assertEquals(1600000000, cache.getAmount());
        assertTrue(cache.getVoidExcess());
    }

    @Test void tierTenTotalsFitBothSignWidthsWithoutRounding() {
        var cache = new StorageCache(new ItemStack(Material.STONE), 137_438_953_472L, 137_438_953_472L, false);
        var ready = new ItemStack(Material.STONE, 64);
        assertEquals("137,438,953,536", StorageSigns.lines(cache, ready, false)[3]);
        assertArrayEquals(new String[]{"Stone", "", "Total", "8589934592"},
            StorageSigns.lines(new StorageCache(ready, 8_589_934_592L, 8_589_934_592L, false), null, true));
        assertArrayEquals(new String[]{"Stone", "Total", "137,438,", "953,536"},
            StorageSigns.lines(cache, ready, true));
    }

    @Test void unavailableRecordsNeverClaimAnEmptyBalance() {
        assertEquals("Check", StorageSigns.lines(new StorageCache(null, 7, 10, false), null, false)[0]);
        assertEquals("Check", StorageSigns.lines(
            new StorageCache(new ItemStack(Material.DIAMOND), 11, 10, false), null, false)[0]);
    }

    @Test void customNamesRemainPlainAndTheOriginalItemIsUnchanged() {
        var stack = new ItemStack(Material.DIAMOND, 3);
        stack.editMeta(m -> m.displayName(Component.text("My\nGem").clickEvent(ClickEvent.suggestCommand("/help"))));
        var copy = stack.clone();
        var cache = new StorageCache(null, 0, 1024, false);
        assertEquals("MyGem", StorageSigns.lines(cache, stack, false)[0]);
        assertEquals(copy, stack);
    }

    @Test void onlyBlankExplicitOrUnmodifiedOwnedFrontsMayBeWritten() {
        var empty = Component.empty();
        assertTrue(StorageSigns.writable(List.of(empty, empty, empty, empty), null));
        assertTrue(StorageSigns.writable(List.of(Component.text("[IE2]"), empty, empty, empty), null));
        String previous = "Stone\n\nTotal\n64";
        var original = Arrays.stream(previous.split("\n")).map(line -> (Component) Component.text(line)).toList();
        assertFalse(StorageSigns.writable(original, null));
        assertTrue(StorageSigns.writable(original, previous));
        assertFalse(StorageSigns.writable(List.of(Component.text("Shop"), empty, empty, empty), previous));
        assertFalse(StorageSigns.writable(List.of(Component.text("Stone").clickEvent(ClickEvent.suggestCommand("/help")),
            empty, Component.text("Total"), Component.text("64")), previous));
    }

    @Test void longLabelsWrapWithoutSplittingUnicodeSurrogates() {
        assertArrayEquals(new String[]{"Compressed", "Cobblestone"}, StorageSigns.wrap("Compressed Cobblestone", 14));
        assertArrayEquals(new String[]{"abc😀", "XYZ…"}, StorageSigns.wrap("abc😀XYZabcd", 4));
    }
}
