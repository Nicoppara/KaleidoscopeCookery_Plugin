"""Build a separate Cookery CE pack from an existing complete pack. Requires PyYAML."""
from pathlib import Path
import argparse
import shutil
import tempfile
import yaml

ROOT = Path(__file__).resolve().parents[1]
PATCH = ROOT / 'content-pack-patches/kaleidoscopecookery'
if not PATCH.exists():
    PATCH = ROOT / 'build/catalog/kaleidoscopecookery'
NS = 'kaleidoscopecookery:'
OLD_TEA = {'barley_tea_from_wheat_seeds','tieguanyin_from_iron_nugget','biluochun_from_nautilus_shell',
           'oolong_from_dragon_breath','sakura_fubuki_from_pink_petals'}
SPLIT = ('fruit_skewers.yml','fruit_skewer_languages.yml','fruit_skewer_models.yml','cookery_17.yml','kitchen_devices.yml')


class Strict(yaml.SafeLoader):
    def construct_mapping(self, node, deep=False):
        seen = set()
        for key, _ in node.value:
            if key.value in seen:
                raise ValueError(f'Duplicate key {key.value} at {key.start_mark}')
            seen.add(key.value)
        return super().construct_mapping(node, deep)


def read(path):
    with path.open(encoding='utf-8-sig') as stream:
        return yaml.load(stream, Loader=Strict) or {}


def save(path, data):
    if path.exists() and read(path) == data:
        return
    path.parent.mkdir(exist_ok=True, parents=True)
    path.write_text(yaml.safe_dump(data, allow_unicode=True, sort_keys=False, width=160), encoding='utf8')


def merge_special(rel, old, new):
    if rel == 'gui/categories.yml':
        categories = old['categories']
        listed = {v for category in categories.values() for v in category.get('list', []) if isinstance(v,str)}
        for key, entry in new['categories'].items():
            if key not in categories:
                categories[key] = entry
                continue
            values = categories[key].setdefault('list', [])
            for value in entry.get('list', []):
                if isinstance(value, str) and value not in listed:
                    values.append(value)
                    listed.add(value)
    elif rel == 'recipe/generated_crafting_shapeless.yml':
        section = 'config_factory#shapeless_recipes'
        values = old[section]['instances']
        values[:] = [v for v in values if v.get('id') != 'cold_cut_ham_slices_from_cooked_pork_belly_bowl']
        if not any(v.get('id') == 'cold_cut_ham_slices' for v in values):
            values.append(next(v for v in new[section]['instances'] if v.get('id') == 'cold_cut_ham_slices'))
    elif rel == 'loot/straw_hat.yml':
        def entries(doc):
            return doc['loot_sources'][NS+'straw_hat_grass_seeds']['loot']['pools'][0]['entries']
        def tea(row):
            return row.get('arguments',{}).get('seed') == NS+'tea_seed'
        if not any(map(tea,entries(old))):
            entries(old).append(next(filter(tea,entries(new))))
    elif rel == 'recipe/teapot.yml':
        for key in OLD_TEA:
            old.get('teapot_result',{}).pop(key,None)
        if old.get('teapot_result') == {}:
            del old['teapot_result']
    else:
        return False
    return True


def apply(root):
    cfg = root/'configuration'
    for name in SPLIT:
        legacy = cfg/name
        if not legacy.exists():
            continue
        data = read(legacy)
        for part in (PATCH/'configuration').glob('*/'+name):
            for section, rows in read(part).items():
                for key, value in rows.items():
                    prior = data.get(section,{}).pop(key,None)
                    if prior is not None and prior != value:
                        if not (section == 'items' and key.endswith('_skewer') and prior.get('template') == NS+'item/skewer'):
                            raise ValueError(f'Conflict in {legacy.name} {section} {key}')
                if data.get(section) == {}:
                    del data[section]
        if data:
            save(legacy,data)
        else:
            legacy.unlink()
    manifest = ROOT / 'catalog/cookery/patch.list'
    sources = (PATCH / name for name in manifest.read_text('utf8').splitlines()) if manifest.exists() else PATCH.rglob('*')
    for src in sources:
        if not src.is_file() or src.suffix == '.md':
            continue
        dst = root/src.relative_to(PATCH)
        if not dst.exists():
            dst.parent.mkdir(parents=True,exist_ok=True)
            shutil.copy2(src,dst)
        elif src.read_bytes() != dst.read_bytes():
            if src.suffix != '.yml':
                raise ValueError(f'Asset conflict {dst.relative_to(root)}')
            before, patch = read(dst), read(src)
            if before == patch:
                continue
            if src == PATCH/'pack.yml':
                before['author'] = patch['author']
                save(dst,before)
                continue
            rel = dst.relative_to(cfg).as_posix()
            if not merge_special(rel,before,patch):
                for section, rows in patch.items():
                    target = before.setdefault(section,{})
                    for key, value in rows.items():
                        if key in target and target[key] != value:
                            raise ValueError(f'Conflict in {rel} {section} {key}')
                        target[key] = value
            save(dst,before)
    # Compare registered identifiers across files, including custom files outside the standard tree.
    seen = {}
    for path in cfg.rglob('*.yml'):
        for section, rows in read(path).items():
            if section not in ('items','blocks','recipes','templates','teapot_result','categories','furniture'):
                continue
            for key in rows:
                ident = (section,key)
                if ident in seen:
                    raise ValueError(f'Duplicate {ident} in {path.name} and {seen[ident]}')
                seen[ident] = path.name
    for name in ('pot','stockpot','steamer','teapot','stove','chopping_board'):
        if not any((section,NS+name) in seen for section in ('items','blocks')):
            raise ValueError(f'Missing kitchen appliance {name}')


def migrate(source, output):
    source, output = source.resolve(), output.resolve()
    if output.exists() or output.is_relative_to(source):
        raise ValueError('Choose a new destination outside the old pack')
    if read(source/'pack.yml').get('namespace') != 'kaleidoscopecookery' or not (source/'resourcepack').is_dir():
        raise ValueError('Expected a complete kaleidoscopecookery pack')
    if not (PATCH/'configuration/item/kitchen_devices.yml').is_file():
        raise ValueError('Cookery patch missing')
    output.parent.mkdir(parents=True,exist_ok=True)
    with tempfile.TemporaryDirectory(dir=output.parent) as tmp:
        work = Path(tmp)/'kaleidoscopecookery'
        shutil.copytree(source,work)
        apply(work)
        work.rename(output)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('source',type=Path)
    parser.add_argument('output',type=Path)
    args = parser.parse_args()
    migrate(args.source,args.output)
    print(args.output.resolve())
