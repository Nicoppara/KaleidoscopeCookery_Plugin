"""Check the bridge's exact public symbols in official CE JARs without executing CE.

Usage: python tools/check_ce_api.py --directory .tmp/ce-api --download
The cache is local to this project. No CE code is copied into the implementation.
"""
import argparse
import hashlib
import json
from pathlib import Path
import urllib.request
import zipfile

VERSIONS = ["26.5", "26.5.3", "26.6.4", "26.7.4", "26.8.2", "26.9", "26.9.1", "26.10", "26.11", "26.12", "26.12.1"]
ROOT = "https://repo.momirealms.net/releases/net/momirealms"
PREFIX = "net/momirealms/craftengine/"


class ClassFile:
    def __init__(self, data):
        self.data, self.offset = data, 0
        if self.number(4) != 0xCAFEBABE:
            raise ValueError("Not a class file")
        self.number(2)
        self.major = self.number(2)
        self.pool = [None] * self.number(2)
        index = 1
        while index < len(self.pool):
            tag = self.number(1)
            if tag == 1:
                size = self.number(2)
                self.pool[index] = self.data[self.offset:self.offset + size].decode("utf-8", errors="replace")
                self.offset += size
            elif tag in (7, 8, 16, 19, 20):
                self.pool[index] = self.number(2)
            elif tag in (3, 4, 9, 10, 11, 12, 17, 18):
                self.offset += 4
            elif tag in (5, 6):
                self.offset += 8
                index += 1
            elif tag == 15:
                self.offset += 3
            else:
                raise ValueError(f"Unknown constant-pool tag {tag}")
            index += 1
        self.number(2)
        self.name = self.class_name(self.number(2))
        self.parent = self.class_name(self.number(2))
        self.interfaces = [self.class_name(self.number(2)) for _ in range(self.number(2))]
        self.members()  # fields
        self.methods = self.members()

    def number(self, size):
        value = int.from_bytes(self.data[self.offset:self.offset + size], "big")
        self.offset += size
        return value

    def class_name(self, index):
        return None if not index else self.pool[self.pool[index]]

    def members(self):
        values = {}
        for _ in range(self.number(2)):
            flags, name, descriptor = self.number(2), self.pool[self.number(2)], self.pool[self.number(2)]
            values[(name, descriptor)] = flags
            for _ in range(self.number(2)):
                self.number(2)
                length = self.number(4)
                self.offset += length
        return values


def check(version, paths):
    files = {}
    for path in paths:
        with zipfile.ZipFile(path) as jar:
            for name in jar.namelist():
                if name.startswith(PREFIX) and name.endswith(".class"):
                    files[name[:-6]] = jar.read(name)
    parsed = {}

    def load(name):
        if name not in parsed:
            parsed[name] = ClassFile(files[name])
        return parsed[name]

    checked = []

    def method(owner, name, params, static=False, returns=None):
        value = load(owner)
        for (n, descriptor), flags in value.methods.items():
            if n == name and descriptor.startswith(params) and flags & 1 and bool(flags & 8) == static:
                if returns is not None and descriptor != params + returns:
                    continue
                checked.append(owner + "." + name + descriptor)
                return descriptor[len(params):]
        for parent in [value.parent] + value.interfaces:
            if parent in files:
                try:
                    return method(parent, name, params, static, returns)
                except AssertionError:
                    pass
        raise AssertionError(f"Missing public {'static ' if static else ''}{owner}.{name}{params}")

    key, items, engine = (PREFIX + path for path in ["core/util/Key", "bukkit/api/CraftEngineItems", "core/plugin/CraftEngine"])
    method(key, "of", "(Ljava/lang/String;)", True, "L" + key + ";")
    method(key, "asString", "()", returns="Ljava/lang/String;")
    definition = method(items, "byId", "(L" + key + ";)", True)[1:-1]
    builder = "buildBukkitItem"
    method(definition, builder, "()", returns="Lorg/bukkit/inventory/ItemStack;")
    method(items, "getCustomItemId", "(Lorg/bukkit/inventory/ItemStack;)", True, "L" + key + ";")
    method(items, "loadedItems", "()", True, "Ljava/util/Map;")
    method(engine, "instance", "()", True, "L" + engine + ";")
    method(engine, "isReloading", "()", returns="Z")
    if int(version.split(".")[1]) >= 8:
        method(engine, "isFullyLoaded", "()", returns="Z")
    reload_event = PREFIX + "bukkit/api/event/CraftEngineReloadEvent"
    load(reload_event)
    return {"version": version, "status": "symbols-verified", "builder": builder,
            "fully_loaded_flag": ("isFullyLoaded", "()Z") in load(engine).methods,
            "symbols": checked, "sha256": {p.name: hashlib.sha256(p.read_bytes()).hexdigest() for p in paths}}


def main():
    parser = argparse.ArgumentParser(__doc__)
    parser.add_argument("--directory", type=Path, required=True)
    parser.add_argument("--download", action="store_true")
    parser.add_argument("--versions", nargs="*", default=VERSIONS)
    args = parser.parse_args()
    opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))
    reports = []
    for version in args.versions:
        paths = []
        artifacts = ["craft-engine-core", "craft-engine-bukkit"]
        if version in ("26.5.3", "26.6.4", "26.7.4", "26.8.2", "26.9.1", "26.10", "26.11", "26.12", "26.12.1"):
            artifacts.append("craft-engine-bukkit-proxy")
        for artifact in artifacts:
            path = args.directory / version / (artifact + ".jar")
            if not path.exists() and args.download:
                path.parent.mkdir(parents=True, exist_ok=True)
                with opener.open(f"{ROOT}/{artifact}/{version}/{artifact}-{version}.jar", timeout=60) as response:
                    path.write_bytes(response.read())
            paths.append(path)
        reports.append(check(version, paths))
        print(f"{version}: public symbols verified ({reports[-1]['builder']})", flush=True)
    args.directory.mkdir(parents=True, exist_ok=True)
    (args.directory / "verification.json").write_text(json.dumps(reports, indent=2), encoding="utf-8")


if __name__ == "__main__":
    main()
