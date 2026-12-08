package net.guizhanss.infinityexpansion2.implementation.items.storage;

import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

/** Verified writes of the existing protected template slot, without any GUI/viewer requirement. */
public final class StorageTemplatePersistence {
    private StorageTemplatePersistence() {
    }

    public static ItemStack snapshot(ItemStack original) {
        Objects.requireNonNull(original, "Storage template");
        ItemStack detached = original.clone();
        if (detached == original || detached.getAmount() != original.getAmount()
            || !original.isSimilar(detached)) {
            throw new IllegalStateException("Storage template could not be copied without changing its identity");
        }
        return detached;
    }

    /**
     * Empty storage icons use a randomly generated display-marker byte on
     * each plugin boot. Keep the actual persisted icon if and only if the
     * complete one-item barrier matches the current empty icon apart from that
     * byte. This is a read-only comparison, not a storage identity grant.
     */
    public static boolean sameEmptyDisplay(ItemStack saved, ItemStack current, NamespacedKey marker) {
        if (saved == null || current == null || saved.getType() != Material.BARRIER
            || current.getType() != Material.BARRIER || saved.getAmount() != 1 || current.getAmount() != 1
            || !saved.hasItemMeta() || !current.hasItemMeta()) {
            return false;
        }
        var savedMeta = saved.getItemMeta();
        var currentMeta = current.getItemMeta();
        if (!savedMeta.getPersistentDataContainer().has(marker, PersistentDataType.BYTE)
            || !currentMeta.getPersistentDataContainer().has(marker, PersistentDataType.BYTE)) {
            return false;
        }
        if (saved.equals(current)) return true;
        // Do not mutate either original stack or drop any other metadata.
        var left = snapshot(saved);
        var right = snapshot(current);
        var leftMeta = left.getItemMeta();
        var rightMeta = right.getItemMeta();
        leftMeta.getPersistentDataContainer().remove(marker);
        rightMeta.getPersistentDataContainer().remove(marker);
        return left.setItemMeta(leftMeta) && right.setItemMeta(rightMeta) && left.equals(right);
    }

    /**
     * Write a display-encoded, one-item template and prove the real slot retains it.
     * The callbacks must refer to the same authoritative slot. No stack or menu is
     * retained after the call; repeated identical templates avoid writes and dirty marks.
     */
    public static boolean update(
        ItemStack encoded, Supplier<ItemStack> reader, Consumer<ItemStack> writer, Runnable markDirty) {
        if (encoded == null || encoded.getType().isAir() || encoded.getAmount() != 1) {
            throw new IllegalStateException("Expected exactly one display-encoded template item");
        }
        ItemStack expected = snapshot(encoded);
        if (matches(expected, reader.get())) {
            return false;
        }
        // A foreign setter must never be able to mutate the verification snapshot.
        writer.accept(snapshot(expected));
        verify(expected, reader.get());
        markDirty.run();
        verify(expected, reader.get());
        return true;
    }

    /**
     * Repair only the private persisted template slot, leaving the separately
     * stored balance and Void Excess setting completely untouched. The caller
     * must verify that both templates represent the same registered Slimefun ID
     * and functional metadata before invoking this method.
     *
     * A callback may write and then throw. A failed upgrade therefore attempts
     * an idempotent restore of the original protected slot and propagates any
     * failure. An abrupt process stop can leave either template; both must be
     * semantically equivalent, and neither path modifies the item ledger.
     */
    public static boolean updateCosmeticWithRollback(
        ItemStack encodedOriginal, ItemStack encodedCanonical,
        Supplier<ItemStack> reader, Consumer<ItemStack> writer, Runnable markDirty) {
        ItemStack previous = snapshot(encodedOriginal);
        ItemStack next = snapshot(encodedCanonical);
        if (previous.getAmount() != 1 || next.getAmount() != 1) {
            throw new IllegalStateException("Cosmetic repair requires one-item private display templates");
        }
        // The protected slot is authoritative, not a disposable GUI icon.
        // Never overwrite a foreign persisted template, including on rollback.
        // An interrupted prior attempt may already have installed the canonical item.
        ItemStack actual = reader.get();
        if (!matches(previous, actual) && !matches(next, actual)) {
            throw new IllegalStateException("Cosmetic repair found an unexpected stored template identity");
        }
        try {
            return update(next, reader, candidate -> {
                // Recheck immediately before the physical write: the initial
                // identity check alone cannot protect against a changed slot
                // observed by update() after its own read.
                ItemStack beforeWrite = reader.get();
                if (!matches(previous, beforeWrite) && !matches(next, beforeWrite)) {
                    throw new IllegalStateException(
                        "Cosmetic repair refused a changed stored template identity");
                }
                writer.accept(candidate);
            }, markDirty);
        } catch (RuntimeException failure) {
            try {
                // A failed writer can leave the slot owned by another operation.
                // Roll back only our canonical template; never overwrite a
                // concurrently installed foreign identity.
                ItemStack afterFailure = reader.get();
                if (!matches(previous, afterFailure) && !matches(next, afterFailure)) {
                    throw new IllegalStateException(
                        "Cosmetic rollback refused an unexpected stored template identity");
                }
                if (matches(next, afterFailure)) {
                    update(previous, reader, candidate -> {
                        // update() reads before calling the writer; a foreign
                        // template can replace the slot in that interval.
                        // Recheck at the rollback write boundary as well.
                        ItemStack beforeRestore = reader.get();
                        if (!matches(previous, beforeRestore) && !matches(next, beforeRestore)) {
                            throw new IllegalStateException(
                                "Cosmetic rollback refused a changed stored template identity");
                        }
                        writer.accept(candidate);
                    }, markDirty);
                }
            } catch (RuntimeException rollbackFailure) {
                failure.addSuppressed(rollbackFailure);
            }
            throw failure;
        }
    }

    private static boolean matches(ItemStack expected, ItemStack actual) {
        return actual != null && actual.getAmount() == 1 && expected.isSimilar(actual);
    }

    private static void verify(ItemStack expected, ItemStack actual) {
        if (!matches(expected, actual)) {
            throw new IllegalStateException("Storage template slot did not retain its exact item identity");
        }
    }
}
