"""Cross-plugin conservation on a fresh Paper world, including a 2.0.26 to 2.0.27 to candidate upgrade."""
from pathlib import Path
import hashlib
import os
import shutil
import subprocess
import zipfile

NETWORKS_REV = "2ff3482b9b2766c594d1180378cf09a12ea4c2a6"


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def fetch(path, url, expected):
    if path.exists() or path.is_symlink():
        raise FileExistsError(path)
    subprocess.run(["curl", "-fsSL", "--proto", "=https", "--proto-redir", "=https",
                    "--retry", "3", "--max-time", "180", "-o", str(path), url], check=True)
    if digest(path) != expected:
        raise ValueError(f"Unexpected SHA-256 for {path.name}")


def verify(args, runtime, run_process):
    work = runtime / "transport"
    work.mkdir(exist_ok=False)
    for name in ("libraries", "versions", "cache"):
        if (runtime / name).is_dir():
            shutil.copytree(runtime / name, work / name)
    for name in ("server.jar", "server.properties", "eula.txt"):
        shutil.copy2(runtime / name, work / name)
    plugins = work / "plugins"
    (plugins / "bStats").mkdir(parents=True)
    (plugins / "bStats/config.yml").write_text("enabled: false\n")
    shutil.copy2(args.core, plugins / "Slimefun.jar")
    networks = plugins / "Networks.jar"
    old = work / "old-ie2.jar"
    prior = work / "prior-ie2.jar"
    topology = work / "PairedIE2Topology.java"
    fetch(networks, "https://github.com/wickidcow/SF_NetworksExp/releases/download/v1.0.78/SF_Networks1.0.78.jar",
          "6b28f048d1db2f2c93939052c3c5eef2e4c786fbaf585df906d61bd0aa60cfd4")
    fetch(old, "https://github.com/wickidcow/SF_InfinityExpansion2/releases/download/v2.0.26/SF_InfinityExpansion2.0.26.jar",
          "9a2928670a0b23d8e22ed5014a20598eea5f6794a22d18fd7e26a3c3cdfee072")
    fetch(prior, "https://github.com/wickidcow/SF_InfinityExpansion2/releases/download/v2.0.27/SF_InfinityExpansion2.0.27.jar",
          "6d4db6a4c5433630fbfebb658cf8cf578e27c5245a5c5325312c33a344036c48")
    fetch(topology, f"https://raw.githubusercontent.com/wickidcow/SF_NetworksExp/{NETWORKS_REV}/tests/runtime/PairedIE2Topology.java",
          "7bc088959a5a27d85e87f7dfd2ed632c7f5196ebd4a768aa427e8be478f86cb0")
    source = Path(__file__).with_name("StorageTransportProbe.java").resolve()
    classes = work / "classes"
    classes.mkdir()
    java = args.java_home.resolve() / "bin"
    jars = [args.core.resolve(), args.ie2.resolve(), networks, *sorted((work / "libraries").rglob("*.jar"))]
    subprocess.run([str(java / "javac"), "--release", "21", "-proc:none", "-cp", os.pathsep.join(map(str, jars)),
                    "-d", str(classes), str(source), str(topology)], check=True)
    with zipfile.ZipFile(plugins / "StorageTransportProbe.jar", "w") as jar:
        for compiled in classes.rglob("*.class"):
            jar.write(compiled, compiled.relative_to(classes))
        jar.writestr("plugin.yml", "name: StorageTransportProbe\nversion: 1.0\napi-version: '1.21'\n"
                     "main: networksprobe.StorageTransportProbe\ndepend: [Slimefun, Networks, InfinityExpansion2]\n")
    evidence = {"prior": digest(old), "candidate": digest(args.ie2), "core": digest(args.core),
                "networks": digest(networks), "probe": digest(source), "topology": digest(topology)}
    active = plugins / "InfinityExpansion2.jar"
    evidence["previous_release_sha256"] = digest(prior)
    for phase, expected in (("seed", old), ("previous", prior), ("upgrade", args.ie2), ("verify", args.ie2)):
        if phase == "upgrade":
            config = plugins / "InfinityExpansion2/config.yml"
            original = config.read_text()
            assert "enable-signs: false" in original and "sign-update-interval: 20" in original
            config.write_text(original.replace("enable-signs: false", "enable-signs: true")
                              .replace("sign-update-interval: 20", "sign-update-interval: 1"))
        shutil.copy2(expected, active)
        receipt = plugins / f"transport-{phase}.txt"
        if receipt.exists() or digest(active) != digest(expected):
            raise AssertionError(f"Unexpected inputs at {phase}")
        log = runtime / f"transport-{phase}.log"
        cmd = [str(java / "java"), "-Xms256M", "-Xmx2G", "-Dnetworks.paired.probe=disposable",
               "-Dterminal.jline=false", "-Dterminal.ansi=false", f"-Die2.transport.phase={phase}",
               "-jar", "server.jar", "--nogui"]
        run_process(cmd, work, log, args.timeout)
        if not receipt.is_file() or receipt.read_text().strip() != "PASS " + phase:
            print("\n".join(log.read_text(errors="replace").splitlines()[-120:]))
            raise AssertionError(f"Cargo and Networks storage failure during {phase}")
        evidence[phase] = receipt.read_text().strip()
        print(f"PASS Cargo and Networks {phase} with IE2 {digest(active)}", flush=True)
    return evidence
