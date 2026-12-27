"""Download exact CodeMC NMS snapshots used by the independently compiled adapters."""
import argparse
from concurrent.futures import ThreadPoolExecutor
import hashlib
import json
from pathlib import Path
import urllib.request
import xml.etree.ElementTree as ET
import zipfile

ROOT = Path(__file__).resolve().parents[1]
REPOSITORY = "https://repo.codemc.io/repository/nms"
VERSIONS = {
    "v1_21_R2": "1.21.3", "v1_21_R3": "1.21.4",
    "v1_21_R4": "1.21.5", "v1_21_R5": "1.21.8", "v1_21_R6": "1.21.10",
    "v1_21_R7": "1.21.11", "v26_1_R1": "26.1", "v26_2_R1": "26.2", "v26_3": "26.3",
}
OPENER = urllib.request.build_opener(urllib.request.ProxyHandler({}))


def read(url):
    request = urllib.request.Request(url, headers={"User-Agent": "KaleidoscopeLib-build/0.1"})
    with OPENER.open(request, timeout=60) as response:
        return response.read()


def prepare(revision, version, destination):
    base = f"{REPOSITORY}/org/spigotmc/spigot/{version}-R0.1-SNAPSHOT"
    classifier = "remapped-mojang" if version.startswith("1.") else ""
    metadata = ET.fromstring(read(f"{base}/maven-metadata.xml"))
    matches = [node.findtext("value") for node in metadata.findall(".//snapshotVersion")
               if node.findtext("extension") == "jar" and node.findtext("classifier", "") == classifier]
    if len(matches) != 1:
        raise ValueError(f"Expected one exact NMS snapshot: {version}/{classifier}")
    artifact = "spigot-" + matches[0] + ("-" + classifier if classifier else "") + ".jar"
    url = f"{base}/{artifact}"
    expected = read(url + ".sha1").decode("ascii").strip().split()[0].lower()
    target = destination / (revision + ".jar")
    data = target.read_bytes() if target.exists() else b""
    if hashlib.sha1(data).hexdigest() != expected:
        data = read(url)
        if hashlib.sha1(data).hexdigest() != expected:
            raise ValueError(f"CodeMC checksum mismatch: {revision}")
        temporary = target.with_suffix(".jar.part")
        temporary.write_bytes(data)
        temporary.replace(target)
    with zipfile.ZipFile(target) as jar:
        if "net/minecraft/server/level/ServerPlayer.class" not in jar.namelist():
            raise ValueError(f"Not a Mojang named server: {target}")
    result = {"minecraft": version, "snapshot": matches[0], "classifier": classifier,
              "url": url, "sha1": expected, "sha256": hashlib.sha256(data).hexdigest()}
    print(f"{revision}: {matches[0]} ({len(data)} bytes)", flush=True)
    return revision, result


def main():
    parser = argparse.ArgumentParser(__doc__)
    parser.add_argument("--directory", type=Path, default=ROOT / ".tmp/nms-codemc")
    parser.add_argument("--versions", nargs="*", choices=VERSIONS, default=list(VERSIONS))
    args = parser.parse_args()
    args.directory.mkdir(parents=True, exist_ok=True)
    with ThreadPoolExecutor(max_workers=4) as pool:
        results = dict(pool.map(lambda revision: prepare(revision, VERSIONS[revision], args.directory), args.versions))
    manifest = args.directory / "manifest.json"
    prior = json.loads(manifest.read_text("utf8")) if manifest.exists() else {}
    prior.update(results)
    manifest.write_text(json.dumps(prior, indent=2, sort_keys=True) + "\n", encoding="utf8")


if __name__ == "__main__":
    main()
