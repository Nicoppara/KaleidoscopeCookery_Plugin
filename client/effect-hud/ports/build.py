from sources import *
import sys

libs = []
for group in [
    "net.fabricmc/sponge-mixin",
    "io.github.llamalad7/mixinextras-fabric",
    "io.netty/*",
    "org.joml/joml",
    "it.unimi.dsi/fastutil",
    "com.mojang/*",
    "com.google.guava/guava",
    "org.slf4j/slf4j-api",
    "com.google.code.gson/gson",
    "org.jspecify/*",
    "org.jetbrains/annotations",
]:
    libs.extend(jars(group))


def compile_version(v):
    d = cache / v
    files = sources(v)
    tmp = d / "generated"
    tmp.mkdir(exist_ok=True)
    args = []
    for name, s in files.items():
        file = tmp / (name + ".java")
        file.write_text(s, encoding="utf8")
        args.append(file)
    args.extend(
        api / (name + ".java")
        for name in ("EffectHudPacket", "TipsyMotion", "FriendsDrinkPacket", "PreviewPacket", "ClientProtocol")
    )
    classes = d / "classes"
    classes.mkdir(exist_ok=True)
    legacy = v.startswith("1.")
    client = d / ("named.jar" if legacy else "client.jar")
    paths = os.pathsep.join([str(client)] + libs)
    p = subprocess.run(
        [
            java / "javac",
            "-J-XX:ActiveProcessorCount=2",
            "-J-Duser.language=en",
            "-proc:none",
            "-encoding",
            "UTF-8",
            "--release",
            "21" if legacy else "25",
            "-d",
            classes,
            "-cp",
            paths,
            *args,
        ],
        capture_output=True,
    )
    err = p.stderr.decode("utf8", "replace")
    (d / "compile.log").write_text(err, encoding="utf8")
    print(v, p.returncode, err[-50:], flush=True)
    if p.returncode:
        return False
    return True


if __name__ == "__main__":
    # Sources read the packet IDs from this scan before they can compile.
    from package_mod import scan
    scan(sys.argv[1:] or versions)
    with cf.ThreadPoolExecutor(3) as pool:
        if not all(list(pool.map(compile_version, sys.argv[1:] or versions))):
            sys.exit(1)
