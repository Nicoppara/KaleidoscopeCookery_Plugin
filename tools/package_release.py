"""Assemble a versioned release directory from verified Gradle archives."""
import argparse
import hashlib
from collections import defaultdict
from io import BytesIO
from pathlib import Path
import shutil
from tempfile import TemporaryDirectory
from zipfile import ZipFile, ZIP_DEFLATED

from release_version import VERSION

ROOT = Path(__file__).resolve().parents[1]


def check_zip(path):
    with ZipFile(path) as archive:
        bad = archive.testzip()
        if bad or len(set(archive.namelist())) != len(archive.namelist()):
            raise ValueError(f"Invalid or duplicate entry in {path}: {bad}")


def package(output):
    if output.exists():
        raise FileExistsError(f"Choose an unused output directory: {output}")
    output.parent.mkdir(parents=True, exist_ok=True)
    dist = ROOT / "build/distributions"
    clients = ROOT / "client/effect-hud/build/distributions"
    with TemporaryDirectory(dir=output.parent) as temp:
        stage = Path(temp) / "release"
        stage.mkdir()
        with ZipFile(dist / f"KaleidoscopeLib-modules-{VERSION}.zip") as bundle, ZipFile(dist / "Kaleidoscope-CE.zip") as ce:
            lib = f"KaleidoscopeLib-{VERSION}.jar"
            host = stage / lib
            host.write_bytes(bundle.read("plugins/" + lib))
            with ZipFile(host) as jar:
                if f"version: '{VERSION}'" not in jar.read("plugin.yml").decode("utf8"):
                    raise ValueError("Host version mismatch")
            packs = defaultdict(list)
            for name in ce.namelist():
                if not name.startswith("plugins/CraftEngine/resources/"):
                    raise ValueError(name)
                packs[name.split("/")[3]].append(name)
            modules = [n for n in bundle.namelist()
                       if n.startswith("plugins/KaleidoscopeLib/modules/") and n.endswith(".jar")]
            if not modules:
                raise ValueError("No modules")
            for name in modules:
                data = bundle.read(name)
                with ZipFile(BytesIO(data)) as jar:
                    lines = jar.read("kaleidoscope-module.properties").decode("utf8").splitlines()
                    meta = dict(line.split("=", 1) for line in lines if "=" in line)
                    if meta["version"] != VERSION or not name.endswith(f"-{VERSION}.jar") or jar.testzip():
                        raise ValueError(name)
                namespace = meta["namespace"]
                files = packs.pop(namespace)
                if not any(n.endswith("/pack.yml") for n in files):
                    raise ValueError(f"Missing pack.yml for {namespace}")
                filename = Path(name).stem + "-CE.zip"
                with ZipFile(stage / filename, "w", ZIP_DEFLATED) as module:
                    module.writestr(name, data)
                    for entry in files:
                        module.writestr(entry, ce.read(entry))
            if packs:
                raise ValueError(f"Unmatched packs: {list(packs)}")
        for loader in ("fabric", "forge", "neoforge"):
            filename = f"KaleidoscopeEffectHud-{VERSION}-{loader}.zip"
            with ZipFile(clients / filename) as archive:
                jars = [n for n in archive.namelist() if n.endswith(".jar")]
                if not jars or any(f"-{VERSION}-{loader}-mc" not in n for n in jars):
                    raise ValueError(filename)
            shutil.copyfile(clients / filename, stage / filename)
        for path in stage.iterdir():
            check_zip(path)
        if len(modules) != 7 or len(list(stage.iterdir())) != 11:
            raise ValueError("Expected Lib, seven module packs and three loader archives")
        checksums = "".join(f"{hashlib.sha256(path.read_bytes()).hexdigest()}  {path.name}\n"
                            for path in sorted(stage.iterdir()))
        (stage / "SHA256SUMS.txt").write_bytes(checksums.encode("ascii"))
        stage.rename(output)
    print(output.resolve())


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", type=Path, default=ROOT / "build" / f"Kaleidoscope-{VERSION}")
    package(parser.parse_args().output)
