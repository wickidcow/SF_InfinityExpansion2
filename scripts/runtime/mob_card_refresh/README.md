# Native Mob Data Card refresh probe

This helper runs the real InfinityExpansion2 registry and refresh implementation on Paper 1.21.11. It checks category icons in both guide entries and crafted output, addon and config category registration, generic and per-mob identities, native carpet-to-armor conversion, stack capacity, typed PDC, custom names/lore/models, idempotence, item identity guards, and the existing modernization path.

The probe **stops its server JVM when finished**. Use only a new isolated test directory. The runner refuses to populate a nonempty directory, binds the server to loopback with a random port, and copies only immutable server assets from the supplied Paper cache. It never uses another server's worlds, player data, or configuration.

Build the candidate first. Then run:

```sh
python scripts/runtime/mob_card_refresh/run.py \
  --runtime /absolute/path/to/new-card-probe \
  --paper-source /absolute/path/to/cached-paper-1.21.11-runtime \
  --core /absolute/path/to/exact-Slimefun.jar \
  --ie2 /absolute/path/to/candidate-InfinityExpansion2.jar \
  --java-home /absolute/path/to/jdk-25 \
  --kotlin-stdlib /absolute/path/to/kotlin-stdlib-2.3.21.jar \
  --kotlin-reflect /absolute/path/to/kotlin-reflect-2.3.21.jar
```

The Paper source directory must contain `server.jar` and its cached `libraries`, `versions`, and `cache` directories. The exact Kotlin 2.3.21 artifacts are seeded into InfinityExpansion2's normal library cache before startup; the candidate JAR and plugin classloader behavior are unchanged.

The runner preserves input SHA-256 hashes, complete console output and the probe result under the new runtime directory. It exits successfully only after a normal JVM stop and a result reporting zero failures. Runtime files are test evidence, not production plugin assets; keep them out of Git.

## Explicit mapped-card qualification (v84)

The release CI additionally runs this probe in a separate disposable runtime with `--model-mapping-probe`. It seeds the owner-reviewed numeric mappings for generic, cow, bee, zombie and wither cards, plus a zero pig mapping and an absent sheep mapping. Real registered guide icons, recipe outputs, infuser registry outputs, native cloning and serialization roundtrips must retain generic crafted identity, variant PDC, all four category carriers, exact model numbers, and extra model component values. The generic mapping is a fallback when no nonzero variant mapping exists. It does not modify old saved cards or production mapping files. This is an explicit mapping fixture using the existing pinned core, not proof of fresh-install defaults, physical infuser ticks, historical live item refresh or Vanilla/Forge resource-pack rendering; those remain coordinated v84 gates.

The CI mapped fixture also seeds a real chest using the checksum-pinned published v2.0.24 JAR, shuts down normally, then replaces only the addon with the candidate and restarts the same world. All 27 slots must retain exact native bytes, including old recipe outputs, old guide variants, owner PDC and unrelated items. This proves a disposable old-to-new restart, not an AlbionMC live-world migration or physical infuser click.

The mapped candidate also creates a registered Mob Data Infuser block and authoritative native database menu. Its actual registered craft-button handler is exercised for six configured/fallback cards: no power, full output, successful exact input/energy consumption, and repeated empty-input rejection. A permissive player-interface proxy is used; this is not a connected-client or resource-pack rendering test.

## Connected inventory click proof

On Paper 1.21.11, CI additionally runs a real offline loopback minecraft-protocol 1.68.0 client, using the locked dependency manifest from exact Galactifun commit 2dba1965dd3b23cde747cd78c1cfad32afa0db86 (no executable Galactifun test source is run). The native plugin opens the actual persisted Infuser menu for a connected player, observes its real InventoryClickEvent, and tests no power, blocked output, successful cow card and repeated empty-input click. Server checks the exact ingredients, charge, generic identity, variant PDC, model and recipe template. This is a protocol interaction test, not visual client rendering or a native connected proof on 26.2/26.3. All existing native phases and historical receipts remain required.

### Combined v84 owner candidate

Retain #93 mapped/historical/connected native fixtures in the #94 storage-owner candidate. Crafted output uses the detached generic-ID write proven by #93, with #94's explicit custom generic override policy (bundled 2303000, zero and equal values allow configured per-mob variants). The direct native negative case temporarily changes only the disposable fixture's in-memory generic mapping, verifies clone/serialization identity and first-float/tail preservation, then restores before registered/connected Infuser checks. This is not a custom-mapping registered recipe restart or graphical render proof. Update the core pin only when the separate zero-reserve API and exact combined candidate are agreed. All existing native and source gates retained; no CI or release initiated.
