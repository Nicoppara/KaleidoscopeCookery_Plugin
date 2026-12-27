import concurrent.futures as cf, requests, hashlib, json, zipfile, io, time
from pathlib import Path

base = Path(__file__).resolve().parent
cache = base.parent / "build/ports"
cache.mkdir(parents=True, exist_ok=True)
versions = ["1.21." + str(i) for i in range(2, 12)] + ["26.1", "26.1.1", "26.1.2", "26.2", "26.3", "26.4", "26.4.1"]


def fetch(path, url, sha=None):
    if path.exists() and (not sha or hashlib.sha1(path.read_bytes()).hexdigest() == sha):
        return path
    for i in range(4):
        try:
            r = requests.get(url, timeout=50)
            r.raise_for_status()
            if sha and hashlib.sha1(r.content).hexdigest() != sha:
                raise ValueError((url, len(r.content)))
            path.write_bytes(r.content)
            return path
        except Exception as e:
            if i == 3:
                raise
            time.sleep(1)


def download(v):
    d = cache / v
    d.mkdir(exist_ok=True)
    info = next(x for x in manifest["versions"] if x["id"] == v)
    meta = json.loads(fetch(d / "meta.json", info["url"], info["sha1"]).read_bytes())
    if v.startswith("1."):
        fetch(
            d / "inter.jar",
            f"https://maven.fabricmc.net/net/fabricmc/intermediary/{v}/intermediary-{v}-v2.jar",
        )
        a = meta["downloads"]["client_mappings"]
        fetch(d / "moj.txt", a["url"], a["sha1"])
    a = meta["downloads"]["client"]
    fetch(d / "client.jar", a["url"], a["sha1"])
    print(v, "ok", flush=True)


if __name__ == "__main__":
    # Refresh manifests cached before a new release, while retaining offline builds.
    index = cache / "versions.json"
    manifest = json.loads(index.read_bytes()) if index.exists() else {"versions": []}
    if set(versions) - {entry["id"] for entry in manifest["versions"]}:
        latest = fetch(cache / "versions.download", "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json")
        manifest = json.loads(latest.read_bytes())
        latest.replace(index)
    with cf.ThreadPoolExecutor(6) as pool:
        list(pool.map(download, versions))
