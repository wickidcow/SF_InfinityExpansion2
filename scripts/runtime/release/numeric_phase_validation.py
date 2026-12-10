"""Strict evidence checks for ordinary numeric-storage fixture boots."""
import json
import re
from pathlib import Path

FLAT_WORLD_SETTINGS = json.dumps({
    "biome": "minecraft:plains",
    "layers": [
        {"block": "minecraft:bedrock", "height": 1},
        {"block": "minecraft:dirt", "height": 2},
        {"block": "minecraft:grass_block", "height": 1},
    ],
    "features": False,
    "lakes": False,
    "structure_overrides": [],
}, separators=(",", ":"))


def verify_numeric_phase(log: Path, report: str, phase: str) -> None:
    if phase not in ("seed", "apply", "verify"):
        raise AssertionError("Unexpected numeric storage phase: " + phase)
    expected = (f"PASS {phase}: native IE2 numeric occupied-output migration, positive and zero reserve, "
                "marker, foreign input, custom models and restart\nfailures: 0")
    if report.rstrip("\n") != expected:
        raise AssertionError("Invalid or ambiguous numeric storage report: " + phase)
    if not log.is_file() or not log.stat().st_size:
        raise AssertionError("Missing numeric storage console: " + phase)
    console = log.read_text(encoding="utf-8", errors="replace")
    critical = re.compile(r"(?:[ /]|\[)(?:ERROR|FATAL)\]|No key layers in MapLike|"
                          r"watchdog|off[- ]main.*POI|POI.*off[- ]main", re.IGNORECASE)
    for line in console.splitlines():
        if critical.search(line):
            raise AssertionError(f"Numeric storage console failure ({phase}): {line}")
    ready = re.search(r"\bDone \(", console)
    stopped = re.search(r"\bStopping server\b", console)
    if not ready or not stopped or ready.start() >= stopped.start():
        raise AssertionError("Missing ordered numeric storage startup/shutdown: " + phase)
