"""Manual pack migration: share carriers while retaining all gameplay states."""
from pathlib import Path
import copy
import yaml
from ce_yaml import load

ROOT = Path(__file__).resolve().parents[1]
WIRE = {'type': 'lower_tripwire', 'id': 'kaleidoscope:thin_entity_carrier'}
LAMPS = ('bell_pendant_lamp', 'yellow_pendant_lamp', 'blue_pendant_lamp')


def save(path, document):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(yaml.safe_dump(document, allow_unicode=True, sort_keys=False, width=120), encoding='utf8')


def attributes(key):
    return dict(value.split('=', 1) for value in key.split(','))


def renderer(item, yaw):
    return {'item': item, 'yaw': yaw, 'display_context': 'none'}


def compact():
    path = ROOT/'catalog/tavern/features/interior/furniture.decorations.yml'
    data = load(path.read_text(encoding='utf8'))
    models = {}
    for name in LAMPS:
        block = data['blocks']['kaleidoscope_tavern:'+name]
        for key, appearance in block['states']['appearances'].items():
            values = attributes(key)
            half = 'top' if values['half'] == 'upper' else 'bottom'
            item = f'show:kaleidoscope_tavern/pendant_lamp/{name}/{half}'
            models[item] = {'material': 'minecraft:paper', 'model': f'kaleidoscope_tavern:block/deco/{name}/{half}'}
            appearance.clear()
            appearance.update(state='minecraft:weeping_vines[age=24]', model='kaleidoscope_tavern:block/deco/pendant_anchor', transparent=True,
                               entity_renderer=renderer(item, {'north':0, 'east':90, 'south':180, 'west':270}[values['facing']]))
    save(path, data)
    save(ROOT/'catalog/tavern/features/cellar/display.directional_models.yml', {'items':models})

    path = ROOT/'catalog/tavern/features/cellar/appliance.workstations.yml'
    data = load(path.read_text(encoding='utf8'))
    block = data['blocks']['kaleidoscope_tavern:tap']
    for key, appearance in block['states']['appearances'].items():
        values = attributes(key)
        item = 'show:kaleidoscope_tavern/tap/'+('open' if values['open']=='true' else 'close')
        appearance.clear()
        appearance.update(state=f"minecraft:light[level=0,waterlogged={values['waterlogged']}]", transparent=True,
                           entity_renderer=renderer(item, ({'north':0, 'east':90, 'south':180, 'west':270}[values['facing']]+180)%360))
    save(path, data)

    path = ROOT/'catalog/grilling/features/grill/appliance.workstations.yml'
    data = load(path.read_text(encoding='utf8'))
    block = data['blocks']['kaleidoscope_grilling:grill']
    models = {}
    for key, appearance in block['states']['appearances'].items():
        values = attributes(key)
        model = 'grill_'+('legged' if values['legged']=='true' else 'flat')+('_lit' if values['lit']=='true' else '')
        item = 'show:kaleidoscope_grilling/'+model
        models[item] = {'material':'minecraft:paper', 'model':'kaleidoscope_grilling:block/'+model}
        appearance.clear()
        appearance.update(state='minecraft:iron_trapdoor[open=false,half=bottom,powered=true]', transparent=True,
                           entity_renderer=renderer(item, {'north':0, 'east':90, 'south':180, 'west':270}[values['facing']]))
    save(path,data)
    save(ROOT/'catalog/grilling/features/grill/display.directional_models.yml', {'items':models})

    path = ROOT/'catalog/cookery/features/tea/furniture.teapot.yml'
    data = load(path.read_text(encoding='utf8'))
    data['templates']['kaleidoscopecookery:appearance/tea_coaster']['auto_state'] = copy.deepcopy(WIRE)
    save(path, data)


if __name__ == '__main__':
    compact()
