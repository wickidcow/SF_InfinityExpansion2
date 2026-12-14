#!/usr/bin/env python3
"""Adversarial source-guard tests for exact IE2 storage-ticker parity.

These tests NEVER update inventories or world data. They verify that the
minimal three-edit restoration still compares the real StorageUnit against
the original retained historical Git blob. A changed number, owner or output
path must fail; neither new comments nor a weakened marker check count as
approved changes.
"""
from pathlib import Path
from unittest import TestCase
from unittest.mock import patch
import sys

# Both direct module and unittest discovery use the exact repository scripts.
sys.path.insert(0, str(Path(__file__).resolve().parent))
import verify_ticker_callback_parity as parity

TARGET = parity.ROOT / "storage/StorageUnit.kt"
REAL_READ_TEXT = Path.read_text


class StorageTickerParityTest(TestCase):
    @classmethod
    def setUpClass(cls):
        cls.existing = TARGET.read_text(encoding="utf-8")

    def verify_mutation(self, old, new, expected_error):
        self.assertEqual(self.existing.count(old), 1, old[:110])
        mutated = self.existing.replace(old, new, 1)

        def read_text(path, *args, **kwargs):
            if path == TARGET:
                return mutated
            return REAL_READ_TEXT(path, *args, **kwargs)

        with patch.object(Path, "read_text", new=read_text):
            with self.assertRaisesRegex(AssertionError, expected_error):
                parity.verify_sources()

    def test_exact_historical_ticker_body_restores(self):
        parity.verify_sources()

    def test_changed_storage_amount_is_never_approved(self):
        self.verify_mutation(
            "cache.amount -= decreaseAmount",
            "cache.amount += decreaseAmount",
            "unrelated source drift",
        )

    def test_replaced_empty_load_guard_is_refused(self):
        self.verify_mutation(
            "!StorageTemplatePersistence.sameEmptyDisplay(item, NO_ITEM, Keys.DISPLAY_ITEM)",
            "true",
            "Missing or duplicated approved boundary",
        )

    def test_replaced_empty_gui_guard_is_refused(self):
        self.verify_mutation(
            "!StorageTemplatePersistence.sameEmptyDisplay(getItemInSlot(ITEM_SLOT), NO_ITEM, Keys.DISPLAY_ITEM)",
            "true",
            "Missing or duplicated approved boundary",
        )

    def test_changed_display_marker_namespace_is_refused(self):
        self.verify_mutation(
            "import net.guizhanss.infinityexpansion2.utils.constant.Keys",
            "import net.guizhanss.infinityexpansion2.utils.constant.NotReviewedKeys",
            "Missing or duplicated approved boundary",
        )

    def test_removed_marker_comment_is_refused_by_exact_baseline(self):
        self.verify_mutation(
            "// A restart creates a fresh random marker for NO_ITEM. Do not",
            "// Permit an unreviewed replacement of the empty slot.",
            "Missing or duplicated approved boundary",
        )

    def test_hidden_extra_ticker_mutation_is_refused(self):
        self.verify_mutation(
            "if (cache.amount > 0 && cache.itemStack != null) {",
            "if (cache.amount >= 0 && cache.itemStack != null) {",
            "unrelated source drift",
        )


if __name__ == "__main__":
    import unittest
    unittest.main()
