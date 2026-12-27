from mapping import *


def libraries(v):
    for item in json.loads((cache / v / "meta.json").read_bytes())["libraries"]:
        a = item["downloads"].get("artifact")
        if a and "natives-" not in a["path"]:
            yield a


def path(a):
    key = a["path"].split("/")[-1]
    local = (
        deps
        / (".".join(a["path"].split("/")[:-3]))
        / Path(a["path"]).parts[-3]
        / Path(a["path"]).parts[-2]
        / a["sha1"]
        / key
    )
    return local if local.exists() else cache / "libraries" / key


def get(a):
    try:
        fetch(path(a), a["url"], a["sha1"])
    except Exception as e:
        print(e, flush=True)


if __name__ == "__main__":
    (cache / "libraries").mkdir(exist_ok=True)
    all_libs = {a["sha1"]: a for v in versions for a in libraries(v)}
    with cf.ThreadPoolExecutor(8) as pool:
        list(pool.map(get, all_libs.values()))
