"""Manual pack migration; never run from a plugin lifecycle hook."""
from pathlib import Path
import yaml
from ce_yaml import load

ROOT = Path(__file__).resolve().parents[1]


def read(relative):
    path = ROOT / relative
    return path, load(path.read_text(encoding='utf8'))


def save(path, data):
    path.write_text(yaml.safe_dump(data, allow_unicode=True, sort_keys=False, width=120), encoding='utf8')


def compact():
    path, data = read('catalog/grilling/features/rack/appliance.advanced_rack.yml')
    state = data['blocks']['kaleidoscope_grilling:advanced_rack']['states']
    state['properties'].pop('spice_level', None)
    state['appearances'] = {'device': {'state': 'minecraft:barrier', 'transparent': True}}
    state['variants'] = {'': {'appearance': 'device'}}
    save(path, data)
    path, data = read('catalog/grilling/features/pantry/appliance.oil_pot.yml')
    state = data['blocks']['kaleidoscope_grilling:oil_pot']['states']
    state['properties'].pop('oil', None)
    state['appearances'] = {'device': {'state': {'$$>=1.21.9': 'minecraft:iron_chain', '$$<1.21.9': 'minecraft:chain'}, 'transparent': True}}
    state['variants'] = {'': {'appearance': 'device'}}
    save(path, data)
    shows = {f'show:kaleidoscope_grilling/advanced_rack/{i}': {
        'material': 'minecraft:paper', 'model': f'kaleidoscope_grilling:block/advanced_rack_{i}'} for i in range(5)}
    save(ROOT / 'catalog/grilling/features/grill/display.device_models.yml', {'items': shows})

    path, data = read('catalog/tavern/features/interior/furniture.decorations.yml')
    shows = {}
    for key, block in data['blocks'].items():
        if block.get('behavior', {}).get('type') != 'kaleidoscope_tavern:incense':
            continue
        name = key.split(':', 1)[1]
        state = block['states']
        state['properties'].pop('facing', None)
        state['appearances'] = {'device': {'state': 'minecraft:barrier', 'transparent': True}}
        state['variants'] = {'': {'appearance': 'device'}}
        for mode, folder in [('closed', 'incense'), ('open', 'incense_open')]:
            shows[f'show:kaleidoscope_tavern/incense/{name}/{mode}'] = {
                'material': 'minecraft:paper', 'model': f'kaleidoscope_tavern:block/deco/{folder}/{name}'}
    save(path, data)
    save(ROOT / 'catalog/tavern/features/cellar/display.device_models.yml', {'items': shows})

    path, data = read('catalog/tavern/features/lighting/appliance.string_lights.yml')
    shared = 'kaleidoscope_tavern:string_lights_colorless'
    block = data['blocks'][shared]
    block['behavior']['palette'] = True
    for appearance in block['states']['appearances'].values():
        appearance.pop('entity_renderer', None)
    block['loot'] = {'pools': [{'rolls': 1, 'entries': [{'type': 'kaleidoscope_tavern:light_item'}]}]}
    for key in list(data['blocks']):
        if key.startswith('kaleidoscope_tavern:string_lights_') and key != shared:
            del data['blocks'][key]
    save(path, data)


if __name__ == '__main__':
    compact()
