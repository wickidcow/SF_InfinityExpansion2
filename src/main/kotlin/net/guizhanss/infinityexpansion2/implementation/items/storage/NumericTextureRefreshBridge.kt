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
 * refresh operation. Older cores remain compatible; never infer authorization
 * from a config or ignore numeric differences in ordinary storage matching.
 */
internal object NumericTextureRefreshBridge {
    private data class Binding(val service: Any, val prepare: Method)
    private val reportedFailure = AtomicBoolean()
    private val binding: Binding? by lazy {
        try {
            val doctor = Slimefun::class.java.getMethod("getItemDoctorService").invoke(null)
            val service = doctor.javaClass.getMethod("getResourcePackDoctor").invoke(doctor)
            Binding(service, service.javaClass.getMethod(
                "prepareIe2StorageTextureRefresh", Location::class.java,
                ItemStack::class.java, ItemStack::class.java,
            ))
        } catch (_: ReflectiveOperationException) {
            null // older Legacy core; its storage behavior stays unchanged
        } catch (_: LinkageError) {
            null
        }
    }

    fun prepare(location: Location, encoded: ItemStack, source: ItemStack): ItemStack? {
        if (!source.hasItemMeta()) return null
        val api = binding ?: return null
        try {
            val id = Slimefun.getItemDataService().getItemData(source).orElse(null) ?: return null
            val modelId = if (id == IEItems.MOB_DATA_CARD.itemId) {
                val mob = MobDataCard.getMobDataId(source) ?: return null
                MobDataCard.getMobDataCard(mob)?.id ?: return null
            } else id
            val target = Slimefun.getItemTextureService().getModelData(modelId)
            if (target <= 0 || source.itemMeta.customModelDataComponent.floats.firstOrNull() == target.toFloat()) {
                return null
            }
            // Called only from the owning ticker, with an empty public output
            // slot and no active/unverified transfer. Core verifies ownership,
            // current authorization and the exact encoded slot before journaling.
            val updated = api.prepare.invoke(api.service, location, encoded, source) as? ItemStack ?: return null
            return updated.takeIf { StorageItemPresentation.onlyFirstModelChanged(source, it) }
        } catch (failure: ReflectiveOperationException) {
            report(failure)
        } catch (failure: RuntimeException) {
            report(failure)
        } catch (failure: LinkageError) {
            report(failure)
        }
        return null
    }

    private fun report(failure: Throwable) {
        if (reportedFailure.compareAndSet(false, true)) {
            InfinityExpansion2.log(Level.WARNING, failure,
                "IE2 numeric texture refresh preserved the private storage template; review Doctor status.")
        }
    }
}
