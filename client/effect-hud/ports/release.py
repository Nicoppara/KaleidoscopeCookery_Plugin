"""Check the actual JARs, then publish a zip per loader and a combined download."""

from package_mod import *
import tomllib

loaders = ("fabric", "forge", "neoforge")
dist = output.parent / "distributions"
dist.mkdir(exist_ok=True)
groups = {name: [] for name in loaders}
args = []
for v in versions:
    d = cache / v
    for mode in (["shared", "fabric"] if v.startswith("1.") or v == "26.2" else ["shared"]):
        log = (d / (mode + "-run") / "probe.log").read_text(encoding="utf8", errors="replace")
        assert "INJECTION_OK " + v + " " in log and "/ERROR]" not in log, (v, mode)
    for loader in loaders:
        if loader == "forge" and v == "1.21.2":
            continue
        f = jarpath(v, loader)
        with zipfile.ZipFile(f) as jar:
            assert jar.testzip() is None
            assert not any(
                n.startswith(
                    ("net/minecraft/", "net/minecraftforge/", "net/neoforged/", "net/fabricmc/")
                )
                for n in jar.namelist()
            )
            if loader == "fabric":
                meta = json.loads(jar.read("fabric.mod.json"))
                assert meta["depends"]["minecraft"] == v and config in meta["mixins"]
            else:
                neo = loader == "neoforge"
                meta = tomllib.loads(
                    jar.read("META-INF/" + ("neoforge." if neo else "") + "mods.toml").decode()
                )
                assert meta["dependencies"][ident][0]["versionRange"] == "[" + v + "]"
                if neo:
                    assert (
                        meta["mixins"][0]["config"] == config
                        and "net/kaleidoscope/client/NeoClient.class" in jar.namelist()
                    )
                else:
                    assert config in jar.read("META-INF/MANIFEST.MF").decode()
            for mixin in json.loads(jar.read(config))["client"]:
                assert "net/kaleidoscope/client/mixin/" + mixin + ".class" in jar.namelist()
            for name in jar.namelist():
                if name.endswith(".class"):
                    assert int.from_bytes(jar.read(name)[6:8], "big") <= (
                        65 if v.startswith("1.") else 69
                    )
        groups[loader].append(f)
        if v == "26.2" and loader == "fabric":
            # Uses the Fabric API extension methods, tested with the real API in probe.py.
            assert f.read_bytes() == (d / "fabric-run/mods/client.jar").read_bytes()
        else:
            args.extend(
                [
                    d
                    / (
                        "client.jar"
                        if v.startswith("26.")
                        else "runtime.jar" if loader == "fabric" else "named.jar"
                    ),
                    f,
                ]
            )
subprocess.run(
    [java / "javac", "-proc:none", "-d", cache, "-cp", os.pathsep.join(asm), base / "Links.java"],
    check=True,
)
subprocess.run([java / "java", "-cp", os.pathsep.join(asm + [str(cache)]), "Links", *args], check=True)
groups["all"] = sum(groups.values(), [])
for loader, files in groups.items():
    out = dist / f"KaleidoscopeEffectHud-{release_version}-{loader}.zip"
    with zipfile.ZipFile(out, "w", 8) as z:
        for f in files:
            z.write(f, f.relative_to(output).as_posix())
        z.writestr("INSTALL.md", (base / "INSTALL.md").read_text("utf8").replace("@VERSION@", release_version))
    with zipfile.ZipFile(out) as z:
        assert z.testzip() is None and len(z.namelist()) == len(files) + 1
    print(out.name, len(files), out.stat().st_size)
