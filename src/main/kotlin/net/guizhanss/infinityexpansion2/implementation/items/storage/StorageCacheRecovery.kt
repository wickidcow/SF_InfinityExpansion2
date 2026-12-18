package net.guizhanss.infinityexpansion2.implementation.items.storage

import com.jeff_media.morepersistentdatatypes.DataType
import io.github.thebusybiscuit.slimefun4.libraries.dough.data.persistent.PersistentDataAPI
import net.guizhanss.infinityexpansion2.core.persistent.PersistentStorageCacheType
import net.guizhanss.infinityexpansion2.utils.bukkitext.ie2Key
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
            val amount = ie2Key("amount")
            val limit = ie2Key("max_amount")
            val void = ie2Key("void_excess")
            val item = ie2Key("item")
            if (!raw.has(amount, PersistentDataType.INTEGER) || !raw.has(limit, PersistentDataType.INTEGER) ||
                (raw.has(void) && !raw.has(void, PersistentDataType.BOOLEAN)) ||
                (raw.has(item) && !raw.has(item, DataType.ITEM_STACK))) return null
            // Decoding and re-encoding an unknown field would silently discard it.
            val known = setOf(item, amount, limit, void)
            if (raw.keys.any { it !in known }) return null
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
        capacity: Int,
        template: ItemStack?,
        current: StorageCache?,
        placing: Boolean
    ): StorageCache {
        // Fresh units have neither key. A filled or partially written unit cannot use that default.
        val fresh = amountText == null && voidText == null && legacyAmount == null && template == null
        val amount = if (fresh) 0 else checkNotNull(amountText?.toIntOrNull()) { "missing or invalid stored_amount" }
        val void = if (fresh) false else checkNotNull(voidText?.toBooleanStrictOrNull()) { "missing or invalid void_excess" }
        check(capacity > 0 && amount in 0..capacity) { "reserve outside tier capacity" }
        check(template == null || template.amount == 1 && !template.type.isAir) { "invalid private template" }
        check(amount == 0 || template != null) { "positive reserve without a private template" }
        if (current == null) return StorageCache(template, amount, capacity, void)

        // Keep the exact object, including any transfer hold observed by Networks.
        check(!current.hasTransferConflict() && (placing || current.pendingPlacement == null) &&
            current.limit == capacity &&
            current.amount == amount && current.voidExcess == void) { "cache and saved ledger disagree" }
        // With zero reserve the GUI can legitimately show NO_ITEM while a drained cache
        // remembers its previous type. Never copy that type back over the saved slot.
        check((amount == 0 && template == null) || current.itemStack == template) {
            "cache and private template disagree"
        }
        return current
    }
}
