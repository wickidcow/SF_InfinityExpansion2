package net.guizhanss.infinityexpansion2.implementation.items.storage;

import io.github.thebusybiscuit.slimefun4.utils.itemstack.ItemStackWrapper;
import org.bukkit.inventory.ItemStack;

/** Cargo supplies a metadata-caching wrapper to the routing query, never to the actual slot write. */
final class StorageCargoInput {
    private StorageCargoInput() {}

    static ItemStack comparison(ItemStack offer) {
        if (!(offer instanceof ItemStackWrapper)) return offer;
        if (offer.getAmount() <= 0 || offer.getType().isAir()) return null;
        // Paper compares native backing stacks. The wrapper only initializes its
        // backing material, and keeps the real metadata separately. Never clone
        // the immutable wrapper, mutate its cached meta, or transfer this copy.
        var detached = new ItemStack(offer.getType(), offer.getAmount());
        if (!offer.hasItemMeta()) return detached;
        var meta = offer.getItemMeta();
        if (meta == null || !detached.setItemMeta(meta.clone())
                || !meta.equals(detached.getItemMeta())) return null;
        return detached;
    }
}
