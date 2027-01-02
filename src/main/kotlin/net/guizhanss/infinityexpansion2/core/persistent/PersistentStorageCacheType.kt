package net.guizhanss.infinityexpansion2.core.persistent

import com.jeff_media.morepersistentdatatypes.DataType
import net.guizhanss.infinityexpansion2.implementation.items.storage.StorageCache
import net.guizhanss.infinityexpansion2.utils.bukkitext.ie2Key
import org.bukkit.NamespacedKey
import org.bukkit.persistence.PersistentDataAdapterContext
import org.bukkit.persistence.PersistentDataContainer
import org.bukkit.persistence.PersistentDataType

class PersistentStorageCacheType : PersistentDataType<PersistentDataContainer, StorageCache> {

    override fun getPrimitiveType() = PersistentDataContainer::class.java

    override fun getComplexType() = StorageCache::class.java

    override fun fromPrimitive(
        container: PersistentDataContainer,
        context: PersistentDataAdapterContext
    ): StorageCache {
        val item = container.get(ITEM_KEY, DataType.ITEM_STACK)
        val amount = container.readCount(AMOUNT_KEY)
        val limit = container.readCount(MAX_AMOUNT_KEY)
        val voidExcess = container.getOrDefault(VOID_EXCESS_KEY, PersistentDataType.BOOLEAN, false)

        return StorageCache(item, amount, limit, voidExcess)
    }

    override fun toPrimitive(
        cache: StorageCache,
        context: PersistentDataAdapterContext
    ): PersistentDataContainer {
        val container = context.newPersistentDataContainer()

        cache.itemStack?.let { container.set(ITEM_KEY, DataType.ITEM_STACK, it) }
        // Preserve the exact pre-upgrade format for tiers 1–6. Use one width for
        // both fields on larger tiers, even when the unit is currently empty.
        if (cache.limit in Int.MIN_VALUE..Int.MAX_VALUE && cache.amount in Int.MIN_VALUE..Int.MAX_VALUE) {
            container.set(AMOUNT_KEY, PersistentDataType.INTEGER, cache.amount.toInt())
            container.set(MAX_AMOUNT_KEY, PersistentDataType.INTEGER, cache.limit.toInt())
        } else {
            container.set(AMOUNT_KEY, PersistentDataType.LONG, cache.amount)
            container.set(MAX_AMOUNT_KEY, PersistentDataType.LONG, cache.limit)
        }
        container.set(VOID_EXCESS_KEY, PersistentDataType.BOOLEAN, cache.voidExcess)

        return container
    }

    private fun PersistentDataContainer.readCount(key: NamespacedKey): Long =
        if (has(key, PersistentDataType.LONG)) checkNotNull(get(key, PersistentDataType.LONG))
        else getOrDefault(key, PersistentDataType.INTEGER, 0).toLong()

    // Placement and the Forge must never turn a malformed field into an empty unit.
    internal fun hasKnownFormat(raw: PersistentDataContainer): Boolean {
        val counts = (raw.has(AMOUNT_KEY, PersistentDataType.INTEGER) && raw.has(MAX_AMOUNT_KEY, PersistentDataType.INTEGER)) ||
            (raw.has(AMOUNT_KEY, PersistentDataType.LONG) && raw.has(MAX_AMOUNT_KEY, PersistentDataType.LONG))
        return counts && (!raw.has(VOID_EXCESS_KEY) || raw.has(VOID_EXCESS_KEY, PersistentDataType.BOOLEAN)) &&
            (!raw.has(ITEM_KEY) || raw.has(ITEM_KEY, DataType.ITEM_STACK)) && KNOWN_KEYS.containsAll(raw.keys)
    }

    companion object {

        private val ITEM_KEY = ie2Key("item")
        private val AMOUNT_KEY = ie2Key("amount")
        private val MAX_AMOUNT_KEY = ie2Key("max_amount")
        private val VOID_EXCESS_KEY = ie2Key("void_excess")

        private val KNOWN_KEYS = setOf(ITEM_KEY, AMOUNT_KEY, MAX_AMOUNT_KEY, VOID_EXCESS_KEY)

        @JvmStatic
        val TYPE = PersistentStorageCacheType()
    }

}
