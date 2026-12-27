from inputs import *
import re, subprocess, os, shutil

home = base.parents[2]
release_version = os.getenv("KALEIDOSCOPE_VERSION") or next(
    line.split("=", 1)[1].strip() for line in (home / "gradle.properties").read_text("utf8").splitlines()
    if line.startswith("releaseVersion=")
)
deps = Path(os.getenv("GRADLE_USER_HOME", home / ".gradle-user-home")) / "caches/modules-2/files-2.1"
if not (deps / "net.fabricmc/tiny-remapper").exists():
    deps = home / ".gradle-user-home/caches/modules-2/files-2.1"
java = (
    Path(
        os.getenv(
            "KALEIDOSCOPE_JAVA_HOME",
            "D:/Java/jdk25" if Path("D:/Java/jdk25").exists() else os.environ.get("JAVA_HOME", ""),
        )
    )
    / "bin"
)


def jars(pattern):
    return [
        str(p)
        for p in deps.glob(pattern + "/*/*/*.jar")
        if not p.name.endswith(("sources.jar", "javadoc.jar"))
    ]


asm = sorted(jars("org.ow2.asm/*"), key=lambda path: tuple(map(int, re.findall(r"\d+", Path(path).parents[1].name))), reverse=True)
cp = os.pathsep.join(asm + jars("net.fabricmc/mapping-io") + jars("net.fabricmc/tiny-remapper"))


def remap(src, dest, tiny, fr, to, lib=None):
    cmd = [
        java / "java",
        "-XX:ActiveProcessorCount=3",
        "-Xmx1200m",
        "-cp",
        cp,
        "net.fabricmc.tinyremapper.Main",
        src,
        dest,
        tiny,
        fr,
        to,
    ]
    if lib:
        cmd.append(lib)
    log = subprocess.run(cmd + ["--ignoreConflicts"], capture_output=True)
    if log.returncode:
        raise Exception(log.stdout[-600:], log.stderr[-600:])


def mappings(v):
    d = cache / v
    lines = (d / "moj.txt").read_text(encoding="utf8").splitlines()
    classes = {x.split()[0]: x.split()[2][:-1].replace(".", "/") for x in lines if x[0] not in " #"}
    primitive = dict(zip("void boolean byte short char int long float double".split(), "VZBSCIJFD"))

    def desc(name):
        if name.endswith("[]"):
            return "[" + desc(name[:-2])
        return primitive.get(name, "L" + classes.get(name, name.replace(".", "/")) + ";")

    names = {}
    for l in zipfile.ZipFile(d / "inter.jar").read("mappings/mappings.tiny").decode().splitlines()[1:]:
        t = l.split()
        if t[0] == "c":
            owner = t[1]
            names[owner] = t[2]
        elif t[0] in ("m", "f"):
            names[owner, t[2], t[1]] = t[3]
    with (d / "mapping.tiny").open("w", encoding="utf8") as out:

        def emit(*args):
            print(*args, sep="\t", file=out)

        emit("tiny", 2, 0, "obf", "named", "fabric")
        for l in lines:
            if l.startswith("#"):
                continue
            if not l.startswith(" "):
                c = l.split()[0]
                owner = classes[c]
                named = c.replace(".", "/")
                emit("c", owner, named, names.get(owner, named))
                continue
            typ, sig, _, obf = l.split()
            typ = typ.split(":")[-1]
            method = "(" in sig
            if method:
                name, args = sig.split("(")
                if name.startswith("<"):
                    continue
                sig = "(" + "".join(desc(a) for a in args[:-1].split(",") if a) + ")" + desc(typ)
            else:
                name, sig = sig, desc(typ)
            emit("", "m" if method else "f", sig, obf, name, names.get((owner, obf, sig), obf))


def prepare(v):
    d = cache / v
    if v.startswith("1."):
        mappings(v)
        remap(d / "client.jar", d / "named.jar", d / "mapping.tiny", "obf", "named")
    print("prepared", v, flush=True)


if __name__ == "__main__":
    with cf.ThreadPoolExecutor(3) as pool:
        list(pool.map(prepare, versions))
