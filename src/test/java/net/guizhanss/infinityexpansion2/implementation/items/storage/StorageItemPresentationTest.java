package net.guizhanss.infinityexpansion2.implementation.items.storage;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import io.github.thebusybiscuit.slimefun4.utils.itemstack.ItemStackWrapper;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;

/** Identity-safe, presentation-only tests. Real registered Slimefun IDs are checked by the native runs. */
class StorageItemPresentationTest {
    private static final NamespacedKey OWNER = new NamespacedKey("ie2-test", "owner");

    @BeforeEach void setup() { MockBukkit.mock(); }
    @AfterEach void teardown() { MockBukkit.unmock(); }

    private ItemStack item(boolean legacy, String owner) {
        ItemStack item = new ItemStack(Material.PAPER, 17);
        item.editMeta(meta -> {
            meta.displayName(legacy
                    ? Component.text("").append(Component.text("Aluminum Singularity", NamedTextColor.GRAY))
                    : Component.text("Aluminum Singularity", NamedTextColor.GRAY));
            meta.lore(List.of(legacy
                    ? Component.text("").append(Component.text("Requirement: 64", NamedTextColor.AQUA))
                    : Component.text("Requirement: 64", NamedTextColor.AQUA)));
            meta.getPersistentDataContainer().set(OWNER, PersistentDataType.STRING, owner);
        });
        return item;
    }

    @Test void equalPlainTextAndAllOtherMetadataCanUseLegacyComponents() {
        ItemStack legacy = item(true, "owner-a");
        ItemStack modern = item(false, "owner-a");
        ItemStack before = legacy.clone();
        assertFalse(legacy.isSimilar(modern));
        assertTrue(StorageItemPresentation.equivalentPresentation(legacy, modern, "IE_ALUMINUM_SINGULARITY",
                "IE_ALUMINUM_SINGULARITY"));
        assertEquals(before, legacy, "Presentation matching must never mutate actual stored items");
    }


    @Test void cargoItemStackWrappersAreComparedWithoutCloningOrMutation() {
        ItemStack legacy = item(true, "owner-a");
        ItemStack wrapped = ItemStackWrapper.forceWrap(item(false, "owner-a"));
        assertTrue(StorageItemPresentation.equivalentPresentation(legacy, wrapped, "IE_ALUMINUM_SINGULARITY",
                "IE_ALUMINUM_SINGULARITY"));
        assertTrue(StorageItemPresentation.equivalentPresentation(wrapped, legacy, "IE_ALUMINUM_SINGULARITY",
                "IE_ALUMINUM_SINGULARITY"));
        assertNotNull(wrapped.getItemMeta().displayName(), "The wrapper's cached meta must not be stripped");
        assertFalse(StorageItemPresentation.equivalentPresentation(legacy,
                ItemStackWrapper.forceWrap(item(false, "owner-b")), "IE_ALUMINUM_SINGULARITY",
                "IE_ALUMINUM_SINGULARITY"));
    }

    @Test void meaningfulAdventureStylesAndEventsAreNeverCollapsed() {
        Component base = Component.text("Same text", NamedTextColor.GRAY);
        assertFalse(StorageItemPresentation.sameText(base, Component.text("Same text", NamedTextColor.RED)));
        assertFalse(StorageItemPresentation.sameText(base,
                Component.text("Same text", NamedTextColor.GRAY)
                        .decorate(net.kyori.adventure.text.format.TextDecoration.BOLD)));
        assertFalse(StorageItemPresentation.sameText(base,
                Component.text("Same text", NamedTextColor.GRAY)
                        .hoverEvent(net.kyori.adventure.text.event.HoverEvent.showText(Component.text("hidden")))));
        assertFalse(StorageItemPresentation.sameText(base,
                Component.text("Same text", NamedTextColor.GRAY)
                        .clickEvent(net.kyori.adventure.text.event.ClickEvent.suggestCommand("/different"))));
        assertFalse(StorageItemPresentation.sameText(base,
                Component.text("Same text", NamedTextColor.GRAY).insertion("different insertion")));
        assertFalse(StorageItemPresentation.sameText(base,
                Component.translatable("different.translation.key").fallback("Same text")
                        .color(NamedTextColor.GRAY)));
        assertTrue(StorageItemPresentation.sameText(Component.text("").append(base), base));
        assertFalse(StorageItemPresentation.sameText(
                Component.text("", NamedTextColor.RED).append(base), base));
    }

    @Test void ownerRefreshMustNotHideOtherMetadataChanges() {
        ItemStack old = item(false, "owner-a");
        old.editMeta(meta -> {
            var component = meta.getCustomModelDataComponent();
            component.setFloats(List.of(2305095.0f, 55.0f));
            component.setStrings(List.of("other:visual"));
            meta.setCustomModelDataComponent(component);
        });
        ItemStack updated = item(false, "owner-a");
        updated.editMeta(meta -> {
            var component = meta.getCustomModelDataComponent();
            component.setFloats(List.of(2302010.0f, 55.0f));
            component.setStrings(List.of("other:visual"));
            meta.setCustomModelDataComponent(component);
        });
        assertTrue(StorageItemPresentation.onlyFirstModelChanged(old, updated));
        assertFalse(StorageItemPresentation.equivalentPresentation(old, updated, "IE_ALUMINUM_SINGULARITY",
                "IE_ALUMINUM_SINGULARITY"), "Ordinary matching remains strict");
        updated.editMeta(meta -> meta.getPersistentDataContainer().set(OWNER, PersistentDataType.STRING, "owner-b"));
        assertFalse(StorageItemPresentation.onlyFirstModelChanged(old, updated));
        updated.editMeta(meta -> meta.getPersistentDataContainer().set(OWNER, PersistentDataType.STRING, "owner-a"));
        updated.setAmount(18);
        assertFalse(StorageItemPresentation.onlyFirstModelChanged(old, updated));
    }

    @Test void differentSlimefunIdsAreNotInterchangeable() {
        assertFalse(StorageItemPresentation.equivalentPresentation(
                item(true, "same"), item(false, "same"), "IE_ALUMINUM_SINGULARITY", "IE_GOLD_SINGULARITY"));
        assertFalse(StorageItemPresentation.equivalentPresentation(
                item(true, "same"), item(false, "same"), null, null));
    }

    @Test void ownerPdcAndActualLoreContentMustRemainStrict() {
        ItemStack old = item(true, "owner-a");
        assertFalse(StorageItemPresentation.equivalentPresentation(
                old, item(false, "owner-b"), "ID", "ID"));
        ItemStack altered = item(false, "owner-a");
        altered.editMeta(meta -> meta.lore(List.of(Component.text("Requirement: 65"))));
        assertFalse(StorageItemPresentation.equivalentPresentation(old, altered, "ID", "ID"));
    }

    @Test void identicalVisibleLoreCannotOverrideSemanticDifferencesOrOwnerIdentity() {
        ItemStack legacy = item(true, "owner-a");
        ItemStack changed = item(false, "owner-a");
        changed.editMeta(meta -> meta.lore(List.of(
                Component.text("Requirement: 64", NamedTextColor.RED))));
        assertFalse(StorageItemPresentation.equivalentPresentation(
                legacy, changed, "IE_ALUMINUM_SINGULARITY", "IE_ALUMINUM_SINGULARITY"));
        changed = item(false, "owner-a");
        changed.editMeta(meta -> meta.lore(List.of(
                Component.text("Requirement: 64", NamedTextColor.AQUA)
                        .hoverEvent(net.kyori.adventure.text.event.HoverEvent.showText(Component.text("secret"))))));
        assertFalse(StorageItemPresentation.equivalentPresentation(
                legacy, changed, "IE_ALUMINUM_SINGULARITY", "IE_ALUMINUM_SINGULARITY"));
        changed = item(false, "owner-b");
        assertFalse(StorageItemPresentation.equivalentPresentation(
                legacy, changed, "IE_ALUMINUM_SINGULARITY", "IE_ALUMINUM_SINGULARITY"));
    }

    @Test void functionalMetadataOrLoreLengthCannotBeSilentlyDiscarded() {
        ItemStack old = item(true, "owner-a");
        ItemStack protectedItem = item(false, "owner-a");
        protectedItem.editMeta(meta -> meta.setUnbreakable(true));
        assertTrue(protectedItem.getItemMeta().isUnbreakable(),
                "The regression must exercise a real persisted functional metadata value");
        assertFalse(StorageItemPresentation.equivalentPresentation(old, protectedItem, "ID", "ID"));
        ItemStack shortened = item(false, "owner-a");
        shortened.editMeta(meta -> meta.lore(List.of()));
        assertFalse(StorageItemPresentation.equivalentPresentation(old, shortened, "ID", "ID"));
    }
}
