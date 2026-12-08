package net.guizhanss.infinityexpansion2.implementation.items.storage

import io.github.thebusybiscuit.slimefun4.implementation.Slimefun
import net.guizhanss.infinityexpansion2.InfinityExpansion2
import net.guizhanss.infinityexpansion2.implementation.items.mobsim.MobDataCard
import net.guizhanss.infinityexpansion2.implementation.IEItems
import org.bukkit.Location
import org.bukkit.inventory.ItemStack
import java.lang.reflect.Method
import java.util.concurrent.atomic.AtomicBoolean
import java.util.logging.Level

/**
 * Optional, fail-closed bridge to the paired Legacy core's explicit numeric
 * owner-group refresh. Older cores keep ordinary storage behavior unchanged.
 */
internal object NumericTextureRefreshBridge {
    private data class Binding(val service: Any, val active: Method, val prepare: Method)
    private val reportedFailure = AtomicBoolean()
    private val binding: Binding? by lazy {
        try {
            val doctor = Slimefun::class.java.getMethod("getItemDoctorService").invoke(null)
            val service = doctor.javaClass.getMethod("getResourcePackDoctor").invoke(doctor)
            Binding(service, service.javaClass.getMethod("isNumericStorageRefreshActive"),
                service.javaClass.getMethod("prepareIe2StorageTextureGroup", Location::class.java,
                    Array<ItemStack>::class.java, ItemStack::class.java, Int::class.javaPrimitiveType!!))
        } catch (_: ReflectiveOperationException) {
            null // No owner-group contract on this core.
        } catch (_: LinkageError) {
            null
        } catch (_: RuntimeException) {
            null
        }
    }

    fun isActive(): Boolean {
        val api = binding ?: return false
        return try {
            api.active.invoke(api.service) == true
        } catch (failure: ReflectiveOperationException) {
            report(failure)
            false
        } catch (failure: RuntimeException) {
            report(failure)
            false
        } catch (failure: LinkageError) {
            report(failure)
            false
        }
    }

    /** A cheap candidate hint, never authorization to change a stored item. */
    fun needsRefresh(source: ItemStack?): Boolean {
        if (source == null || source.type.isAir || !source.hasItemMeta()) return false
        try {
            val id = Slimefun.getItemDataService().getItemData(source).orElse(null) ?: return false
            val modelId = if (id == IEItems.MOB_DATA_CARD.itemId) {
                val mob = MobDataCard.getMobDataId(source) ?: return false
                MobDataCard.getMobDataCard(mob)?.id ?: return false
            } else id
            val target = Slimefun.getItemTextureService().getModelData(modelId)
            return target > 0 &&
                source.itemMeta.customModelDataComponent.floats.firstOrNull() != target.toFloat()
        } catch (failure: RuntimeException) {
            report(failure)
        } catch (failure: LinkageError) {
            report(failure)
        }
        return false
    }

    fun prepareGroup(
        location: Location, before: Array<ItemStack?>, source: ItemStack, balance: Int
    ): Array<ItemStack?>? {
        val api = binding ?: return null
        if (before.size != 3 || !isActive()) return null
        try {
            val raw = api.prepare.invoke(api.service, location, before, source, balance) as? Array<*>
                ?: return null
            if (raw.size != 4 || raw.any { it != null && it !is ItemStack }) return null
            val prepared = Array(4) { index -> raw[index] as? ItemStack }
            if (!sameOrFirstModelOnly(source, prepared[0])) return null
            for (index in before.indices) {
                if (!sameOrFirstModelOnly(before[index], prepared[index + 1])) return null
            }
            return prepared
        } catch (failure: ReflectiveOperationException) {
            report(failure)
        } catch (failure: RuntimeException) {
            report(failure)
        } catch (failure: LinkageError) {
            report(failure)
        }
        return null
    }

    private fun sameOrFirstModelOnly(before: ItemStack?, after: ItemStack?): Boolean {
        val beforeEmpty = before == null || before.type.isAir
        val afterEmpty = after == null || after.type.isAir
        if (beforeEmpty || afterEmpty) return beforeEmpty && afterEmpty
        return before == after || StorageItemPresentation.onlyFirstModelChanged(before, after)
    }

    private fun report(failure: Throwable) {
        if (reportedFailure.compareAndSet(false, true)) {
            InfinityExpansion2.log(Level.WARNING, failure,
                "IE2 numeric texture refresh preserved the storage group; review Doctor status.")
        }
    }
}
