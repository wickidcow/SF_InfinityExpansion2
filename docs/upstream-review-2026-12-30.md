# InfinityExpansion2 compatibility review, 30 December 2026

[Scheduled sync 52374043371](https://github.com/wickidcow/SF_InfinityExpansion2/actions/runs/52374043371) stopped on 12 conflicts. The review used fork `9aed0dc9`, [GuizhanCraft upstream ea7802e6](https://github.com/GuizhanCraft/InfinityExpansion2/commit/ea7802e630db5910f84cdcceb69ac116b9f80e5c) and merge base `63b0f59c`. Both the conflict paths and the unmerged index reproduced the saved CI artifact.

## Machine and item behavior

- Applied the missing power diagnostics to energy crafting and timed action machines. Reuse the charge from the admission check. Build the status item only for a viewer through the existing English `GuiItems.noPower` helper. The action interval, required energy, success checks and charge deductions remain unchanged.
- Retained the generator and ticking machine implementations. Both already perform capacity arithmetic with long intermediates and clamp to the integer API. Ticking machines already display the power figures.
- Retained Legacy's mob chamber. It already bounds stack expansion and accounts for accepted output before awarding XP. It also handles the Albion capacity upgrade, explicit card energy mode, historical card appearance, stacked cards and input restrictions. Upstream's unconditional card energy calculation would change server behavior. Keep the existing long charge checks and refusal of unsafe requests.
- Kept the existing English GUI helper and language file together. Adding the second helper would also introduce a separate set of localization keys. No storage codec, drop table, recipe, item ID or data migration changed.

## Build and distribution

Keep the Legacy compile matrix, checksum-pinned Gradle wrapper, Kotlin toolchain, shaded dependencies and release controls. Upstream's separate Maven publication, preview artifact and Guizhan Resources workflows do not distribute this fork. Retain the fork's CI, README and maintenance instructions. The additional local tool ignores are compatible. Build and dependency revisions can be tested separately against the full supported matrix.
