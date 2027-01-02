package net.guizhanss.infinityexpansion2.implementation.items.storage

import io.github.thebusybiscuit.slimefun4.libraries.dough.data.persistent.PersistentDataAPI
import net.guizhanss.infinityexpansion2.core.persistent.PersistentStorageCacheType
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.meta.ItemMeta
import org.bukkit.persistence.PersistentDataType

/** Admission checks for one already loaded menu. Never infer reserve stock from a buffer. */
internal object StorageCacheRecovery {
    // Shared by Forge and placement. The historical decoder alone supplies defaults for
    // missing fields. Never consume an unreadable ledger or copy stock from a stacked shell.
    fun readShell(stack: ItemStack, meta: ItemMeta): StorageCache? {
        if (stack.amount != 1) return null
        val pdc = meta.persistentDataContainer
        val key = StorageUnit.STORAGE_KEY
        val type = PersistentStorageCacheType.TYPE
        if (!pdc.has(key, type)) return null
        return try {
            val raw = pdc.get(key, PersistentDataType.TAG_CONTAINER) ?: return null
            if (!type.hasKnownFormat(raw)) return null
            val cache = PersistentDataAPI.get(meta, key, type) ?: return null
            cache.takeUnless { it.hasUnassignedItems() || it.hasInvalidBalance() }
        } catch (_: RuntimeException) {
            null
        }
    }

    fun restore(
        amountText: String?,
        voidText: String?,
        legacyAmount: String?,
        capacity: Long,
        template: ItemStack?,
        current: StorageCache?,
        placing: Boolean
    ): StorageCache {
        // Fresh units have neither key. A filled or partially written unit cannot use that default.
        val fresh = amountText == null && voidText == null && legacyAmount == null && template == null
        val amount = if (fresh) 0L else checkNotNull(amountText?.toLongOrNull()) { "missing or invalid stored_amount" }
        val void = if (fresh) false else checkNotNull(voidText?.toBooleanStrictOrNull()) { "missing or invalid void_excess" }
        check(capacity > 0 && amount in 0L..capacity) { "reserve outside tier capacity" }
        check(template == null || template.amount == 1 && !template.type.isAir) { "invalid private template" }
        check(amount == 0L || template != null) { "positive reserve without a private template" }
        if (current == null) return StorageCache(template, amount, capacity, void)

        // Keep the exact object, including any transfer hold observed by Networks.
        check(!current.hasTransferConflict() && (placing || current.pendingPlacement == null) &&
            current.limit == capacity &&
            current.amount == amount && current.voidExcess == void) { "cache and saved ledger disagree" }
        // With zero reserve the GUI can legitimately show NO_ITEM while a drained cache
        // remembers its previous type. Never copy that type back over the saved slot.
        check((amount == 0L && template == null) || current.itemStack == template) {
            "cache and private template disagree"
        }
        return current
    }
}
