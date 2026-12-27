"""Build checked CE resources from the seven packs assembled by stageCatalog."""
import argparse
import json
from pathlib import Path
import re
import zipfile

import yaml
from ce_yaml import Loader, load
from compact_ce_config import PLANS, NAMESPACES, compact as factor
from compact_ce_release import compact, encode, png, prefix

def staged_name(source):
    module, _, _, filename = source.split('/')
    return NAMESPACES[module] + '/configuration/' + filename.replace('.', '/', 1)


PLANS_BY_NAME = {staged_name(p): p for p in PLANS}
STALE = r'lore\.kaleidoscopecookery\.config_only\.(?:armor|block_simplified|hanging_shearing|item_block_visual|storage_transmutation)'
POT = {'pot.need_heat': 'pot.need_lit_stove', 'pot.need_oil_first': 'pot.need_oil',
       'pot.need_bowl': 'pot.need_carrier', 'stockpot.use_bowl': 'pot.need_carrier'}


def prompts(name, text, languages):
    if name == 'kaleidoscopecookery/configuration/item/generated_full_items.yml':
        text = re.sub(r'(?m)^    lore:\n      - "<!i><gray><lang:lore\.kaleidoscopecookery\.config_only\.storage_transmutation>"\n(?!      -)', '', text)
    if name.startswith('kaleidoscopecookery/configuration/lang/'):
        text = re.sub(r'(?m)^    ' + STALE + r':.*\n', '', text)
        language = languages.get(Path(name).stem, {})
        for key, tip in POT.items():
            value = language.get('tip.kaleidoscope_cookery.' + tip)
            if value and ('carrier' not in tip or '%s' in value):
                line = '    kaleidoscopecookery.message.' + key + ': '
                text = re.sub('(?m)^' + re.escape(line) + '.*$',
                              lambda m: line + json.dumps(value, ensure_ascii=False), text)
    return text


def strip_comments(text):
    # Only remove comments outside YAML scalars, preserving tags, quoted '#' and block lore.
    lines = text.splitlines(keepends=True)
    protected = set()
    for token in yaml.scan(text, Loader=Loader):
        if isinstance(token, yaml.tokens.ScalarToken) and token.end_mark.line > token.start_mark.line:
            protected.update(range(token.start_mark.line, token.end_mark.line + 1))
    result = ''.join(line for i, line in enumerate(lines)
                     if i in protected or (line.strip() and not line.lstrip().startswith('#')))
    if encode(load(result)) != encode(load(text)):
        raise ValueError("YAML changed while stripping comments")
    return result


def combine(entries):
    """Keep literal YAML bodies and only join disjoint, block-style sections."""
    sections, expected = {}, {}
    for text in entries:
        doc = load(text)
        node = yaml.compose(text, Loader=Loader)
        if not isinstance(doc, dict) or not doc or len(doc) != len(node.value):
            return None
        lines = text.splitlines(keepends=True)
        for i, (key, value) in enumerate(node.value):
            start = key.start_mark.line
            stop = node.value[i+1][0].start_mark.line if i+1 < len(node.value) else len(lines)
            name = key.value
            if key.start_mark.column or name not in doc or not isinstance(doc[name], dict):
                return None
            if value.flow_style or value.start_mark.line != start+1 or len(value.value) != len(doc[name]):
                return None
            header = lines[start]
            body = ''.join(lines[start+1:stop])
            if name not in sections:
                sections[name] = [header]
                expected[name] = {}
            if sections[name][0] != header or expected[name].keys() & doc[name].keys():
                return None
            expected[name].update(doc[name])
            sections[name].append(body if body.endswith('\n') else body+'\n')
    result = ''.join(''.join(parts) for parts in sections.values())
    try:
        if encode(load(result)) == encode(expected):
            return result
    except yaml.YAMLError:
        pass
    return None


def bundle_rules(files):
    groups = {}
    for path in list(files):
        parts = path.split('/')
        if len(parts) != 4 or parts[1] != 'configuration' or not path.endswith('.yml'):
            continue
        pack, _, group, name = parts
        # These paths are opened directly or referenced by diagnostics.
        if group in ('appliance', 'furniture', 'lang', 'recipe'):
            continue
        if path in ('kaleidoscope_tavern/configuration/crop/crops.yml',
                    'kaleidoscopecookery/configuration/font/generated_item_icons.yml'):
            continue
        groups.setdefault(f'{pack}/configuration/{group}.yml', []).append(path)
    for target, paths in groups.items():
        if target in files:
            continue
        if len(paths) == 1:
            files[target] = files.pop(paths[0])
            continue
        merged = combine([files[path].decode() for path in paths])
        if merged is not None:
            for path in paths:
                del files[path]
            files[target] = merged.encode()


def build(stage, output):
    if not stage.is_dir():
        raise ValueError("Run Gradle stageCatalog first")
    packs = {p.parent.name for p in stage.glob('*/pack.yml')}
    if len(packs) != 7:
        raise ValueError(f'Expected seven staged packs, got {packs}')
    before, after = {}, {}
    for path in sorted(stage.rglob('*')):
        if not path.is_file():
            continue
        n = path.relative_to(stage).as_posix()
        if n.split('/')[0] not in packs or not path.resolve().is_relative_to(stage.resolve()):
            raise ValueError(n)
        data = path.read_bytes()
        before[n] = len(data)
        if '/licenses/' in n or n.endswith(('.md', '/filenames.txt')):
            continue
        if n.startswith('kaleidoscope_tavern/resourcepack/assets/kaleidoscope_tavern/ponder/') and n.endswith('.nbt'):
            continue
        if n.endswith('.yml'):
            text = prompts(n, data.decode('utf-8-sig').replace('\r\n','\n'), {})
            if re.search(STALE, text):
                raise ValueError(n)
            if n in PLANS_BY_NAME:
                text = factor(PLANS_BY_NAME[n], text)
            # Preserve operator guidance for the balance settings in the bundled effect.yml.
            if n == 'kaleidoscope_end/configuration/effect/void_combat.yml':
                data = text.encode()
            else:
                data = strip_comments(text).encode()
        elif n.endswith(('.json', '.mcmeta')):
            obj = json.loads(data)
            if '/models/' in n and isinstance(obj, dict):
                obj.pop('groups', None)
                for element in obj.get('elements', []):
                    element.pop('name', None)
            mini = encode(obj)
            if json.loads(mini) != obj:
                raise ValueError(n)
            if len(mini) < len(data):
                data = mini
        elif n.endswith('.png'):
            data = png(data)
        after[n] = data
    bundle_rules(after)
    models = {prefix+n: data for n, data in after.items() if '/models/' in n and n.endswith('.json')}
    for name, data in compact(models).items():
        after[name.removeprefix(prefix)] = data
    output.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(output, 'w', zipfile.ZIP_DEFLATED, compresslevel=9) as dest:
        for n, data in sorted(after.items()):
            dest.writestr(zipfile.ZipInfo(prefix+n), data, zipfile.ZIP_DEFLATED, compresslevel=9)
    with zipfile.ZipFile(output) as check:
        if check.testzip() or any(check.read(prefix+n) != data for n, data in after.items()):
            raise ValueError("Archive content mismatch")
    for group in sorted(packs) + ['']:
        print(group or 'total', sum(v for n,v in before.items() if n.startswith(group)),
              sum(len(v) for n,v in after.items() if n.startswith(group)))
    print(len(before), len(after), 'files')
    print(*(sum('/configuration/' in name and name.endswith('.yml') for name in files)
            for files in (before, after)), 'rule files')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('stage', type=Path)
    parser.add_argument('output', type=Path)
    args = parser.parse_args()
    if args.output.resolve().is_relative_to(args.stage.resolve()):
        parser.error("Use a separate output path")
    build(args.stage, args.output)
