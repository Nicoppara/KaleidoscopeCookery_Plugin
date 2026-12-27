"""Count CE state products after expanding static templates and config factories."""
import argparse
import copy
import json
import re
from pathlib import Path
import yaml


def merge(base, patch):
    result = copy.deepcopy(base)
    for key, value in patch.items():
        if isinstance(value, dict) and isinstance(result.get(key), dict):
            result[key] = merge(result[key], value)
        else:
            result[key] = copy.deepcopy(value)
    return result


def substitute(value, arguments):
    if isinstance(value, str):
        match = re.fullmatch(r'\$\{([^}]+)}', value)
        if match and match[1] in arguments:
            return copy.deepcopy(arguments[match[1]])
        return re.sub(r'\$\{([^}]+)}', lambda m: str(arguments.get(m[1], m[0])), value)
    if isinstance(value, list):
        return [substitute(v, arguments) for v in value]
    if isinstance(value, dict):
        return {substitute(k, arguments): substitute(v, arguments) for k, v in value.items()}
    return value


def inventory(roots):
    documents = []
    templates = {}
    roots = [pack for root in roots for pack in ([root] if (root / 'configuration').is_dir() else list(root.iterdir())) if pack.is_dir()]
    for root in roots:
        for path in sorted((root / 'configuration').rglob('*.yml')):
            data = yaml.load(path.read_text(encoding='utf-8-sig'), Loader=yaml.CSafeLoader)
            if not isinstance(data, dict):
                continue
            def prune(value):
                if isinstance(value, list):
                    return [prune(v) for v in value]
                if not isinstance(value, dict):
                    return value
                ignored={'data','model','models','texture','textures','appearances','appearance','variants','loot','events','entity_renderer','recipes'}
                return {k:prune(v) for k,v in value.items() if k not in ignored}
            data={k:prune(v) for k,v in data.items() if str(k).split('#')[0] in ('templates','items','blocks','config_factory')}
            documents.append((path, data))
            for section, definitions in data.items():
                if str(section).split('#')[0] == 'templates':
                    templates.update(definitions)

    def expand(value, arguments=None, depth=0):
        if depth > 40:
            raise ValueError('Recursive CE template')
        arguments = arguments or {}
        value = substitute(value, arguments)
        if isinstance(value, dict):
            if 'template' in value:
                selected = value['template']
                selected = selected if isinstance(selected, list) else [selected]
                args = dict(arguments, **value.get('arguments', {}))
                result = {}
                for key in selected:
                    if key in templates:
                        template = expand(templates[key], args, depth + 1)
                        if not isinstance(template, dict):
                            return template
                        result = merge(result, template)
                result = merge(result, {k: v for k, v in value.items() if k not in ('template', 'arguments', 'overrides')})
                result = merge(result, value.get('overrides', {}))
                return expand(result, args, depth + 1)
            return {k: expand(v, arguments, depth + 1) for k, v in value.items()}
        if isinstance(value, list):
            return [expand(v, arguments, depth + 1) for v in value]
        return value

    definitions = {}
    def collect(path, data):
        for section, entries in data.items():
            section = str(section).split('#')[0]
            if section == 'config_factory':
                for instance in entries['instances']:
                    collect(path, expand(entries['blueprint'], instance))
            elif section == 'blocks':
                for key, definition in entries.items():
                    definitions[key] = (path, expand(definition, {'__ID__': key.split(':', 1)[-1]}))
            elif section == 'items':
                for key, definition in entries.items():
                    item = expand(definition, {'__ID__': key.split(':', 1)[-1]})
                    behaviors = item.get('behaviors', item.get('behavior', []))
                    behaviors = behaviors if isinstance(behaviors, list) else [behaviors]
                    for behavior in behaviors:
                        if isinstance(behavior, dict) and isinstance(behavior.get('block'), dict):
                            definitions[key] = (path, behavior['block'])
    for path, data in documents:
        collect(path, data)

    rows = []
    for key, (path, block) in definitions.items():
        props = (block.get('states', block.get('state', {})) or {}).get('properties', {})
        product = 1
        for prop in props.values():
            kind = prop.get('type')
            if 'values' in prop:
                count = len(prop['values'])
            elif kind in ('boolean', 'double_block_half', 'half', 'horizontal_axis', 'single_block_half', 'hinge', 'bed_part'):
                count = 2
            elif kind in ('4-direction', 'horizontal_direction'):
                count = 4
            elif kind == 'direction':
                count = 6
            elif kind in ('axis', 'slab_type'):
                count = 3
            elif kind == 'stairs_shape':
                count = 5
            elif kind == 'sofa_shape':
                count = 6
            elif kind in ('int', 'integer'):
                count = len(prop['values']) if 'values' in prop else int(prop.get('max',15)) - int(prop.get('min',0)) + 1
            else:
                raise ValueError(f'Unknown state type: {key}: {prop}')
            product *= count
        rows.append({'id': key, 'states': product, 'properties': list(props), 'file': str(path)})
    return sorted(rows, key=lambda row: (-row['states'], row['id']))


if __name__ == '__main__':
    parser = argparse.ArgumentParser(__doc__)
    parser.add_argument('roots', type=Path, nargs='+')
    parser.add_argument('--json', type=Path)
    args = parser.parse_args()
    rows = inventory(args.roots)
    report = {'total': sum(row['states'] for row in rows), 'blocks': len(rows), 'definitions': rows}
    if args.json:
        args.json.write_text(json.dumps(report, indent=2, ensure_ascii=False), encoding='utf8')
    print(f"{report['blocks']} blocks, {report['total']} states")
    for row in rows[:30]:
        print(row['states'], row['id'], ','.join(row['properties']))
