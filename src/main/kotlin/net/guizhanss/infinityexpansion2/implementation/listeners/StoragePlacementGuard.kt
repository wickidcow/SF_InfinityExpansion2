package net.guizhanss.infinityexpansion2.implementation.listeners

import io.github.thebusybiscuit.slimefun4.api.events.SlimefunBlockPlaceEvent
import net.guizhanss.infinityexpansion2.implementation.items.storage.StorageCacheRecovery
import net.guizhanss.infinityexpansion2.implementation.items.storage.StorageUnit
import net.guizhanss.infinityexpansion2.utils.items.isDisplayItem
import org.bukkit.Material
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener

/** Reject unsafe shells before core creates the block record or consumes the player's item. */
internal class StoragePlacementGuard : Listener {
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    fun beforePlacement(event: SlimefunBlockPlaceEvent) {
        val unit = event.slimefunItem as? StorageUnit ?: return
        val stack = event.itemStack
        val meta = stack.itemMeta ?: return
        if (!meta.persistentDataContainer.has(StorageUnit.STORAGE_KEY)) return
        val cache = StorageCacheRecovery.readShell(stack, meta)
        val template = cache?.itemStack
        if (cache == null || cache.limit != unit.capacity ||
            (template != null && (template.amount != 1 || template.type.isAir ||
                template.type == Material.BARRIER || template.isDisplayItem()))) {
            event.isCancelled = true
            event.player.sendMessage("[InfinityExpansion2] Storage contents could not be verified. Keep the original item for inspection.")
        }
    }
}
