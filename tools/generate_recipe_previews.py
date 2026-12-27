"""Build /ksrecipes menu data from the shipped 26.2 CraftEngine packs."""
import argparse
import json
from pathlib import Path
from string import Template

from ce_yaml import expand_static, load

ROOT = Path(__file__).resolve().parents[1]
MODULES = ('chinesefood', 'end', 'nether', 'worldliquor')
SECTIONS = {
    'recipes', 'kaleidoscope_tavern:recipes', 'kaleidoscope_tavern:barrel_recipes',
    # World Liquor reads freezer recipes from its live registry after each content reload.
    'kaleidoscope_tavern:pressing_recipes',
    'conditional_exact_foods', 'accurate_foods', 'stock_exact_foods', 'pot_exact_foods',
    'stock_flex_foods', 'pot_flex_foods', 'teapot_result', 'chopping_board_raws',
    'source_proportional_foods', 'kaleidoscope_nether:conditional_crafting',
    'kaleidoscope_nether:star_dust', 'kaleidoscope_nether:boot_anvil_upgrades',
}
FLEX = {'pot_flex_foods': 'pot', 'stock_flex_foods': 'stockpot'}
FLUID_SECTION = 'kaleidoscope_tavern:barrel_fluids'


def expand_instance(value, variables):
    if isinstance(value, str):
        # CE uses $$ for version-specific keys. Only substitute instance parameters.
        return Template(value).substitute(variables) if '${' in value else value
    if isinstance(value, list):
        return [expand_instance(v, variables) for v in value]
    if isinstance(value, dict):
        return {expand_instance(k, variables): expand_instance(v, variables) for k, v in value.items()}
    return value


def sections(doc):
    for key, values in doc.items():
        if key in SECTIONS or key == FLUID_SECTION:
            for rid, data in values.items():
                if data.get('enabled', True):
                    yield key, rid, data
        elif key.startswith('config_factory#'):
            blueprint = {k: v for k, v in values['blueprint'].items() if k in SECTIONS}
            if blueprint:
                for variables in values['instances']:
                    yield from sections(expand_instance(blueprint, variables))


def recipes(module, catalog=ROOT / 'catalog'):
    rows = []
    def menu_order(path):
        # World Liquor menus historically order features by name, independent of CE section.
        name = path.name.partition('.')[2] if module == 'worldliquor' else path.name
        return name, path.as_posix()

    for file in sorted((catalog / module / 'features').rglob('*.yml'), key=menu_order):
        rows.extend(sections(expand_static(load(file.read_bytes()) or {})))
    liquids = load((catalog / 'tavern/features/mixology/fluid.containers.yml').read_bytes())
    buckets = {}
    for key, item, data in [*sections(liquids), *rows]:
        if key == FLUID_SECTION:
            buckets[data['fluid']] = (item, data['empty'], data.get('amount', 1000))
    # A migrated source recipe can now be either exact (e.g. four joy meatballs) or proportional.
    sources = {(d['cook'], d['result']) for k, _, d in rows if k == 'source_proportional_foods'}
    for section, method in [('pot_exact_foods', 'pot'), ('stock_exact_foods', 'stockpot')]:
        sources.update((method, d['result']) for k, _, d in rows if k == section)
    for key, rid, data in rows:
        if key == FLUID_SECTION or key in FLEX and (FLEX[key], data['result']) in sources:
            continue
        if key == 'kaleidoscope_nether:conditional_crafting':
            data = dict(data['recipe'], requires=data['required-items'])
        if key == 'kaleidoscope_tavern:pressing_recipes':
            full, empty, amount = buckets[data['fluid']]
            times, remainder = divmod(amount, data['amount'])
            if remainder or times <= 0:
                raise ValueError(f'Non-integral pressing batch for {rid}')
            data = dict(data, result=full, carrier=empty, ingredients=data['ingredients'] * times)
        yield key, rid, data


METHODS = dict(shaped='工作台 · 有序', shapeless='工作台 · 无序', campfire_cooking='营火',
               smoking='烟熏炉', smelting='熔炉', smithing_transform='锻造台', brewing='酿造台',
               millstone='石磨', steamer='蒸笼', pot='炒锅', stockpot='汤锅', pot_exact_foods='炒锅',
               stock_exact_foods='汤锅', pot_flex_foods='炒锅 · 配比示例', stock_flex_foods='汤锅 · 配比示例',
               chopping_board_raws='砧板', teapot_result='茶壶', barrel_recipes='酒桶', shaker='雪克杯',
               stonecutting='切石机', pressing_recipes='果盆 · 压榨',
               star_dust='下界之星粉末', boot_anvil_upgrades='铁砧 · 熔岩行者')
LIQUIDS = {'minecraft:water': '水', 'minecraft:water_bucket': '水', 'minecraft:milk': '牛奶',
           'minecraft:milk_bucket': '牛奶', 'minecraft:lava': '岩浆', 'minecraft:lava_bucket': '岩浆',
           'kaleidoscope_tavern:grape_juice': '葡萄汁', 'kaleidoscope_end:dragon_breath_bucket': '龙息',
           'kaleidoscope_tavern:sweet_berries_juice': '甜浆果汁',
           'kaleidoscope_chinesefood:yellow_croaker_bucket': '黄花鱼桶'}


def choices(item, notes):
    if isinstance(item, list):
        return list(dict.fromkeys(option for entry in item for option in choices(entry, notes)))
    if isinstance(item, dict) and '$$>=1.21.9' in item:
        return choices(item['$$>=1.21.9'], notes)
    if isinstance(item, dict):
        if item['predicate'][0]['value']['potion'] != 'minecraft:water':
            raise ValueError(f'Unsupported ingredient predicate {item!r}')
        notes.append('药水瓶中装水')
        return choices(item['items'], notes)
    return [v.strip() for v in item.split('|') if v.strip() and v.strip() != 'minecraft:air']


def preview(key, rid, data):
    method = data.get('type') or data.get('station') or data.get('cook') or key.split(':')[-1]
    ingredients = data.get('ingredients', [])
    containers = data.get('carriers', [])
    notes = []
    result = data.get('result')
    count = data.get('result_count', data.get('count', 1))
    if isinstance(result, dict):
        count = result.get('count', count)
        result = result['id']
    if isinstance(result, str) and ' ' in result:
        result, count = result.split()
    if isinstance(result, list):
        entry, = result
        result, count, chance = entry.split()
        if chance != '100':
            notes.append(f'概率 {chance}%')
    if data.get('carrier'):
        containers = [data['carrier']]
    elif data.get('carrier_tag'):
        containers = ['kaleidoscopecookery:cooked_rice']
    if 'perfect' in data:
        ingredients = [item for item, qty in data['perfect'].items() for _ in range(qty)]
    if 'require' in data:
        item, *qty = data['require'].split()
        ingredients = [item] * (int(qty[0]) if qty else 1)
    if method == 'shaped':
        ingredients = [ingredients[ch] if ch != ' ' else '' for row in data['pattern'] for ch in row.ljust(3)]
    elif method == 'smithing_transform':
        ingredients = [data['template_type'], data['base'], data['addition']]
    elif method == 'brewing':
        container = data['container']
        if isinstance(container, dict):
            notes.append('基底药水 ' + container['predicate'][0]['potion'])
            container = container['items']
        ingredients = [container, data['ingredient']]
    elif method == 'shaker':
        containers = ['kaleidoscope_tavern:empty_glassware']
        notes.extend(['装入三份原料，空手拿起雪克杯', '手持摇制，再倒入放好的空酒杯'])
    elif method == 'pressing_recipes':
        notes.append(f"每次压榨 {data['amount']} mB，装满后用空桶取汁")
    elif method == 'star_dust':
        ingredients = ['kaleidoscope_nether:star_dust', ingredients]
    elif method == 'boot_anvil_upgrades':
        result = 'minecraft:netherite_boots'
        ingredients = [['minecraft:' + kind + '_boots' for kind in
                        ['leather', 'chainmail', 'iron', 'golden', 'diamond', 'netherite']], data['ingredient']]
        notes.append(f"为原靴子附加熔岩行者，消耗 {data['experience_cost']} 级经验")
    title = METHODS[method]
    if key == 'source_proportional_foods':
        title += ' · 按比例'
        notes.extend(['每格选一种不同食材，用量影响品质', '最佳配比随世界种子变化，产量为基础的 1～3 倍'])
    for field, label in [('time', '耗时（刻）'), ('unit_time', '基础酿造时间（刻）'), ('cooking_time', '烹饪（刻）'),
                         ('stir_fry_count', '翻炒次数'), ('rotations', '研磨圈数'), ('stage', '切割阶段')]:
        value = data.get(field)
        if isinstance(value, dict):
            value = value['$$<26.3']
        if value:
            notes.append(f'{label} {value}')
    if method != 'pressing_recipes':
        for liquid in data.get('liquid', []) + ([data['fluid']] if data.get('fluid') else []):
            notes.append('液体 ' + LIQUIDS.get(liquid, liquid))
    slots = [choices(item, notes) for item in ingredients]
    if not result or not any(slots):
        raise ValueError(f'Incomplete recipe {rid}')
    row = dict(id=rid, method=title, slots=slots, containers=choices(containers, notes),
               result=result, count=int(count), notes=notes)
    if 'requires' in data:
        row['requires'] = [[v] for v in data['requires']]
    elif key == 'conditional_exact_foods' or data.get('require_available_items'):
        row['requires'] = [list(group) for group in dict.fromkeys(tuple(s) for s in slots if s)] + [[result]]
    return row


def generate(module):
    rows = [preview(*row) for row in recipes(module)]
    if len({row['id'] for row in rows}) != len(rows):
        raise ValueError(f'Duplicate preview id in {module}')
    return rows


def render(rows):
    return '[\n' + ',\n'.join(json.dumps(row, ensure_ascii=False) for row in rows) + '\n]\n'


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--check', action='store_true', help='Fail on stale previews without writing any files.')
    parser.add_argument('--output', type=Path, default=ROOT / 'gameplay', help='Target gameplay directory.')
    options = parser.parse_args()
    stale = False
    for module in MODULES:
        rows = generate(module)
        path = options.output / module / 'resources/recipe-previews.json'
        content = render(rows)
        if options.check:
            if not path.is_file() or path.read_text('utf8') != content:
                print(f'Stale menu: {path}')
                stale = True
        else:
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(content, 'utf8', newline='\n')
        print(module, len(rows))
    return int(stale)


if __name__ == '__main__':
    raise SystemExit(main())
