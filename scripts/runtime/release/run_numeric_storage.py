#!/usr/bin/env python3
"""Test the exact core/IE2 pair in a new three-boot native Paper storage fixture."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import zipfile

from run import run_process
from numeric_phase_validation import FLAT_WORLD_SETTINGS, verify_numeric_phase


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ("runtime", "paper-source", "core", "ie2", "java-home", "kotlin-stdlib", "kotlin-reflect"):
        parser.add_argument("--" + name, type=Path, required=True)
    parser.add_argument("--timeout", type=int, default=300)
    args = parser.parse_args()
    runtime = args.runtime.resolve()
    if runtime.exists() and any(runtime.iterdir()):
        parser.error("Numeric storage probe requires a new disposable runtime")
    runtime.mkdir(parents=True, exist_ok=True)
    for name in ("server.jar", "libraries", "versions", "cache"):
        source = args.paper_source / name
        if source.is_dir():
            shutil.copytree(source, runtime / name)
        elif source.is_file():
            shutil.copy2(source, runtime / name)
        elif name == "server.jar":
            parser.error("Missing prepared Paper server")
    for artifact, name in ((args.kotlin_stdlib, "kotlin-stdlib"), (args.kotlin_reflect, "kotlin-reflect")):
        target = runtime / "libraries/org/jetbrains/kotlin" / name / "2.3.21" / (name + "-2.3.21.jar")
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(artifact, target)
    plugins = runtime / "plugins"
    plugins.mkdir()
    shutil.copy2(args.core, plugins / "Slimefun.jar")
    shutil.copy2(args.ie2, plugins / "InfinityExpansion2.jar")
    data = plugins / "Slimefun"
    data.mkdir()
    (data / "item-models.yml").write_text("STEEL_INGOT: 0\nIE_ENDER_ESSENCE: 0\n", encoding="utf-8")
    (data / "configSFLAddons.yml").write_text(
        "resource-pack:\n  enabled: false\n  ownership-mode: external\n", encoding="utf-8")
    (runtime / "eula.txt").write_text("eula=true\n", encoding="utf-8")
    (runtime / "server.properties").write_text(
        "server-ip=127.0.0.1\nserver-port=0\nonline-mode=false\nenforce-secure-profile=false\n"
        "level-type=minecraft:flat\n"
        f"generator-settings={FLAT_WORLD_SETTINGS}\n"
        "generate-structures=false\nview-distance=2\nsimulation-distance=2\n"
        "spawn-protection=0\nmax-tick-time=120000\nenable-rcon=false\nenable-query=false\nenable-status=false\n",
        encoding="utf-8")
    source = Path(__file__).with_name("NativeNumericStorageProbe.java")
    classes = runtime / "numeric-classes"
    classes.mkdir()
    jars = list((runtime / "libraries").rglob("*.jar"))
    jars += [args.core.resolve(), args.ie2.resolve(), args.kotlin_stdlib.resolve()]
    arguments = ["--release", "21", "-cp", os.pathsep.join(map(str, jars)),
                 "-d", str(classes), str(source)]
    argfile = runtime / "numeric-javac.args"
    argfile.write_text("\n".join(json.dumps(argument) for argument in arguments), encoding="utf-8")
    subprocess.run([str(args.java_home / "bin/javac"), "@" + str(argfile)], check=True)
    with zipfile.ZipFile(plugins / "NativeNumericStorageProbe.jar", "w", zipfile.ZIP_DEFLATED) as jar:
        for compiled in classes.rglob("*.class"):
            jar.write(compiled, compiled.relative_to(classes))
        jar.writestr("plugin.yml", 'name: NativeNumericStorageProbe\nversion: 1.0\n'
                     'main: verification.NativeNumericStorageProbe\napi-version: "1.21"\n'
                     'depend: [Slimefun, InfinityExpansion2]\n')
    evidence = {name: hashlib.sha256(path.read_bytes()).hexdigest() for name, path in {
        "core": args.core, "ie2": args.ie2, "server": runtime / "server.jar", "probe": source}.items()}
    evidence["phases"] = {}
    for phase in ("seed", "apply", "verify"):
        result = plugins / "NativeNumericStorageProbe" / ("results-" + phase + ".txt")
        if result.exists():
            raise AssertionError("Refusing stale fixture result: " + str(result))
        command = [str(args.java_home / "bin/java"), "-Xms256M", "-Xmx1G", "-XX:ActiveProcessorCount=2",
                   "-Dterminal.jline=false", "-Dterminal.ansi=false", "-Die2.numeric.probe=disposable",
                   "-Die2.numeric.phase=" + phase, "-jar", "server.jar", "--nogui"]
        log = runtime / ("numeric-" + phase + ".log")
        run_process(command, runtime, log, args.timeout)
        if not result.exists():
            print("\n".join(log.read_text(errors="replace").splitlines()[-100:]))
            raise AssertionError("Numeric storage probe produced no result: " + phase)
        report = result.read_text()
        print(report, flush=True)
        verify_numeric_phase(log, report, phase)
        evidence["phases"][phase] = report
    evidence["result"] = "PASS"
    (runtime / "numeric-evidence.json").write_text(json.dumps(evidence, indent=2) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
