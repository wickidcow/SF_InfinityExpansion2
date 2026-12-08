package net.guizhanss.infinityexpansion2.implementation.items.mobsim

import io.github.thebusybiscuit.slimefun4.api.items.ItemGroup
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItemStack
import io.github.thebusybiscuit.slimefun4.api.recipes.RecipeType
import io.github.thebusybiscuit.slimefun4.core.attributes.DistinctiveItem
import io.github.thebusybiscuit.slimefun4.implementation.Slimefun
import io.github.thebusybiscuit.slimefun4.implementation.items.blocks.UnplaceableBlock
import io.github.thebusybiscuit.slimefun4.libraries.dough.data.persistent.PersistentDataAPI
import net.guizhanss.guizhanlib.kt.minecraft.extensions.toItem
import net.guizhanss.guizhanlib.kt.slimefun.items.toItem
import net.guizhanss.infinityexpansion2.InfinityExpansion2
import net.guizhanss.infinityexpansion2.api.mobsim.MobDataCardProps
import net.guizhanss.infinityexpansion2.core.IERegistry
import net.guizhanss.infinityexpansion2.core.items.attributes.CustomWikiItem
import net.guizhanss.infinityexpansion2.core.items.attributes.EnergyTickingConsumer
import net.guizhanss.infinityexpansion2.core.items.attributes.InformationalRecipeDisplayItem
import net.guizhanss.infinityexpansion2.implementation.IEItems
import net.guizhanss.infinityexpansion2.implementation.guide.IEItemGroups
import net.guizhanss.infinityexpansion2.implementation.guide.MobDataCardAppearance
import net.guizhanss.infinityexpansion2.implementation.guide.MobDataCardGuideGroup
import net.guizhanss.infinityexpansion2.implementation.guide.MobDataCardGuideKey
import net.guizhanss.infinityexpansion2.implementation.recipes.IERecipeTypes
import net.guizhanss.infinityexpansion2.utils.constant.Keys
import net.guizhanss.infinityexpansion2.utils.items.GuiItems
import net.guizhanss.infinityexpansion2.utils.toId
import net.guizhanss.infinityexpansion2.utils.items.ModernText
import org.bukkit.Material
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.meta.ItemMeta
import kotlin.math.floor

/**
 * Data card may have different ids (based on how they are obtained, like from crafting or from cheating menu).
 * Only the fields in the PDC determines the type of mob data card.
 */
class MobDataCard(
    itemGroup: ItemGroup,
    itemStack: SlimefunItemStack,
    recipeType: RecipeType,
    recipe: Array<out ItemStack?>,
    private val props: MobDataCardProps,
) : UnplaceableBlock(itemGroup, itemStack, recipeType, recipe, buildOutputItem(props.id, props.name, itemStack)),
    EnergyTickingConsumer, InformationalRecipeDisplayItem, DistinctiveItem, CustomWikiItem {

    override val wikiUrl = "mob-simulation/card"

    internal var guideGroup: MobDataCardGuideGroup? = null

    internal fun guideSortKey(): MobDataCardGuideKey? =
        if (props.id.isBlank()) null else MobDataCardGuideKey.of(props.id, props.name, guideGroup)

    override fun postRegister() {
        super.postRegister()

        if (!isDisabled) {
            IERegistry.mobDataCards[props.id] = props
        }
    }

    override fun getEnergyConsumptionPerTick() = props.energy

    override fun getDefaultDisplayRecipes(): List<ItemStack?> {
        val result = mutableListOf<ItemStack?>()
        props.drops.forEachIndexed { index, (item, chance) ->
            val displayItem = item.clone()
            val amountRange = props.getDropAmountRange(index)
            val damageRange = props.getDropDamageRange(index)
            if (amountRange.first != amountRange.last || damageRange != null) {
                val meta = displayItem.itemMeta
                val lore = meta.lore().orEmpty().toMutableList()
                if (amountRange.first != amountRange.last) {
                    lore.add(ModernText.loreLine("\u00a77Amount: ${amountRange.first}-${amountRange.last}"))
                }
                if (damageRange != null) {
                    lore.add(ModernText.loreLine("\u00a77Damage: ${damageRange.first}-${damageRange.last}"))
                }
                meta.lore(lore)
                displayItem.itemMeta = meta
            }
            result.add(displayItem)
            result.add(GuiItems.chance(chance))
        }
        return result
    }

    override fun getInfoItems() = listOf(
        GuiItems.energyConsumptionPerTick(getEnergyConsumptionPerTick()),
        GuiItems.experience(floor(props.experience * InfinityExpansion2.configService.mobSimExpMultiplier.value).toInt())
    )

    override fun getDividerItem() = GuiItems.PRODUCES

    override fun canStack(meta: ItemMeta, sfMeta: ItemMeta) =
        meta.persistentDataContainer == sfMeta.persistentDataContainer

    companion object {

        internal fun create(itemStack: SlimefunItemStack, recipe: Array<out ItemStack?>, props: MobDataCardProps) =
            MobDataCard(IEItemGroups.MOB_SIMULATION, itemStack, IERecipeTypes.MOB_DATA_INFUSER, recipe, props)

        // should be called after the plain mob data card is registered
        fun buildDisplayItem(id: String, name: String, texture: ItemStack): SlimefunItemStack {
            val item = SlimefunItemStack(
                "${IEItems.MOB_DATA_CARD.itemId}_${id.toId()}",
                texture,
                InfinityExpansion2.localization.getItemName("MOB_DATA_CARD"),
                "\u00a77${name}"
            )
            val meta = item.itemMeta
            PersistentDataAPI.setString(meta, Keys.MOB_DATA_ID, id)
            item.itemMeta = meta
            return item
        }

        fun buildOutputItem(id: String, name: String, texture: ItemStack): ItemStack = if (id.isEmpty()) {
            Material.AIR.toItem()
        } else {
            val variant = buildDisplayItem(id, name, texture)
            val genericId = IEItems.MOB_DATA_CARD.itemId
            val generic = SlimefunItemStack(genericId, variant.toItem()).toItem()
            val models = Slimefun.getItemTextureService()
            val variantModel = models.getModelData(variant.itemId)
            val genericModel = models.getModelData(genericId)
            // The generic constructor can overwrite the per-mob visual with
            // the shared card model. Preserve explicitly assigned variant
            // artwork while retaining the generic functional ID and mob PDC.
            // A server's unrelated custom generic model remains authoritative.
            if (variantModel > 0 &&
                (genericModel == 0 || genericModel == 2303000 || genericModel == variantModel)) {
                val meta = generic.itemMeta
                models.setTexture(meta, variant.itemId)
                // A plain Bukkit stack avoids reapplying the generic model
                // through SlimefunItemStack.clone() during recipe delivery.
                ItemStack(generic.type, generic.amount).also {
                    check(it.setItemMeta(meta)) { "Mob card output rejected its variant model" }
                }
            } else {
                generic
            }
        }

        fun getMobDataId(item: ItemStack) =
            if (item.hasItemMeta()) PersistentDataAPI.getString(item.itemMeta, Keys.MOB_DATA_ID) else null

        /**
         * Refresh only an actual registered IE2 card, using its current guide/output template.
         * The generic crafted ID and the guide's per-mob ID both remain valid and unchanged.
         */
        internal fun refreshAppearance(item: ItemStack): ItemStack? {
            if (!item.hasItemMeta()) return null
            val sourceId = Slimefun.getItemDataService().getItemData(item).orElse(null) ?: return null
            val id = getMobDataId(item) ?: return null
            val genericId = IEItems.MOB_DATA_CARD.itemId
            // A registry alias can resolve an IE1 item to this class. Appearance refresh
            // must not turn that into implicit legacy migration when migration is disabled.
            if (sourceId != genericId && sourceId != "${genericId}_${id.toId()}") return null
            val sourceCard = getById(sourceId) as? MobDataCard ?: return null
            if (sourceCard.isDisabled) return null
            if (sourceCard.props.id.isNotEmpty() && sourceCard.props.id != id) return null
            if (id !in IERegistry.mobDataCards) return null
            val currentCard = getMobDataCard(id)?.takeUnless { it.isDisabled } ?: return null
            // The updater never mutates its target. Reuse the registered template instead
            // of constructing new nested SlimefunItemStacks on every chamber process tick.
            return MobDataCardAppearance.refreshPhysical(item, currentCard.item, id)
        }

        fun getMobDataCard(id: String?) =
            getById("${IEItems.MOB_DATA_CARD.itemId}_${id?.toId()}") as? MobDataCard
    }
}
