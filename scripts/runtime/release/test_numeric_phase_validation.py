import json
from pathlib import Path
import tempfile
import unittest

from numeric_phase_validation import FLAT_WORLD_SETTINGS, verify_numeric_phase


class NumericPhaseValidationTest(unittest.TestCase):
    def setUp(self):
        self.directory = tempfile.TemporaryDirectory()
        self.addCleanup(self.directory.cleanup)
        self.log = Path(self.directory.name) / "console.log"
        self.clean = '[12:00:00 INFO]: Done (4.0s)!\n[12:00:01 INFO]: Stopping server\n'
        self.report = ('PASS seed: native IE2 numeric occupied-output migration, positive and zero reserve, '
                       'marker, foreign input, custom models and restart\nfailures: 0\n')
        self.log.write_text(self.clean)

    def test_clean_three_phases(self):
        for phase in ("seed", "apply", "verify"):
            with self.subTest(phase=phase):
                verify_numeric_phase(self.log, self.report.replace("PASS seed:", "PASS " + phase + ":"), phase)

    def test_rejects_ambiguous_or_wrong_reports(self):
        for report in (self.report * 2, self.report.replace("0\n", "01\n"),
                       self.report + "FAIL seed: unexpected\n", self.report.replace("seed", "apply"), ""):
            with self.subTest(report=report), self.assertRaises(AssertionError):
                verify_numeric_phase(self.log, report, "seed")

    def test_rejects_critical_console_even_after_pass(self):
        for line in ("[Server thread/ERROR]: broken", "[12:00:01 ERROR]: broken", "[FATAL] broken",
                     "No key layers in MapLike", "Watchdog detected stall", "POI accessed off-main thread"):
            with self.subTest(line=line), self.assertRaises(AssertionError):
                self.log.write_text(self.clean + line + "\n")
                verify_numeric_phase(self.log, self.report, "seed")

    def test_rejects_missing_or_disordered_shutdown(self):
        for log in ("", "Done (1s)", "Stopping server", "Stopping server\nDone (1s)"):
            with self.subTest(log=log), self.assertRaises(AssertionError):
                self.log.write_text(log)
                verify_numeric_phase(self.log, self.report, "seed")
        self.log.unlink()
        with self.assertRaises(AssertionError):
            verify_numeric_phase(self.log, self.report, "seed")

    def test_exact_flat_layers(self):
        settings = json.loads(FLAT_WORLD_SETTINGS)
        self.assertEqual(settings["layers"], [
            {"block": "minecraft:bedrock", "height": 1},
            {"block": "minecraft:dirt", "height": 2},
            {"block": "minecraft:grass_block", "height": 1}])
        self.assertEqual(settings["structure_overrides"], [])
        self.assertFalse(settings["features"])
        self.assertFalse(settings["lakes"])
