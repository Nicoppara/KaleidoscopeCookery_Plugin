from package_mod import *
from libraries import libraries, path

loader = (
    jars("net.fabricmc/fabric-loader")
    + jars("net.fabricmc/sponge-mixin")
    + jars("io.github.llamalad7/mixinextras-fabric")
    + [a for a in asm if "9.10.1" in a]
)


def probe(v, named):
    d = cache / v
    run = d / ("shared-run" if named else "fabric-run")
    mods = run / "mods"
    mods.mkdir(parents=True, exist_ok=True)
    legacy = v.startswith("1.")
    inter = legacy and not named
    jar = d / ("runtime.jar" if inter else "named.jar" if legacy else "client.jar")
    pathmod = mods / "client.jar"
    if named:
        with zipfile.ZipFile(jarpath(v, "neoforge")) as nz, zipfile.ZipFile(pathmod, "w") as z:
            for name in nz.namelist():
                if not name.startswith("META-INF/") and "NeoClient" not in name:
                    z.writestr(name, nz.read(name))
            z.writestr(
                "fabric.mod.json",
                json.dumps(dict(id=ident, schemaVersion=1, version=release_version, mixins=[config])),
            )
    else:
        shutil.copyfile(jarpath(v, "fabric"), pathmod)
        if v == "26.2":
            api = next(p for p in jars("net.fabricmc.fabric-api/fabric-api") if "0.161.1+26.2" in p)
            shutil.copyfile(api, mods / "fabric-api.jar")
    classes = [c for c, keys in targets(d, sources(v)).values()]
    if not named and v == "26.2":
        classes = [c for c in classes if c.split("/")[-1] not in ("PacketDecoder", "Minecraft")]
    if inter:
        names = {
            l.split("\t")[2]: l.split("\t")[3]
            for l in (d / "mapping.tiny").read_text(encoding="utf8").splitlines()
            if l.startswith("c\t")
        }
        classes = [names[c] for c in classes]
    cp = os.pathsep.join(
        [str(cache / "probe"), str(jar)]
        + loader
        + [str(path(a)) for a in libraries(v) if not a["path"].startswith("org/ow2/asm/")]
    )
    cmd = [
        java / "java",
        "-Xmx800m",
        "-XX:ActiveProcessorCount=2",
        "-Dfabric.gameJarPath=" + str(jar),
        "-Dfabric.log.level=warn",
        "-cp",
        cp,
        "Probe",
        v,
        *[c.replace("/", ".") for c in classes],
    ]
    with (run / "probe.log").open("wb") as log:
        r = subprocess.run(cmd, cwd=run, stdout=log, stderr=subprocess.STDOUT, timeout=100)
    print(v, named, r.returncode, flush=True)
    return r.returncode == 0


if __name__ == "__main__":
    subprocess.run(
        [
            java / "javac",
            "-proc:none",
            "-cp",
            os.pathsep.join(loader),
            "-d",
            cache / "probe",
            base / "Probe.java",
        ],
        check=True,
    )
    with cf.ThreadPoolExecutor(3) as pool:
        tests = [
            (v, named)
            for v in sys.argv[1:] or versions
            for named in ([True, False] if v.startswith("1.") or v == "26.2" else [True])
        ]
        if not all(list(pool.map(lambda x: probe(*x), tests))):
            sys.exit(1)
