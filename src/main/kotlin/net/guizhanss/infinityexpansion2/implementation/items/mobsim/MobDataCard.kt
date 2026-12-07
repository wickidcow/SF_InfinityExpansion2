package net.guizhanss.infinityexpansion2.implementation.items.mobsim

import io.github.thebusybiscuit.slimefun4.api.items.ItemGroup
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItemStack
import io.github.thebusybiscuit.slimefun4.api.recipes.RecipeType
import io.github.thebusybiscuit.slimefun4.core.attributes.DistinctiveItem
import io.github.thebusybiscuit.slimefun4.implementation.Slimefun
import io.github.thebusybiscuit.slimefun4.implementation.items.blocks.UnplaceableBlock
import io.github.thebusybiscuit.slimefun4.libraries.dough.data.persistent.PersistentDataAPI
import net.guizhanss.guizhanlib.kt.minecraft.extensions.toItem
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

    // The public addon API eagerly loads cards during startup for compatibility.
    // Legacy also invokes load() when its registry finalizes; late registrations
    // can be auto-loaded before the API returns. Publish the recipe only once
    // per registered instance, without changing its recipe, ID or output.
    private var recipeLoaded = false

    @Synchronized
    override fun load() {
        if (recipeLoaded || isDisabled) return
        super.load()
        recipeLoaded = true
    }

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
            // The guide variant has the mob-specific configured model. Constructing
            // another SlimefunItemStack with the generic ID would overwrite that model;
            // cloning that wrapper could repeat the overwrite. Keep a plain detached
            // output with the historical generic identity and its original mob PDC.
            val display = buildDisplayItem(id, name, texture)
            // Allocate by material/amount instead of the ItemStack copy constructor.
            // Paper can copy a subclass-backed delegate; cloning that delegate may
            // reapply the variant Slimefun identity. Copy the detached metadata explicitly.
            val output = ItemStack(display.type, display.amount)
            val meta = display.itemMeta
            val genericId = IEItems.MOB_DATA_CARD.itemId
            Slimefun.getItemDataService().setItemData(meta, genericId)
            // Preserve the old generic fallback when no variant override is configured.
            // Never hardcode a bundled number or change the server's mapping file.
            if (Slimefun.getItemTextureService().getModelData(display.itemId) == 0) {
                Slimefun.getItemTextureService().setTexture(meta, genericId)
            }
            check(output.setItemMeta(meta)) { "Mob Data Card rejected crafted output metadata" }
            check(Slimefun.getItemDataService().getItemData(output).orElse(null) == genericId &&
                getMobDataId(output) == id) { "Mob Data Card rejected crafted identity" }
            output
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
