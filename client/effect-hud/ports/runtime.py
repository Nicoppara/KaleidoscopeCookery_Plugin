from mapping import *


def convert(v):
    d = cache / v
    if not (d / "runtime.jar").exists():
        (d / "raw.tiny").write_bytes(zipfile.ZipFile(d / "inter.jar").read("mappings/mappings.tiny"))
        remap(d / "client.jar", d / "runtime.jar", d / "raw.tiny", "official", "intermediary")
    print(v, flush=True)


if __name__ == "__main__":
    with cf.ThreadPoolExecutor(3) as pool:
        list(pool.map(convert, versions[:10]))
