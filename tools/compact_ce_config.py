"""Factor repeated CE structures without reformatting the surrounding configuration.

Run with --output DIRECTORY to preview the eight files, or --write to update them.
Every extracted template is local to the file that uses it. The expanded data must
match including key order, numeric types, negative zero and quoted numeric strings.
"""
import argparse
from collections import Counter
import json
from pathlib import Path
from textwrap import dedent, indent

import yaml

from ce_yaml import Loader, expand_static, load

ROOT = Path(__file__).resolve().parents[1] / 'catalog'
# Apply outer repeats first so that their contents can also share smaller tables.
PLANS = {
    'grilling/features/skewers/template.skewer_models.yml': ('skewer', ('tints',)),
    'grilling/features/skewers/item.skewer_plate.yml': ('plate', ('cases', 'transformation when')),
    'grilling/features/index/item.items.yml': ('grill', ('entries', 'tints')),
    'grilling/features/grill/display.grill_contents.yml': ('colors', ('colors',)),
    'tavern/features/interior/furniture.decorations.yml': ('furniture', ('hitboxes sounds',)),
    'tavern/features/mixology/appliance.drinks.yml': ('drink', ('states sounds',)),
    'worldliquor/features/mixology/appliance.drinks.yml': ('bottle', ('states sounds',)),
    'worldliquor/features/mixology/appliance.cocktails_121.yml': ('cocktail', ('states sounds',)),
}
NAMESPACES = {'grilling': 'kaleidoscope_grilling', 'tavern': 'kaleidoscope_tavern',
              'worldliquor': 'kaleidoscope_world_liquor'}


def blocks(node, fields):
    if isinstance(node, yaml.SequenceNode):
        for child in node.value:
            yield from blocks(child, fields)
    elif isinstance(node, yaml.MappingNode):
        for key, value in node.value:
            if not isinstance(value, (yaml.SequenceNode, yaml.MappingNode)) or value.flow_style:
                continue
            name = key.value
            if ('colors' in fields and isinstance(value, yaml.SequenceNode) and len(value.value) == 16
                    and all(element.tag == 'tag:yaml.org,2002:int' for element in value.value)):
                name = 'colors'
            if name in fields and value.start_mark.line > key.end_mark.line:
                yield name, key, value
            else:
                yield from blocks(value, fields)


def factor(text, prefix, fields):
    root = yaml.compose(text, Loader=Loader)
    lines = text.splitlines(keepends=True)
    positions = []
    counts = Counter()
    for field, key, value in blocks(root, fields.split()):
        start, end = key.end_mark.line, value.end_mark.line
        body = dedent(''.join(lines[start+1:end])).rstrip()
        if not body or '$' in body or '#' in body or not lines[start].rstrip().endswith(':'):
            continue
        counts[field, body] += 1
        positions.append((start, end, field, body, value))

    additions = []
    names = {}
    serial = Counter()
    for start, end, field, body, value in positions:
        if field == 'colors':
            replacement = '[' + ', '.join(item.value for item in value.value) + ']'
        else:
            if counts[field, body] < 2 or len(body) < 64:
                continue
            if (field, body) not in names:
                while True:
                    serial[field] += 1
                    name = f'{prefix}/{field}_{serial[field]:02d}'
                    if name not in text:
                        break
                names[field, body] = name
                if field in ('transformation', 'when'):
                    entry = ' ' + json.dumps(load(body), ensure_ascii=False)
                else:
                    entry = '\n' + indent(body, '    ')
                additions.append(f'  {name}:{entry}\n')
            replacement = '{template: ' + names[field, body] + '}'
        lines[start] = lines[start].rstrip() + ' ' + replacement + '\n'
        for index in range(start+1, end):
            lines[index] = ''

    if additions:
        section = next((key for key, value in root.value if key.value == 'templates'), None)
        if section is not None:
            lines[section.start_mark.line] += ''.join(additions)
        else:
            lines.insert(0, 'templates:\n' + ''.join(additions) + '\n')
    return ''.join(lines)


def compact(path, text):
    group, stages = PLANS[path]
    prefix = NAMESPACES[path.split('/')[0]] + ':shared/' + group
    result = text
    # Extracting an outer table can expose repeated entries in the new templates.
    while True:
        previous = result
        for fields in stages:
            result = factor(result, prefix, fields)
        if previous == result:
            break
        if len(result) >= len(previous):
            raise ValueError(f'Factoring did not reduce {path}')
    if result != text:
        def canonical(source):
            return json.dumps(expand_static(load(source)), ensure_ascii=False, allow_nan=False)
        if canonical(result) != canonical(text):
            raise ValueError(f'CE template expansion changed {path}')
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument('--output', type=Path)
    mode.add_argument('--write', action='store_true')
    args = parser.parse_args()
    results = {}
    for path in PLANS:
        text = (ROOT / path).read_text(encoding='utf8')
        result = compact(path, text)
        print(f'{len(text.encode()):9} -> {len(result.encode()):9} {path}')
        if text != result or args.output:
            results[path] = result
    for path, result in results.items():
        target = (args.output or ROOT) / path
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(result.encode('utf8'))


if __name__ == '__main__':
    main()
