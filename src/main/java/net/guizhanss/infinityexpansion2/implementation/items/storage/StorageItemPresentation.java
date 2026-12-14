package net.guizhanss.infinityexpansion2.implementation.items.storage;

import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.implementation.Slimefun;
import java.util.List;
import java.util.Objects;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.Style;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

/**
 * Compatibility for purely cosmetic Adventure component-tree encodings.
 *
 * <p>Never discard unknown/custom lore text, item owner data, PDC, model values,
 * or other functional components. A Slimefun ID is required before entering the
 * presentation-only fallback; vanilla and unidentified items remain strict.
 */
public final class StorageItemPresentation {

    private StorageItemPresentation() {}

    public static boolean matchesRegistered(ItemStack oldItem, ItemStack newItem) {
        if (oldItem == null || newItem == null || oldItem.getType() != newItem.getType()
                || !oldItem.hasItemMeta() || !newItem.hasItemMeta()) return false;
        ItemMeta oldMeta = oldItem.getItemMeta();
        ItemMeta newMeta = newItem.getItemMeta();
        if (oldMeta == null || newMeta == null) return false;
        String oldId = Slimefun.getItemDataService().getItemData(oldMeta).orElse(null);
        String newId = Slimefun.getItemDataService().getItemData(newMeta).orElse(null);
        return equivalentPresentation(oldItem, newItem, oldId, newId);
    }

    /**
     * Tests the exact PDC-confirmed identity supplied by the caller, then checks
     * every other ItemStack component by neutralizing only display name and lore
     * on independent copies. Text and lore line count must be exactly equal.
     *
     * <p>Inputs may be Slimefun {@code ItemStackWrapper}s (cargo passes them), which
     * reject {@code clone()} and share one cached {@link ItemMeta}. Copy the metas
     * onto fresh stacks instead of cloning the inputs.
     */
    public static boolean equivalentPresentation(ItemStack oldItem, ItemStack newItem, String oldId, String newId) {
        if (oldItem == null || newItem == null || oldItem.getType() != newItem.getType()
                || oldId == null || !Objects.equals(oldId, newId)) return false;
        ItemMeta oldMeta = oldItem.getItemMeta();
        ItemMeta newMeta = newItem.getItemMeta();
        if (oldMeta == null || newMeta == null) return false;
        if (!sameText(oldMeta.displayName(), newMeta.displayName())
                || !sameLore(oldMeta.lore(), newMeta.lore())
                || !sameCustomModelData(oldMeta, newMeta)) return false;
        ItemStack first = new ItemStack(oldItem.getType());
        ItemStack second = new ItemStack(newItem.getType());
        ItemMeta firstMeta = oldMeta.clone();
        ItemMeta secondMeta = newMeta.clone();
        firstMeta.displayName(null);
        secondMeta.displayName(null);
        firstMeta.lore(null);
        secondMeta.lore(null);
        first.setItemMeta(firstMeta);
        second.setItemMeta(secondMeta);
        return first.isSimilar(second);
    }

    public static ItemStack canonicalIfCosmetic(ItemStack storedTemplate) {
        // Do not query Slimefun's optional live item-data service for ordinary
        // vanilla materials or empty/unadorned input templates. These never need
        // cosmetic migration and must preserve their historical ticker behavior.
        if (storedTemplate == null || storedTemplate.getType().isAir() || !storedTemplate.hasItemMeta()) return null;
        ItemMeta meta = storedTemplate.getItemMeta();
        if (meta == null || meta.getPersistentDataContainer().isEmpty()) return null;
        // A plain material (including Bukkit/MockBukkit's default ItemMeta)
        // cannot have a registered Slimefun identity. Avoid optional registry
        // lookups on vanilla templates during historical ticking.
        String id = Slimefun.getItemDataService().getItemData(meta).orElse(null);
        if (id == null) return null;
        SlimefunItem registered = SlimefunItem.getById(id);
        if (registered == null) return null;
        ItemStack canonical = registered.getItem().clone();
        canonical.setAmount(storedTemplate.getAmount());
        if (storedTemplate.isSimilar(canonical) || !matchesRegistered(storedTemplate, canonical)) return null;
        return canonical;
    }

    /**
     * Second, independent guard for a Doctor-prepared storage template.
     * This is NOT a matching rule: callers may not accept foreign model IDs,
     * and the owning core authorization decides whether a model can change.
     */
    public static boolean onlyFirstModelChanged(ItemStack original, ItemStack replacement) {
        if (original == null || replacement == null || original.getType() != replacement.getType()
                || original.getAmount() != replacement.getAmount()
                || !original.hasItemMeta() || !replacement.hasItemMeta()) return false;
        ItemMeta oldMeta = original.getItemMeta();
        ItemMeta newMeta = replacement.getItemMeta();
        var old = oldMeta.getCustomModelDataComponent();
        var now = newMeta.getCustomModelDataComponent();
        List<Float> oldFloats = old.getFloats();
        List<Float> newFloats = now.getFloats();
        if (newFloats.isEmpty() || !Float.isFinite(newFloats.getFirst()) || newFloats.getFirst() <= 0
                || (!oldFloats.isEmpty() && Objects.equals(oldFloats.getFirst(), newFloats.getFirst()))
                || !oldFloats.subList(Math.min(1, oldFloats.size()), oldFloats.size())
                        .equals(newFloats.subList(1, newFloats.size()))
                || !old.getFlags().equals(now.getFlags())
                || !old.getStrings().equals(now.getStrings())
                || !old.getColors().equals(now.getColors())
                || !oldMeta.getPersistentDataContainer().equals(newMeta.getPersistentDataContainer())) return false;
        // Every custom-model lane other than the first was compared exactly
        // above. Compare all remaining metadata on detached, model-neutral
        // copies; never mutate either original meta or a wrapper's cached meta.
        ItemMeta firstMeta = oldMeta.clone();
        ItemMeta secondMeta = newMeta.clone();
        firstMeta.setCustomModelDataComponent(null);
        secondMeta.setCustomModelDataComponent(null);
        ItemStack first = new ItemStack(original.getType(), original.getAmount());
        ItemStack second = new ItemStack(replacement.getType(), replacement.getAmount());
        return first.setItemMeta(firstMeta) && second.setItemMeta(secondMeta) && first.equals(second);
    }

    private static boolean sameCustomModelData(ItemMeta first, ItemMeta second) {
        if (first.hasCustomModelDataComponent() != second.hasCustomModelDataComponent()) return false;
        if (!first.hasCustomModelDataComponent()) return true;
        var old = first.getCustomModelDataComponent();
        var now = second.getCustomModelDataComponent();
        return Objects.equals(old.getFloats(), now.getFloats())
                && Objects.equals(old.getFlags(), now.getFlags())
                && Objects.equals(old.getStrings(), now.getStrings())
                && Objects.equals(old.getColors(), now.getColors());
    }

    public static boolean sameText(Component first, Component second) {
        if (first == null || second == null) return first == second;
        return unwrapEmptyPresentation(first).equals(unwrapEmptyPresentation(second));
    }

    /** Remove only a truly empty, unstyled, single-child legacy wrapper. */
    private static Component unwrapEmptyPresentation(Component component) {
        Component current = component;
        while (current instanceof TextComponent text
                && text.content().isEmpty()
                && text.style().equals(Style.empty())
                && text.children().size() == 1) {
            current = text.children().get(0);
        }
        return current;
    }

    public static boolean sameLore(List<Component> first, List<Component> second) {
        if (first == null || second == null) return first == second;
        if (first.size() != second.size()) return false;
        for (int i = 0; i < first.size(); i++) {
            if (!sameText(first.get(i), second.get(i))) return false;
        }
        return true;
    }
}
