package net.guizhanss.infinityexpansion2.implementation.items.storage;

import java.util.Arrays;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

/** Explicit repair only, on the player's owning thread, after durable backup. */
public final class HistoricalPresentationSlotWrite {
    private HistoricalPresentationSlotWrite() {}

    public enum Status { APPLIED, REFUSED, ORIGINAL_RETAINED, UNCERTAIN }
    public record Outcome(Status status, RuntimeException failure) {}

    private static boolean matches(ItemStack actual, ItemStack expected) {
        return actual != null && expected != null && expected.equals(actual)
                && Arrays.equals(expected.serializeAsBytes(), actual.serializeAsBytes());
    }

    public static boolean matchesSelected(PlayerInventory inventory, int slot, ItemStack expected) {
        try {
            return slot >= 0 && slot <= 8 && inventory.getHeldItemSlot() == slot
                    && matches(inventory.getItem(slot), expected) && inventory.getHeldItemSlot() == slot;
        } catch (RuntimeException unreadable) {
            return false;
        }
    }

    public static Outcome replace(PlayerInventory inventory, int slot, ItemStack expected, ItemStack proposed) {
        if (!matchesSelected(inventory, slot, expected) || proposed == null) {
            return new Outcome(Status.REFUSED, null);
        }
        try {
            inventory.setItem(slot, proposed.clone());
            if (matches(inventory.getItem(slot), proposed)) {
                return new Outcome(Status.APPLIED, null);
            }
            throw new IllegalStateException("Held item write did not preserve the expected candidate");
        } catch (RuntimeException failure) {
            // Never restore over a foreign or unreadable slot. Only undo our exact after-image.
            try {
                ItemStack live = inventory.getItem(slot);
                if (matches(live, expected)) {
                    return new Outcome(Status.ORIGINAL_RETAINED, failure);
                }
                if (matches(live, proposed)) {
                    inventory.setItem(slot, expected.clone());
                    if (matches(inventory.getItem(slot), expected)) {
                        return new Outcome(Status.ORIGINAL_RETAINED, failure);
                    }
                }
            } catch (RuntimeException recoveryFailure) {
                if (recoveryFailure != failure) failure.addSuppressed(recoveryFailure);
            }
            return new Outcome(Status.UNCERTAIN, failure);
        }
    }
}
