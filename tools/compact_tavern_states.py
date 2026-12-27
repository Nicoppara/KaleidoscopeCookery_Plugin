"""Build-time content migration: remove state products already represented by block entity data."""
from pathlib import Path
import copy
import yaml
from ce_yaml import load

ROOT = Path(__file__).resolve().parents[1]
PACK = ROOT / 'catalog/tavern/features'


def save(path, data):
    path.write_text(yaml.safe_dump(data, allow_unicode=True, sort_keys=False, width=120), encoding='utf8')


def main():
    press_path=ROOT / 'catalog/grilling/features/pantry/appliance.oil_press.yml'
    press_data=load(press_path.read_text(encoding='utf8'))
    press=press_data['blocks']['kaleidoscope_grilling:oil_press']
    press['states']['properties']={'facing':{'type':'4-direction','default':'north'}}
    appearance=copy.deepcopy(next(iter(press['states']['appearances'].values())))
    appearance.pop('entity_renderer',None)
    press['states']['appearances']={'device':appearance}
    press['states']['variants']={'':{'appearance':'device'}}
    save(press_path,press_data)
    path = PACK / 'mixology/appliance.drinks.yml'
    data = load(path.read_text(encoding='utf8'))
    for block in data['blocks'].values():
        for name in ('count', 'facing'):
            block['states']['properties'].pop(name, None)
    save(path, data)

    path = PACK / 'cellar/appliance.workstations.yml'
    data = load(path.read_text(encoding='utf8'))
    barrel = data['blocks']['kaleidoscope_tavern:barrel']
    parts = [f'part_{y}_{i}' for y in range(3) for i in range(9) if (y, i) != (0, 4)]
    values = ['legacy', 'root_open', 'root_closed']
    barrel['states']['properties'] = {
        'facing': {'type': '4-direction', 'default': 'north'},
        'part': {'type': 'string', 'values': values, 'default': 'legacy'},
    }
    variants = {'part=legacy': {'appearance': 'legacy'}}
    for direction in ('north', 'east', 'south', 'west'):
        for opened in (True, False):
            variants[f"part=root_{'open' if opened else 'closed'},facing={direction}"] = {'appearance': f'{direction}_{str(opened).lower()}'}
    barrel['states']['variants'] = variants
    barrel['loot']['pools'][0]['entries'][0]['conditions'] = [{'type': 'kaleidoscope_tavern:barrel_root'}]
    part = copy.deepcopy(barrel)
    part['loot'] = {'pools': []}
    part['states'] = {'properties': {'part': {'type': 'string', 'values': parts, 'default': parts[0]}},
                      'appearances': {'part': copy.deepcopy(barrel['states']['appearances']['part'])},
                      'variants': {'': {'appearance': 'part'}}}
    data['blocks']['kaleidoscope_tavern:barrel_part'] = part
    save(path, data)

    path = PACK / 'interior/furniture.decorations.yml'
    data = load(path.read_text(encoding='utf8'))
    sofas = [key for key in data['blocks'] if key.endswith('_sofa')]
    shared = 'kaleidoscope_tavern:black_sofa'
    block = data['blocks'][shared]
    block['behavior']['palette'] = True
    block['loot'] = {'pools': [{'rolls': 1, 'entries': [{'type': 'kaleidoscope_tavern:sofa_item'}]}]}
    for key in sofas:
        data['items'][key]['behavior']['block'] = shared
        if key != shared:
            del data['blocks'][key]
    stools = [key for key in data['blocks'] if key.endswith('_bar_stool')]
    shared = 'kaleidoscope_tavern:black_bar_stool'
    data['blocks'][shared]['behavior']['palette'] = True
    data['blocks'][shared]['loot'] = {'pools': [{'rolls': 1, 'entries': [{'type': 'kaleidoscope_tavern:sofa_item'}]}]}
    for key in stools:
        data['items'][key]['behavior']['block'] = shared
        if key != shared:
            del data['blocks'][key]
    save(path, data)


if __name__ == '__main__':
    main()
