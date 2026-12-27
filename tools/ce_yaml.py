"""Read CE YAML booleans without treating event keys such as `on` as true."""
import copy
import re
import yaml

class Loader(getattr(yaml, 'CSafeLoader', yaml.SafeLoader)):
    yaml_implicit_resolvers = copy.deepcopy(yaml.SafeLoader.yaml_implicit_resolvers)

for key, rules in Loader.yaml_implicit_resolvers.items():
    Loader.yaml_implicit_resolvers[key] = [(tag, pattern) for tag, pattern in rules if tag != 'tag:yaml.org,2002:bool']
Loader.add_implicit_resolver('tag:yaml.org,2002:bool', re.compile(r'^(?:true|false|True|False|TRUE|FALSE)$'), list('tTfF'))

def load(text):
    return yaml.load(text, Loader=Loader)


def expand_static(data):
    """Resolve only the local, argument-free references created by compact_ce_config."""
    prefix = ':shared/'
    templates = {name: value for name, value in data.get('templates', {}).items() if prefix in name}

    def visit(value, seen=()):
        if isinstance(value, list):
            return [visit(item, seen) for item in value]
        if not isinstance(value, dict):
            return value
        if set(value) == {'template'} and isinstance(value['template'], str) and prefix in value['template']:
            key = value['template']
            if key in seen:
                raise ValueError(f'Recursive shared template {key}')
            return visit(templates[key], (*seen, key))
        return {k: visit(v, seen) for k, v in value.items()}

    result = dict(data)
    if templates:
        result['templates'] = {k: v for k, v in data['templates'].items() if k not in templates}
        if not result['templates']:
            del result['templates']
    return visit(result)
