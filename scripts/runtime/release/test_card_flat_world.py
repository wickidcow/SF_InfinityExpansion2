import json
from pathlib import Path
import runpy
import tempfile
import unittest


runner = runpy.run_path(str(Path(__file__).resolve().parents[1] / "mob_card_refresh/run.py"))


class CardFlatWorldTest(unittest.TestCase):
    def test_explicit_classic_flat_settings(self):
        settings = json.loads(runner["FLAT_WORLD_SETTINGS"])
        self.assertEqual(settings["biome"], "minecraft:plains")
        self.assertEqual(settings["layers"], [
            {"block": "minecraft:bedrock", "height": 1},
            {"block": "minecraft:dirt", "height": 2},
            {"block": "minecraft:grass_block", "height": 1},
        ])
        self.assertIs(settings["features"], False)
        self.assertIs(settings["lakes"], False)
        self.assertEqual(settings["structure_overrides"], [])
        self.assertNotIn("\n", runner["FLAT_WORLD_SETTINGS"])

    def test_completed_log_rejects_codec_error_even_after_pass(self):
        with tempfile.TemporaryDirectory() as tmp:
            log = Path(tmp) / "console.log"
            check = runner["verify_flat_world_log"]
            for body in ("No key layers in MapLike[{}]\nPASS\n", "PASS\nNo key layers in MapLike[{}]\n"):
                with self.subTest(body=body):
                    log.write_text(body, encoding="utf-8")
                    with self.assertRaisesRegex(RuntimeError, "Flat-world settings rejected"):
                        check(log)
            log.write_text("Done\nPASS\nStopping server\n", encoding="utf-8")
            check(log)

    def test_missing_or_empty_console_fails_closed(self):
        with tempfile.TemporaryDirectory() as tmp:
            log = Path(tmp) / "console.log"
            check = runner["verify_flat_world_log"]
            with self.assertRaisesRegex(RuntimeError, "Missing or empty"):
                check(log)
            log.touch()
            with self.assertRaisesRegex(RuntimeError, "Missing or empty"):
                check(log)
