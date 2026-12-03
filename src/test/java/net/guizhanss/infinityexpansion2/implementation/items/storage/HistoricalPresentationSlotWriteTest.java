package net.guizhanss.infinityexpansion2.implementation.items.storage;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Proxy;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;

class HistoricalPresentationSlotWriteTest {
    @BeforeEach void setup() { MockBukkit.mock(); }
    @AfterEach void teardown() { MockBukkit.unmock(); }

    private ItemStack item(String name, long balance) {
        ItemStack stack = new ItemStack(Material.BARREL, 3);
        stack.editMeta(meta -> {
            meta.displayName(Component.text(name));
            meta.getPersistentDataContainer().set(new NamespacedKey("ie2-test", "ledger"), PersistentDataType.LONG, balance);
        });
        return stack;
    }

    private static final class Slots {
        final ItemStack[] items = new ItemStack[9];
        int selected = 2, writes;
        ItemStack replacement;
        boolean failAfterWrite, ignoreWrite, failReadAfterWrite;
        final PlayerInventory inventory = (PlayerInventory) Proxy.newProxyInstance(
                PlayerInventory.class.getClassLoader(), new Class<?>[] {PlayerInventory.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getHeldItemSlot" -> selected;
                    case "getItem" -> {
                        if (failReadAfterWrite && writes > 0) throw new IllegalStateException("read refused");
                        yield items[(Integer) args[0]];
                    }
                    case "setItem" -> {
                        int slot = (Integer) args[0];
                        writes++;
                        if (!ignoreWrite) items[slot] = ((ItemStack) args[1]).clone();
                        if (writes == 1 && replacement != null) items[slot] = replacement.clone();
                        if (writes == 1 && failAfterWrite) throw new IllegalStateException("injected failure");
                        yield null;
                    }
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    @Test void changedSelectionAndLedgerAreRefusedWithoutWrites() {
        Slots s = new Slots();
        ItemStack old = item("old", 731), next = item("new", 731), foreign = item("old", 732);
        s.items[2] = old.clone();
        s.items[5] = foreign.clone();
        s.selected = 5;
        assertEquals(HistoricalPresentationSlotWrite.Status.REFUSED,
            HistoricalPresentationSlotWrite.replace(s.inventory, 2, old, next).status());
        s.selected = 2;
        s.items[2] = foreign.clone();
        assertEquals(HistoricalPresentationSlotWrite.Status.REFUSED,
            HistoricalPresentationSlotWrite.replace(s.inventory, 2, old, next).status());
        assertEquals(0, s.writes);
        assertArrayEquals(foreign.serializeAsBytes(), s.items[2].serializeAsBytes());
        assertArrayEquals(foreign.serializeAsBytes(), s.items[5].serializeAsBytes());
    }

    @Test void failedReadbackPreservesForeignReplacement() {
        Slots s = new Slots();
        ItemStack old = item("old", 731), next = item("new", 731);
        s.items[2] = old.clone();
        s.replacement = item("foreign", 991);
        assertEquals(HistoricalPresentationSlotWrite.Status.UNCERTAIN,
            HistoricalPresentationSlotWrite.replace(s.inventory, 2, old, next).status());
        assertEquals(1, s.writes);
        assertArrayEquals(s.replacement.serializeAsBytes(), s.items[2].serializeAsBytes());
    }

    @Test void afterImageExceptionRestoresOnlyOwnCandidate() {
        Slots s = new Slots();
        ItemStack old = item("old", 731), next = item("new", 731);
        s.items[2] = old.clone();
        s.failAfterWrite = true;
        assertEquals(HistoricalPresentationSlotWrite.Status.ORIGINAL_RETAINED,
            HistoricalPresentationSlotWrite.replace(s.inventory, 2, old, next).status());
        assertEquals(2, s.writes);
        assertArrayEquals(old.serializeAsBytes(), s.items[2].serializeAsBytes());
    }

    @Test void unreadableAfterImageNeverTriggersSecondWrite() {
        Slots s = new Slots();
        ItemStack old = item("old", 731), next = item("new", 731);
        s.items[2] = old.clone();
        s.failReadAfterWrite = true;
        assertEquals(HistoricalPresentationSlotWrite.Status.UNCERTAIN,
            HistoricalPresentationSlotWrite.replace(s.inventory, 2, old, next).status());
        assertEquals(1, s.writes);
    }

    @Test void ignoredWriteDoesNotTriggerUnnecessaryRecovery() {
        Slots s = new Slots();
        ItemStack old = item("old", 731), next = item("new", 731);
        s.items[2] = old.clone();
        s.ignoreWrite = true;
        assertEquals(HistoricalPresentationSlotWrite.Status.ORIGINAL_RETAINED,
            HistoricalPresentationSlotWrite.replace(s.inventory, 2, old, next).status());
        assertEquals(1, s.writes);
        assertArrayEquals(old.serializeAsBytes(), s.items[2].serializeAsBytes());
    }

    @Test void successAndReversePreserveOtherSlotAndBytes() {
        Slots s = new Slots();
        ItemStack old = item("old", 731), next = item("new", 731), foreign = item("foreign", 991);
        s.items[2] = old.clone();
        s.items[5] = foreign.clone();
        assertEquals(HistoricalPresentationSlotWrite.Status.APPLIED,
            HistoricalPresentationSlotWrite.replace(s.inventory, 2, old, next).status());
        assertArrayEquals(next.serializeAsBytes(), s.items[2].serializeAsBytes());
        assertEquals(HistoricalPresentationSlotWrite.Status.APPLIED,
            HistoricalPresentationSlotWrite.replace(s.inventory, 2, next, old).status());
        assertArrayEquals(old.serializeAsBytes(), s.items[2].serializeAsBytes());
        assertArrayEquals(foreign.serializeAsBytes(), s.items[5].serializeAsBytes());
    }
}
