from mapping import *
import sys, struct
from sources import sources

output = base.parent / "build/multiloader"
ident = "kaleidoscope_effect_hud"
config = "kaleidoscope-effect-hud.mixins.json"
resources = base.parent / "src/main/resources"


def scan(targets=None):
    subprocess.run(
        [java / "javac", "-proc:none", "-d", cache, "-cp", os.pathsep.join(asm), base / "Scan.java"],
        check=True,
    )
    subprocess.run(
        [
            java / "java",
            "-cp",
            os.pathsep.join(asm + [str(cache)]),
            "Scan",
            *[cache / v / ("named.jar" if v.startswith("1.") else "client.jar") for v in (targets or versions)],
        ],
        check=True,
    )


def neo():
    f = fetch(
        cache / "fml-4.0.29.jar",
        "https://maven.neoforged.net/releases/net/neoforged/fancymodloader/loader/4.0.29/loader-4.0.29.jar",
    )
    subprocess.run(
        [
            java / "javac",
            "--release",
            "21",
            "-proc:none",
            "-cp",
            f,
            "-d",
            cache,
            base / "NeoClient.java",
        ],
        check=True,
    )


def fabric_names(d):
    classes = {}
    methods = {}
    for line in (d / "mapping.tiny").read_text(encoding="utf8").splitlines()[1:]:
        t = line.split("\t")
        if t[0] == "c":
            owner = t[2]
            classes[owner] = t[3]
        elif t[1] == "m":
            methods.setdefault((owner, t[4]), {})[t[2]] = t[5]
    obf = {
        l.split("\t")[1]: l.split("\t")[2]
        for l in (d / "mapping.tiny").read_text(encoding="utf8").splitlines()
        if l.startswith("c\t")
    }

    def rename(sig, table):
        return re.sub("L([^;]+);", lambda m: "L" + table.get(m[1], m[1]) + ";", sig)

    def selector(owner, raw):
        name, _, desc = raw.partition("(")
        if desc:
            desc = "(" + desc
        decl = {
            "travel": "net/minecraft/world/entity/LivingEntity",
            "aiStep": "net/minecraft/world/entity/LivingEntity",
            "updateSwimming": "net/minecraft/world/entity/Entity",
            "getActiveEffects": "net/minecraft/world/entity/LivingEntity",
            "isInWater": "net/minecraft/world/entity/Entity",
            "isUnderWater": "net/minecraft/world/entity/Entity",
            "getSprite": "net/minecraft/client/resources/TextureAtlasHolder",
        }
        for o in [decl.get(name), owner]:
            found = {
                n
                for sig, n in methods.get((o, name), {}).items()
                if not desc or rename(sig, obf) == desc
            }
            if len(found) == 1:
                return found.pop() + rename(desc, classes)
        if owner.startswith("org/") or name == "decode":
            return raw
        raise ValueError((owner, raw, found))

    def adapt(data, owner, keys):
        for key in keys:
            if key.startswith("L") and ";" in key and key.index(";") < key.index("("):
                c, method = key[1:].split(";", 1)
                new = "L" + classes.get(c, c) + ";" + selector(c, method)
            else:
                new = selector(owner, key)

            def string(x):
                return struct.pack(">H", len(x)) + x.encode()

            data = data.replace(b"\x01" + string(key), b"\x01" + string(new))
        return data

    return adapt


def targets(d, files):
    lines = [l.split() for l in next(d.glob("*.scan")).read_text().splitlines()]
    result = {}
    for k, s in files.items():
        if not k.endswith("Mixin"):
            continue
        name = re.search(r"@Mixin\((.+?)\.class", s)[1].replace(".", "$")
        owners = {l[0] for l in lines if l[0].endswith("/" + name)}
        if name == "Gui":
            owners = {"net/minecraft/client/gui/Gui"}
        assert len(owners) == 1, (k, owners)
        owner = owners.pop()
        keys = set()
        for body in re.findall(r"@(?:Inject|Redirect|ModifyArg)\((.*?)\)\s*private ", s, re.S):
            ids = re.findall(r'"([^"]+)"', re.search(r'method\s*=\s*(\{.*?\}|"[^"]+")', body, re.S)[1])
            calls = re.findall('target\\s*=\\s*"([^"]+)"', body)
            for m in ids:
                matches = [l for l in lines if l[0] == owner and m in (l[1], l[1] + l[2])]
                if not matches or any(not any(t in l[3:] for l in matches) for t in calls):
                    raise ValueError((d.name, k, m, calls))
            keys.update(ids + calls)
        assert keys, k
        result[k] = (owner, keys)
    return result


def jarpath(v, loader):
    return output / loader / f"KaleidoscopeEffectHud-{release_version}-{loader}-mc{v}.jar"


def pack(v):
    d = cache / v
    files = sources(v)
    hooks = targets(d, files)
    legacy = v.startswith("1.")
    raw = d / "port.jar"
    with zipfile.ZipFile(raw, "w") as z:
        for f in (d / "classes").rglob("*.class"):
            if f.stem.split("$")[0] in files or f.stem.split("$")[0] in [
                "TipsyMotion",
                "PreviewPacket",
                "ClientProtocol",
                "EffectHudPacket",
                "FriendsDrinkPacket",
            ]:
                z.write(f, f.relative_to(d / "classes").as_posix())
    if legacy:
        with (d / "export.tiny").open("w", encoding="utf8") as export:
            for line in (d / "mapping.tiny").read_text(encoding="utf8").splitlines():
                t = line.split("\t")
                if not t[0] and t[3] == t[5]:
                    continue
                print(line, file=export)
        remap(raw, d / "intermod.jar", d / "export.tiny", "named", "fabric", d / "named.jar")
        adapt = fabric_names(d)
    for loader in ["neoforge", "forge", "fabric"]:
        if v == "1.21.2" and loader == "forge":
            continue
        path = jarpath(v, loader)
        path.parent.mkdir(parents=True, exist_ok=True)
        if v == "26.2" and loader == "fabric":
            shutil.copyfile(base.parent / f"build/libs/KaleidoscopeEffectHud-{release_version}-mc26.2.jar", path)
            continue
        inter = legacy and loader == "fabric"
        with zipfile.ZipFile(path, "w", 8) as out, zipfile.ZipFile(
            d / "intermod.jar" if inter else raw
        ) as z:
            out.writestr(
                "META-INF/MANIFEST.MF",
                "Manifest-Version: 1.0\r\n"
                + ("MixinConfigs: " + config + "\r\n" if loader == "forge" else "")
                + "\r\n",
            )
            for n in z.namelist():
                if not n.endswith(".class"):
                    continue
                data = z.read(n)
                key = Path(n).stem
                if inter and key in hooks:
                    data = adapt(data, *hooks[key])
                out.writestr(n, data)
            for p in resources.rglob("*"):
                if p.is_file() and p.name not in (config, "fabric.mod.json"):
                    out.write(p, p.relative_to(resources).as_posix())
            out.writestr(
                config,
                json.dumps(
                    dict(
                        required=True,
                        compatibilityLevel="JAVA_21",
                        minVersion="0.8.7",
                        package="net.kaleidoscope.client.mixin",
                        client=sorted(hooks),
                        injectors=dict(defaultRequire=1),
                    )
                ),
            )
            if loader == "fabric":
                out.writestr(
                    "fabric.mod.json",
                    json.dumps(
                        dict(
                            schemaVersion=1,
                            id=ident,
                            name="Kaleidoscope Effect HUD",
                            version=release_version,
                            environment="client",
                            mixins=[config],
                            depends=dict(
                                fabricloader=">=0.19.0", minecraft=v, java=">=21" if legacy else ">=25"
                            ),
                        )
                    ),
                )
            else:
                neo = loader == "neoforge"
                if neo:
                    n = "net/kaleidoscope/client/NeoClient.class"
                    out.write(cache / n, n)
                requirement = 'type="required"' if neo else "mandatory=true"
                content = f"""modLoader="{"javafml" if neo else "lowcodefml"}"
loaderVersion="[1,)"
license="All Rights Reserved"
[[mods]]
modId="{ident}"
version="{release_version}"
displayName="Kaleidoscope Effect HUD"
description="Client effects, animations and kitchen preview for Kaleidoscope."
[[dependencies.{ident}]]
modId="minecraft"
{requirement}
versionRange="[{v}]"
ordering="NONE"
side="CLIENT"
"""
                if neo:
                    content += '[[mixins]]\nconfig="' + config + '"\n'
                out.writestr("META-INF/" + ("neoforge." if neo else "") + "mods.toml", content)
    print("pack", v, flush=True)


if __name__ == "__main__":
    neo()
    with cf.ThreadPoolExecutor(3) as pool:
        list(pool.map(pack, sys.argv[1:] or versions))
