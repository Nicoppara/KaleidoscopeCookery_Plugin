"""Prepare real Paper 26.3 and 26.4.x and CE libraries for compilation; never start a server."""
import argparse
import hashlib
import json
from pathlib import Path
import shutil
import subprocess
import urllib.request
import zipfile

ROOT = Path(__file__).resolve().parents[1]
WORK = ROOT / ".tmp/paper-patch"
DEST = ROOT / ".tmp/addon-deps"
LIBRARIES = ("byte-buddy-1.18.14-remapped.jar", "byte-buddy-agent-1.18.14-remapped.jar", "snakeyaml-engine-3.1.1-remapped.jar")
OPENER = urllib.request.build_opener(urllib.request.ProxyHandler({}))


def download(url, target, expected):
    if target.is_file() and hashlib.sha256(target.read_bytes()).hexdigest() == expected:
        return
    target.parent.mkdir(parents=True, exist_ok=True)
    request = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0 KaleidoscopeLib-dev"})
    with OPENER.open(request, timeout=60) as response, target.open("wb") as output:
        shutil.copyfileobj(response, output)
    if hashlib.sha256(target.read_bytes()).hexdigest() != expected:
        raise ValueError(f"Checksum mismatch: {target}")


def main():
    parser = argparse.ArgumentParser(__doc__)
    parser.add_argument("--ce-libraries", type=Path, required=True)
    parser.add_argument("--include-26-2", action="store_true", dest="include_26_2")
    parser.add_argument("--java", default="java")
    args = parser.parse_args()
    DEST.mkdir(parents=True, exist_ok=True)
    for name in LIBRARIES:
        candidates = list(args.ce_libraries.rglob(name))
        if len(candidates) != 1:
            raise FileNotFoundError(f"Expected one actual CraftEngine dependency: {name}")
        shutil.copy2(candidates[0], DEST / name)
    if args.include_26_2:
        prepare_paper("26.2", 134, args.java)
    for minecraft, build in (("26.3", 273), ("26.4", 71), ("26.4.1", 91)):
        prepare_paper(minecraft, build, args.java)


def prepare_paper(minecraft, build, java):
    work = WORK if minecraft == "26.3" else ROOT / (".tmp/patch" + minecraft)
    request = urllib.request.Request(f"https://fill.papermc.io/v3/projects/paper/versions/{minecraft}/builds/{build}",
                                     headers={"User-Agent": "KaleidoscopeLib-dev/0.1 (local compilation)"})
    with OPENER.open(request, timeout=30) as response:
        release = json.load(response)["downloads"]["server:default"]
    launcher = ROOT / f".tmp/paper-{minecraft}-{build}.jar"
    download(release["url"], launcher, release["checksums"]["sha256"])
    with zipfile.ZipFile(launcher) as jar:
        vanilla_hash, vanilla_url, vanilla_name = jar.read("META-INF/download-context").decode().strip().split("\t")
        server_hash, version, server_path = jar.read("META-INF/versions.list").decode().strip().split("\t")
    if version != minecraft:
        raise ValueError("Unexpected Paper version: " + version)
    download(vanilla_url, work / "cache" / vanilla_name, vanilla_hash)
    subprocess.run([java, "-Dpaperclip.patchonly=true", "-jar", str(launcher)], cwd=work, check=True)
    server = work / "versions" / server_path
    if hashlib.sha256(server.read_bytes()).hexdigest() != server_hash:
        raise ValueError("Patched Paper server checksum mismatch")
    shutil.copy2(server, DEST / f"paper-server-{minecraft}.jar")
    print(f"Ready: Paper {minecraft} build {build}")


if __name__ == "__main__":
    main()
