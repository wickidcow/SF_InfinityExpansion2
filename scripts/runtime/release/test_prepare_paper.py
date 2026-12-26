"""Keep experimental runtime inputs separate from stable Paper coverage."""
import json
import unittest
from pathlib import Path
from unittest.mock import patch

import prepare_paper as paper


class PaperInputTest(unittest.TestCase):
    def test_stable_versions_never_fall_back_to_prereleases(self):
        beta = {"id": 3, "channel": "BETA"}
        stable = {"id": 2, "channel": "STABLE"}
        for version in ("1.21.11", "26.2", "26.3"):
            with self.subTest(version=version), patch.object(paper, "fetch") as fetch:
                fetch.return_value = json.dumps([beta, stable])
                self.assertEqual(paper.select_build(version), stable)
                fetch.return_value = json.dumps([beta])
                with self.assertRaisesRegex(RuntimeError, "No official stable"):
                    paper.select_build(version)

    def test_beta_requires_exact_build_channel_and_checksum(self):
        def build(number=paper.BETA_BUILD, channel="BETA", sha=paper.BETA_SHA256):
            return {"id": number, "channel": channel,
                    "downloads": {"server:default": {"checksums": {"sha256": sha}}}}

        with patch.object(paper, "fetch", return_value=json.dumps(build())) as fetch:
            self.assertEqual(paper.select_build("26.4.1"), build())
            fetch.assert_called_once_with(
                f"https://fill.papermc.io/v3/projects/paper/versions/26.4.1/builds/{paper.BETA_BUILD}")
            for changed in (build(number=paper.BETA_BUILD + 1), build(channel="ALPHA"), build(sha="0" * 64)):
                fetch.return_value = json.dumps(changed)
                with self.assertRaisesRegex(RuntimeError, "Unexpected Paper beta"):
                    paper.select_build("26.4.1")

    def test_both_compile_lanes_use_the_runtime_beta(self):
        workflows = Path(__file__).resolve().parents[3] / ".github/workflows"
        coordinate = f"{paper.BETA_VERSION}.build.{paper.BETA_BUILD}-beta"
        for workflow in ("ci.yml", "candidate-core-validation.yml"):
            self.assertIn(coordinate, (workflows / workflow).read_text())
