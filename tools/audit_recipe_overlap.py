"""Flag overlapping explicit inputs with different results. CE tags stay symbolic.
Stonecutting permits a choice of outputs. Dynamic templates and transform predicates
need separate checks against the loaded server pack.
"""
from collections import defaultdict
from itertools import combinations
from pathlib import Path

from ce_yaml import load, expand_static

CATALOG = Path(__file__).resolve().parents[1] / "catalog"
SECTIONS = {
    "recipes", "pot_exact_foods", "stock_exact_foods", "source_proportional_foods",
    "kaleidoscope_tavern:barrel_recipes", "kaleidoscope_tavern:recipes",
    "kaleidoscope_grilling:recipes", "kaleidoscope_grilling:skewers",
    "kaleidoscope_tavern:freezer_recipes", "accurate_foods", "chopping_board_raws",
}
FACTORIES = {"config_factory#shaped_recipes": "shaped", "config_factory#shapeless_recipes": "shapeless"}


def choices(value):
    if isinstance(value, list):
        return set().union(*(choices(child) for child in value))
    return set(str(value).split("|"))


def unordered(a, b):
    # One input cannot satisfy multiple ingredient slots, even with overlapping selectors.
    edges = [[j for j, other in enumerate(b) if slot & other] for slot in a]
    if not all(edges):
        return False
    owners = {}

    def assign(i, seen):
        for j in edges[i]:
            if j in seen:
                continue
            seen.add(j)
            if j not in owners or assign(owners[j], seen):
                owners[j] = i
                return True
        return False

    return all(assign(i, set()) for i in range(len(a)))


def shaped(recipe):
    keys = recipe["ingredients"]
    lines = recipe["pattern"]
    cells = [(x, y) for y, line in enumerate(lines) for x, ch in enumerate(line) if ch != " "]
    left, top = min(x for x, _ in cells), min(y for _, y in cells)
    return {(x-left, y-top): choices(keys[lines[y][x]]) for x, y in cells}


def overlaps(a, b, ordered):
    if isinstance(a, dict) and isinstance(b, dict):
        last = max(x for x, y in a)
        return any(all(values & b.get((last-x if mirror else x, y), set())
                       for (x, y), values in a.items()) for mirror in (False, True))
    if isinstance(a, dict):
        a = list(a.values())
    if isinstance(b, dict):
        b = list(b.values())
    return all(x & y for x, y in zip(a, b)) if ordered else unordered(a, b)


def entries():
    for path in sorted(CATALOG.glob("*/features/**/*.yml")):
        data = expand_static(load(path.read_text("utf-8-sig")) or {})
        for section, content in data.items():
            if not content:
                continue
            if section in FACTORIES:
                for recipe in content["instances"]:
                    yield recipe["id"], FACTORIES[section], recipe
            elif section in SECTIONS:
                for key, recipe in content.items():
                    if "template" not in recipe:
                        yield key, recipe.get("type", section), recipe


def scan():
    groups = defaultdict(list)
    for key, kind, recipe in entries():
        if kind in {"smithing_transform", "brewing", "shapeless_transform", "stonecutting"}:
            continue
        station = "craft" if kind in {"shaped", "shapeless"} else recipe.get("station", kind)
        if "pattern" in recipe:
            slots = shaped(recipe)
        else:
            raw = recipe.get("ingredients", [recipe.get("require")])
            slots = [choices(x) for x in (raw if isinstance(raw, list) else [raw])]
        liquid = choices(recipe.get("liquid", recipe.get("fluid", "")))
        result = recipe.get("result", key)
        count = recipe.get("count", recipe.get("result_count", 1))
        if isinstance(result, dict):
            count = result.get("count", count)
            result = result.get("id", str(result))
        groups[station, recipe.get("cook"), len(slots)].append((key, (result, count), slots, liquid))
    conflicts = []
    for (station, _, _), group in groups.items():
        for (key, result, a, liquid), (other, output, b, fluid) in combinations(group, 2):
            if result == output or not liquid & fluid:
                continue
            if overlaps(a, b, station == "kaleidoscope_grilling:skewers"):
                conflicts.append((station, key, other))
    return sum(map(len, groups.values())), conflicts


if __name__ == "__main__":
    total, matches = scan()
    print(f"Scanned {total} recipes, {len(matches)} candidate conflicts")
    for match in matches:
        print(*match)
    raise SystemExit(bool(matches))
