"""Prepare exact compile-only dependencies and NMS inputs for the migrated kitchen.
Uses existing Gradle/Maven caches first; downloads only missing public libraries.
"""
import os
import argparse
from pathlib import Path
import shutil
import urllib.request

ROOT = Path(__file__).resolve().parents[1]
DEST = ROOT / ".tmp/cookery-deps"
GRADLE = Path(os.environ.get("GRADLE_USER_HOME", str(Path.home() / ".gradle")))
MAVENS = [GRADLE / ".m2/repository", Path.home() / ".m2/repository"]
LIBRARIES = {
    "net.momirealms:craft-engine-nms-helper-mojmap:1.0.234": "https://repo.momirealms.net/releases",
    "net.momirealms:craft-engine-nms-helper:1.0.234": "https://repo.momirealms.net/releases",
    "net.momirealms:sparrow-util:0.112": "https://repo.momirealms.net/releases",
    "net.momirealms:sparrow-nbt:0.18.8": "https://repo.momirealms.net/releases",
    "net.momirealms:sparrow-nbt-legacy-codec:0.18.8": "https://repo.momirealms.net/releases",
    "net.momirealms:sparrow-nbt-codec:0.18.4": "https://repo.momirealms.net/releases",
    "net.momirealms:sparrow-nbt-adventure:0.18.4": "https://repo.momirealms.net/releases",
    "net.momirealms:sparrow-heart:0.69": "https://repo.momirealms.net/releases",
    "net.momirealms:sparrow-metadata:1.13": "https://repo.momirealms.net/releases",
    "net.momirealms:sparrow-reflection:0.31": "https://repo.momirealms.net/releases",
    "me.clip:placeholderapi:2.11.6": "https://repo.extendedclip.com/releases",
    "com.frengor:ultimateadvancementapi:2.8.1": "https://nexus.frengor.com/repository/public",
}
NMS = {"v1_21_R2":"1.21.3", "v1_21_R3":"1.21.4", "v1_21_R4":"1.21.5",
       "v1_21_R5":"1.21.8", "v1_21_R6":"1.21.10", "v1_21_R7":"1.21.11", "v26_1_R1":"26.1", "v26_2_R1":"26.2"}

def main():
    parser = argparse.ArgumentParser(__doc__)
    parser.add_argument('--ultimate-api-jar', type=Path, help='Existing compatible UltimateAdvancementAPI JAR to use for compilation')
    args = parser.parse_args()
    DEST.mkdir(parents=True, exist_ok=True)
    opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))
    for coordinate, repo in LIBRARIES.items():
        group, artifact, version = coordinate.split(":")
        filename = f"{artifact}-{version}.jar"
        if artifact == 'ultimateadvancementapi' and args.ultimate_api_jar:
            shutil.copy2(args.ultimate_api_jar, DEST / args.ultimate_api_jar.name)
            continue
        target = DEST / filename
        if target.exists(): continue
        cached = list((GRADLE / "caches/modules-2/files-2.1" / group / artifact / version).glob(f"*/{filename}"))
        if cached: shutil.copy2(cached[0], target)
        else:
            url = f"{repo}/{group.replace('.', '/')}/{artifact}/{version}/{filename}"
            with opener.open(url, timeout=60) as response: target.write_bytes(response.read())
        print(filename, flush=True)
    # CodeMC provides the exact Mojang-named inputs for all gameplay adapters.
    from prepare_nms_dependencies import VERSIONS, prepare
    codemc = ROOT / ".tmp/nms-codemc"
    codemc.mkdir(parents=True, exist_ok=True)
    nmsdir = DEST / "nms"
    nmsdir.mkdir(exist_ok=True)
    for name, version in NMS.items():
        target = nmsdir / (name + ".jar")
        if target.exists(): continue
        prepare(name, VERSIONS[name], codemc)
        shutil.copy2(codemc / (name + ".jar"), target)
        print(name, flush=True)

if __name__ == "__main__": main()
