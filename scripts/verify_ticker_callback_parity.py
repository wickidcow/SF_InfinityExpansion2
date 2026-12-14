#!/usr/bin/env python3
"""Reverse only the approved ticker adapters and verify exact historical source blobs.

This is a source-scope guard, not proof of runtime correctness. The JUnit suite
independently executes concrete, neutral-container and retained Config callbacks.
"""
from pathlib import Path
import hashlib
import re
import sys
from verify_storage_lookup import restore_lookup, verify_sources as verify_storage_sources, verify_diagnostics as verify_storage_diagnostics

ROOT = Path('src/main/kotlin/net/guizhanss/infinityexpansion2/implementation/items')
MODERN_IMPORT = 'import com.xzavier0722.mc.plugin.slimefun4.storage.controller.SlimefunBlockData\n'
CONFIG = 'me.mrCookieSlime.CSCoreLibPlugin.Configuration.Config'
ANNOTATION = '            @Deprecated("Compatibility bridge; use the block-data ticker overload")\n'
BASELINE = {
    'machines/PoweredBedrock.kt': '291143e75447d7ffc22f92fbbe7796a5005cf676',
    'sfextension/NetherStarReactor.kt': '782186939da6ce0f2df80cf94064b02a3c07149e',
    'storage/StorageUnit.kt': '57a674fd27514fb4f085fefa220d85d45a3ecea5',
}


def once(text, old, new):
    if text.count(old) != 1:
        raise AssertionError('Missing or duplicated approved boundary: ' + old[:100])
    return text.replace(old, new, 1)


def verify_sources():
    for path, expected in BASELINE.items():
        text = (ROOT / path).read_text(encoding='utf-8')
        # Undo exactly the newly reviewed opt-in cosmetic presentation repair
        # before asserting the original historical storage ticker body hash.
        # An extra or altered ticker mutation is still rejected byte-for-byte.
        if path == 'storage/StorageUnit.kt':
            # Reverse only the reviewed numeric group and template render adapter.
            # Preserve the original ticker and cosmetic repair source-blob proof.
            text = once(text, '''        // Numeric refresh is an explicit owner transaction, including occupied
        // output. Check at a bounded cadence instead of preparing copies each tick.
        if ((cache.amount > 0 || (cache.amount == 0 &&
                (!menu.getItemInSlot(inputSlots[0]).isAir() || !menu.getItemInSlot(outputSlots[0]).isAir()))) &&
            cache.numericRefreshCheckDue(System.nanoTime()) && NumericTextureRefreshBridge.isActive()) {
            try {
                if (cache.amount == 0) refreshZeroReserveNumericGroup(menu, cache)
                else refreshNumericGroup(menu, cache)
            } catch (failure: RuntimeException) {
                cache.blockUnverifiedTransfer()
                InfinityExpansion2.instance.logger.log(java.util.logging.Level.SEVERE,
                    "IE2 numeric storage texture group could not be verified at ${menu.location}; " +
                        "no balance was rewritten. Preserve the storage for operator inspection.", failure)
                return
            } catch (failure: LinkageError) {
                cache.blockUnverifiedTransfer()
                InfinityExpansion2.instance.logger.log(java.util.logging.Level.SEVERE,
                    "IE2 numeric storage texture group linkage failure at ${menu.location}; " +
                        "storage transfers are blocked.", failure)
                return
            }
        }

''', '')
            text = once(text, '''    /**
     * Publish one journaled texture-only group on the authoritative owner.
     * Positive reserve and physical buffer quantities remain separate.
     */
    private fun refreshNumericGroup(menu: BlockMenu, cache: StorageCache) {
        val source = cache.itemStack ?: return
        if (source.amount != 1 ||
            (!NumericTextureRefreshBridge.needsRefresh(source) &&
                !NumericTextureRefreshBridge.needsRefresh(menu.getItemInSlot(inputSlots[0])) &&
                !NumericTextureRefreshBridge.needsRefresh(menu.getItemInSlot(outputSlots[0])))) return
        if (!cache.beginNumericRefresh()) return
        try {
            val slots = intArrayOf(ITEM_SLOT, inputSlots[0], outputSlots[0])
            val sourceSnapshot = StorageTemplatePersistence.snapshot(source)
            val balance = cache.amount
            val voidExcess = cache.voidExcess
            fun read(slot: Int): ItemStack? {
                val item = menu.getItemInSlot(slot)
                return if (item.isAir()) null else item
            }
            val before = linkedMapOf<Int, ItemStack?>()
            slots.forEach { slot -> before[slot] = read(slot)?.let(StorageTemplatePersistence::snapshot) }
            val encoded = before[ITEM_SLOT] ?: return
            if (encoded.amount != 1 || !encoded.isDisplayItem() ||
                !encoded.removeDisplayItem().isSimilar(sourceSnapshot)) return

            fun ownsSource(): Boolean =
                cache.ownsNumericRefresh() &&
                    _caches[menu.position] === cache && menu.block.getBlockMenu() === menu &&
                    cache.amount == balance && cache.voidExcess == voidExcess &&
                    cache.itemStack == sourceSnapshot

            if (!ownsSource() || !NumericTextureRefreshBridge.isActive()) return
            val prepared = NumericTextureRefreshBridge.prepareGroup(
                menu.location, slots.map { before[it] }.toTypedArray(), sourceSnapshot, balance
            ) ?: return
            val canonical = prepared[0] ?: return
            val after = linkedMapOf<Int, ItemStack?>()
            slots.forEachIndexed { index, slot ->
                after[slot] = prepared[index + 1]?.takeUnless { it.isAir() }
            }
            StorageTextureSlots.commit(
                before, after,
                { slot -> read(slot) },
                { slot, value -> menu.replaceExistingItem(slot, value ?: ItemStack(Material.AIR)) },
                { value -> StorageTemplatePersistence.snapshot(checkNotNull(value)) },
                { ownsSource() },
                { NumericTextureRefreshBridge.isActive() },
                { menu.markDirty() }
            )
            // The transfer guard remains held until all slot writes and the
            // dirty callback were verified. This setter only replaces identity.
            cache.itemStack = canonical
        } finally {
            cache.finishNumericRefresh()
        }
    }

    /**
     * At zero reserve, physical stock is separate from a nullable cached
     * identity. Never reconstruct the cache from output or credit the ledger.
     */
    private fun refreshZeroReserveNumericGroup(menu: BlockMenu, cache: StorageCache) {
        if (!NumericTextureRefreshBridge.needsRefresh(cache.itemStack) &&
            !NumericTextureRefreshBridge.needsRefresh(menu.getItemInSlot(inputSlots[0])) &&
            !NumericTextureRefreshBridge.needsRefresh(menu.getItemInSlot(outputSlots[0]))) return
        if (!cache.beginZeroReserveNumericRefresh()) return
        try {
            val slots = intArrayOf(ITEM_SLOT, inputSlots[0], outputSlots[0])
            val source = cache.itemStack?.let(StorageTemplatePersistence::snapshot)
            val limit = cache.limit
            val voidExcess = cache.voidExcess
            fun read(slot: Int): ItemStack? {
                val item = menu.getItemInSlot(slot)
                return if (item.isAir()) null else item
            }
            val before = linkedMapOf<Int, ItemStack?>()
            slots.forEach { slot -> before[slot] = read(slot)?.let(StorageTemplatePersistence::snapshot) }

            fun ownsSource(): Boolean =
                cache.ownsNumericRefresh() &&
                    _caches[menu.position] === cache && menu.block.getBlockMenu() === menu &&
                    cache.amount == 0 && cache.limit == limit && cache.voidExcess == voidExcess &&
                    cache.itemStack == source

            if (!ownsSource() || !NumericTextureRefreshBridge.isActive()) return
            val prepared = NumericTextureRefreshBridge.prepareZeroReserveGroup(
                menu.location, slots.map { before[it] }.toTypedArray(), source
            ) ?: return
            val canonical = prepared[0]
            val after = linkedMapOf<Int, ItemStack?>()
            slots.forEachIndexed { index, slot ->
                after[slot] = prepared[index + 1]?.takeUnless { it.isAir() }
            }
            val oldTemplate = before[ITEM_SLOT]
            val newTemplate = after[ITEM_SLOT]
            if (source != canonical || oldTemplate != newTemplate) {
                // Never turn an empty icon or stale private marker into a
                // storage identity; existing matching cache/template only.
                if (source == null || canonical == null || oldTemplate == null || newTemplate == null ||
                    source.amount != 1 || canonical.amount != 1 ||
                    oldTemplate.amount != 1 || newTemplate.amount != 1 ||
                    !oldTemplate.isDisplayItem() || !newTemplate.isDisplayItem() ||
                    !oldTemplate.removeDisplayItem().isSimilar(source) ||
                    !newTemplate.removeDisplayItem().isSimilar(canonical)) return
            }
            StorageTextureSlots.commit(
                before, after,
                { slot -> read(slot) },
                { slot, value -> menu.replaceExistingItem(slot, value ?: ItemStack(Material.AIR)) },
                { value -> StorageTemplatePersistence.snapshot(checkNotNull(value)) },
                { ownsSource() },
                { NumericTextureRefreshBridge.isActive() },
                { menu.markDirty() }
            )
            if (canonical != source) cache.itemStack = canonical
        } finally {
            cache.finishNumericRefresh()
        }
    }

''', '')
            text = once(text, '''                // The private persisted template is not a disposable GUI icon.
                // Keep a verified matching encoded template (including its marker).
                persistTemplate(cache)
''', '''                val item = cache.itemStack!!.toDisplayItem()
                item.amount = 1
                replaceExistingItem(ITEM_SLOT, item)
''')
        if path == 'storage/StorageUnit.kt':
            text = once(text, '''        // Cosmetic reconciliation changes only the private identity template.
        // The separately persisted amount/void ledger is never rewritten here.
        // Both pre- and post-crash templates are proven semantically equivalent;
        // the public physical output slot must already be empty.
        if (cache.amount > 0 && menu.getItemInSlot(outputSlots[0]).isAir()) {
            val canonical = StorageItemPresentation.canonicalIfCosmetic(cache.itemStack)
            if (canonical != null) {
                val original = StorageTemplatePersistence.snapshot(cache.itemStack!!)
                val originalAmount = cache.amount
                try {
                    check(cache.itemStack?.isSimilar(original) == true && cache.amount == originalAmount) {
                        "Storage presentation repair began with an unexpected balance or identity"
                    }
                    menu.repairCosmeticTemplate(original, canonical)
                    check(cache.itemStack?.isSimilar(original) == true && cache.amount == originalAmount) {
                        "Storage presentation repair changed its source identity or balance"
                    }
                    // Commit the in-memory representation only after a verified,
                    // rollback-protected private template write.
                    cache.itemStack = canonical
                } catch (failure: RuntimeException) {
                    cache.itemStack = original
                    cache.blockUnverifiedTransfer()
                    InfinityExpansion2.instance.logger.log(java.util.logging.Level.SEVERE,
                        "Storage cosmetic repair could not be verified at ${menu.location}; " +
                            "the saved balance was not rewritten. Transfers are blocked " +
                            "pending administrator inspection.", failure)
                    return
                }
            }
        }

''', '')
        if path == 'storage/StorageUnit.kt':
            text = once(text, '''        /**
         * Rewrite only the protected ITEM_SLOT after checking that it still
         * contains the exact historical identity. In case of a setter/dirty
         * callback exception, try restoring the old private template. A hard
         * stop may leave either semantically equivalent template, but this
         * method never touches stored_amount or void_excess.
         */
        private fun BlockMenu.repairCosmeticTemplate(original: ItemStack, canonical: ItemStack) {
            check(StorageItemPresentation.matchesRegistered(original, canonical)) {
                "Storage canonical template changed functional identity"
            }
            val existing = getItemInSlot(ITEM_SLOT)
            check(!existing.isAir() && existing.amount == 1 && existing.isDisplayItem() &&
                existing.removeDisplayItem().isSimilar(original)) {
                "Storage private template differs from the historical cached identity"
            }
            // Keep the actual persisted marker byte: toDisplayItem() randomizes it.
            // Re-encoding the old slot makes the rollback precondition fail.
            val previous = StorageTemplatePersistence.snapshot(existing)
            val markerKey = net.guizhanss.infinityexpansion2.utils.constant.Keys.DISPLAY_ITEM
            val markerType = org.bukkit.persistence.PersistentDataType.BYTE
            val marker = checkNotNull(previous.itemMeta?.persistentDataContainer?.get(markerKey, markerType)) {
                "Historical storage display marker has no readable byte value"
            }
            val replacement = StorageTemplatePersistence.snapshot(canonical).toDisplayItem().also { it.amount = 1 }
            // toDisplayItem() generates a new random marker. Preserve the exact
            // historical byte, including across a clean retry after SIGKILL.
            val replacementMeta = checkNotNull(replacement.itemMeta) {
                "Canonical storage display is missing ItemMeta"
            }
            replacementMeta.persistentDataContainer.set(markerKey, markerType, marker)
            check(replacement.setItemMeta(replacementMeta)) {
                "Canonical storage display rejected the preserved marker"
            }
            check(replacement.itemMeta?.persistentDataContainer?.get(markerKey, markerType) == marker) {
                "Canonical storage display changed its historical marker"
            }
            check(previous.removeDisplayItem().isSimilar(original) &&
                replacement.removeDisplayItem().isSimilar(canonical)) {
                "Cosmetic template display encoding changed functional identity"
            }
            StorageTemplatePersistence.updateCosmeticWithRollback(
                previous, replacement,
                { getItemInSlot(ITEM_SLOT) },
                { replaceExistingItem(ITEM_SLOT, it) },
                { markDirty() }
            )
        }

''', '')
        if path == 'storage/StorageUnit.kt':
            # Only the separately reviewed, byte-exact empty-display marker
            # idempotence changes are allowed here. Their PDC marker is
            # randomized on restart; rebuilding an equivalent empty icon can
            # overwrite its persisted byte. Undo each exact edit before
            # checking the unchanged historical storage-body Git blob.
            text = once(text, '''import net.guizhanss.infinityexpansion2.utils.constant.Keys
''', '')
            text = once(text, '''            // A restart creates a fresh random marker for NO_ITEM. Do not
            // replace a verified existing empty display solely for that byte.
            if (!StorageTemplatePersistence.sameEmptyDisplay(item, NO_ITEM, Keys.DISPLAY_ITEM)) {
                menu.addItem(ITEM_SLOT, NO_ITEM)
            }
''', '''            menu.addItem(ITEM_SLOT, NO_ITEM)
''')
            text = once(text, '''                if (!StorageTemplatePersistence.sameEmptyDisplay(getItemInSlot(ITEM_SLOT), NO_ITEM, Keys.DISPLAY_ITEM)) {
                    replaceExistingItem(ITEM_SLOT, NO_ITEM)
                }
''', '''                replaceExistingItem(ITEM_SLOT, NO_ITEM)
''')
        text = restore_lookup(path, text)
        text = once(text, MODERN_IMPORT, '')
        text = once(text, ANNOTATION, '')
        if path.startswith('machines/'):
            addition = '''            // The core's neutral-container overload dispatches here after its block-type check.
            override fun tick(b: Block, item: SlimefunItem, data: SlimefunBlockData) {
                tickBlock(b)
            }

            override fun tick(b: Block, item: SlimefunItem, data: ''' + CONFIG + ''') {
                tickBlock(b)
            }

            private fun tickBlock(b: Block) {'''
            text = once(text, addition, '            override fun tick(b: Block, item: SlimefunItem, data: Config) {')
        elif path.startswith('storage/'):
            text = once(text, '''            override fun tick(b: Block, item: SlimefunItem, data: SlimefunBlockData) {
                tick(b)
            }

''', '')
            text = once(text, 'data: ' + CONFIG + ')', 'data: Config)')
        else:
            text = once(text, '''            override fun tick(b: Block, sfItem: SlimefunItem, data: SlimefunBlockData) {
                // No per-block work; retain the existing uniqueTick-only cadence.
            }

''', '')
            text = once(text, 'config: ' + CONFIG + ')', 'config: CSCoreLibConfig)')
            anchor = 'import io.github.thebusybiscuit.slimefun4.implementation.items.electric.reactors.NetherStarReactor as SlimefunNetherStarReactor\n'
            text = once(text, anchor, anchor + 'import ' + CONFIG + ' as CSCoreLibConfig\n')
        if not path.startswith('sfextension/'):
            anchor = 'import me.mrCookieSlime.Slimefun.Objects.handlers.BlockTicker\n'
            text = once(text, anchor, 'import ' + CONFIG + '\n' + anchor)
        raw = text.encode('utf-8')
        actual = hashlib.sha1(b'blob ' + str(len(raw)).encode('ascii') + b'\0' + raw).hexdigest()
        if actual != expected:
            raise AssertionError(f'{path}: unrelated source drift: {actual} != {expected}')
        print(f'{path}: complete historical body/source preserved ({expected})')


def verify_diagnostics(log):
    diagnostics = set()
    pattern = re.compile(r'^w: .*?/src/main/kotlin/(.+?\.kt):(\d+):\d+ (.+)$')
    for line in Path(log).read_text(encoding='utf-8').splitlines():
        if not line.startswith('w:') or 'deprecat' not in line.lower():
            continue
        if not any('/' + path + ':' in line for path in BASELINE):
            continue
        match = pattern.match(line)
        if match is None:
            raise AssertionError('Unparsed ticker deprecation: ' + line)
        path, row, reason = match.groups()
        source = (Path('src/main/kotlin') / path).read_text(encoding='utf-8').splitlines()
        index = int(row) - 1
        bridge = (index > 0 and source[index - 1].strip().startswith('@Deprecated(')
                  and source[index].strip().startswith('override fun tick(')
                  and CONFIG in source[index])
        if reason == "'class Config : Any' is deprecated. Deprecated in Java." and bridge:
            diagnostics.add((path, row))
        else:
            raise AssertionError('Unexpected ticker deprecation: ' + line)
    if len(diagnostics) > 3:
        raise AssertionError('Additional deprecated compatibility descriptors introduced')
    print(f'{len(diagnostics)} intentional ticker Config descriptor diagnostics remain visible.')


if __name__ == '__main__':
    verify_storage_sources()
    verify_sources()
    if len(sys.argv) == 2:
        verify_storage_diagnostics(sys.argv[1])
        verify_diagnostics(sys.argv[1])
    elif len(sys.argv) != 1:
        raise SystemExit('Usage: verify_ticker_callback_parity.py [compiler-log]')
