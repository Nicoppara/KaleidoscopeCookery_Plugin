"""Use transparent fence/rod carriers without changing persisted trellis properties."""
from pathlib import Path
import yaml
from ce_yaml import load

ROOT = Path(__file__).resolve().parents[1]
AXES = {'single': 2, 'north_south': 4, 'east_west': 1, 'six_direction': 7,
        'cross_north_south': 6, 'cross_east_west': 3, 'cross_up_down': 5}


def carrier(shape, wet):
    water = str(wet).lower()
    if shape in ('east_west', 'north_south'):
        facing = 'east' if shape == 'east_west' else 'north'
        return f'minecraft:lightning_rod[facing={facing},powered=true,waterlogged={water}]'
    x, z = (str(bool(AXES[shape] & bit)).lower() for bit in (1, 4))
    return f'minecraft:nether_brick_fence[east={x},north={z},south={z},waterlogged={water},west={x}]'


def fix():
    path = ROOT / 'catalog/tavern/features/vineyard/crop.crops.yml'
    data = load(path.read_text(encoding='utf8'))
    for block in data['blocks'].values():
        if block.get('behavior', {}).get('type') != 'kaleidoscope_tavern:trellis':
            continue
        block['settings'].update(can_occlude=False, light_block=0, is_redstone_conductor=False)
        for name, appearance in block['states']['appearances'].items():
            shape, water = name.rsplit('/', 1)[-2:]
            if shape.startswith('single_stage'):
                shape = 'single'
            appearance.pop('auto_state', None)
            appearance.pop('model', None)
            appearance['state'] = carrier(shape, water == 'wet')
    show_path=ROOT / 'catalog/tavern/features/vineyard/display.grape_models.yml'
    shows = load(show_path.read_text(encoding='utf8'))['items'] if show_path.exists() else {}
    for block in data['blocks'].values():
        kind = block.get('behavior', {}).get('type')
        if kind not in ('kaleidoscope_tavern:grape_crop', 'kaleidoscope_tavern:wild_grapevine'):
            continue
        block['settings'].update(can_occlude=False, light_block=0, is_redstone_conductor=False)
        for appearance in block['states']['appearances'].values():
            if kind == 'kaleidoscope_tavern:grape_crop' and 'entity_renderer' not in appearance and 'model' not in appearance:
                appearance['state']='minecraft:pale_hanging_moss[tip=true]'
                continue
            model = appearance.pop('model', None)
            if model is None:
                model = 'kaleidoscope_tavern:block/' + appearance['entity_renderer']['item'].removeprefix('show:kaleidoscope_tavern/')
            model_path = model.split(':', 1)[1].removeprefix('block/')
            item = 'show:kaleidoscope_tavern/' + model_path
            shows[item] = {'material': 'minecraft:paper', 'model': model}
            appearance.pop('auto_state', None)
            appearance['state'] = 'minecraft:pale_hanging_moss[tip=' + ('false' if model_path.endswith('wild_grapevine_plant') else 'true') + ']'
            appearance['transparent'] = True
            appearance['entity_renderer'] = {'item': item, 'yaw': 0}
    path.write_text(yaml.safe_dump(data, sort_keys=False, allow_unicode=True, width=140), encoding='utf8')
    (ROOT / 'catalog/tavern/features/vineyard/display.grape_models.yml').write_text(
        yaml.safe_dump({'items': shows}, sort_keys=False, allow_unicode=True, width=140), encoding='utf8')


if __name__ == '__main__':
    fix()
