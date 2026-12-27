"""Compare authored brewing, juicing, mixology and ordered skewer recipes with local upstream checkouts."""
from pathlib import Path
import argparse
import json
from ce_yaml import load

ROOT = Path(__file__).resolve().parents[1]


def normalize(value):
    return value.replace('kaleidoscope_cookery:', 'kaleidoscopecookery:')


def ingredient(value):
    if isinstance(value, list):
        return tuple(sorted({item for child in value for item in ingredient(child)}))
    if isinstance(value, dict):
        return ingredient('#' + value['tag'] if 'tag' in value else value['item'])
    return tuple(sorted(normalize(item) for item in value.split('|')))


def audit(tavern, grilling):
    checks = {}
    differences = []

    def equal(label, field, actual, expected):
        if actual != expected:
            differences.append(dict(recipe=label, field=field, actual=actual, expected=expected))

    recipes = tavern / 'src/generated/resources/data/kaleidoscope_tavern/recipes'
    configuration = ROOT / 'catalog/tavern/features'
    for kind, filename, key in [
        ('barrel', 'cellar/recipe.barrel.yml', 'kaleidoscope_tavern:barrel_recipes'),
        ('pressing_tub', 'cellar/recipe.pressing_tub.yml', 'kaleidoscope_tavern:pressing_recipes'),
        ('shaker', 'mixology/recipe.workstations.yml', 'kaleidoscope_tavern:recipes'),
    ]:
        entries = load((configuration / filename).read_text(encoding='utf8'))[key]
        files = sorted((recipes / kind).glob('*.json'))
        if not files:
            raise ValueError('Missing upstream recipes: ' + str(recipes / kind))
        checks[kind] = len(files)
        for path in files:
            source = json.loads(path.read_text(encoding='utf8'))
            label = kind + '/' + path.stem
            target = next((value for name, value in entries.items()
                           if name.endswith('/' + path.stem) or name.endswith('shake_' + path.stem)), None)
            if target is None:
                differences.append(dict(recipe=label, field='missing'))
                continue
            wanted = [source['ingredient']] if kind == 'pressing_tub' else source.get('ingredients', [])
            equal(label, 'ingredients', sorted(map(ingredient, target.get('ingredients', []))), sorted(map(ingredient, wanted)))
            if kind != 'shaker':
                equal(label, 'fluid', target['fluid'], source['fluid'])
            if kind == 'pressing_tub':
                equal(label, 'amount', target['amount'], source['fluid_amount'])
            elif kind == 'shaker':
                equal(label, 'result', normalize(target['result']), normalize(source['result']['item']))
                equal(label, 'result_count', target.get('count', 1), source['result'].get('count', 1))
            else:
                equal(label, 'result', target['result'], source['result']['item'])
                if kind == 'barrel':
                    equal(label, 'carriers', ingredient(target['carriers']), ingredient(source['carrier']))
                    equal(label, 'unit_time', target['unit_time'], source.get('unit_time', 2400))

    drink_effects = tavern / 'src/generated/resources/data/kaleidoscope_tavern/datamap/drink_effect'
    profiles = load((ROOT / 'catalog/tavern/features/drinking/effect.food_effects.yml').read_text(encoding='utf8'))['kaleidoscope_tavern:effects']
    files = sorted(drink_effects.glob('*.json'))
    if not files:
        raise ValueError('Missing upstream drink effects: ' + str(drink_effects))
    source_drinks = {f'kaleidoscope_tavern:{path.stem}' for path in files}
    checks['drink_effects'] = len(files)
    for path in files:
        source = json.loads(path.read_text(encoding='utf8'))
        label = f'kaleidoscope_tavern:{path.stem}'
        target = profiles.get(label)
        if target is None:
            differences.append(dict(recipe=label, field='missing_drink_effect'))
            continue
        equal(label, 'duration_unit', target.get('duration-unit'), 'seconds')
        levels = target.get('levels', {})
        equal(label, 'quality_levels', len(levels), len(source['effects']))
        for level, source_effects in enumerate(source['effects'], 1):
            actual = sorted((normalize(effect['effect']), effect.get('duration', 0), effect.get('amplifier', 0), effect.get('probability', 1.0))
                            for effect in levels.get(str(level), []))
            expected = sorted((normalize(effect['effect']), effect.get('duration', 0), effect.get('amplifier', 0), effect.get('probability', 1.0))
                              for effect in source_effects)
            equal(label, f'level_{level}_effects', actual, expected)
    for label in sorted(set(profiles) - source_drinks):
        differences.append(dict(recipe=label, field='extra_drink_effect'))

    source = json.loads((grilling / 'common/src/main/resources/data/kaleidoscope_grilling/grilling/skewers.json').read_text(encoding='utf8'))
    targets = load((ROOT / 'catalog/grilling/features/skewers/recipe.skewers.yml').read_text(encoding='utf8'))['kaleidoscope_grilling:skewers']
    authored = [entry for entry in source['skewers'] if entry.get('ingredients')]
    checks['ordered_skewers'] = len(authored)
    for entry in authored:
        label = entry['id']
        target = targets.get(label)
        if target is None:
            differences.append(dict(recipe=label, field='missing'))
            continue
        # Skewers are ordered, unlike barrel/shaker ingredients.
        equal(label, 'ingredients', list(map(ingredient, target['ingredients'])), list(map(ingredient, entry['ingredients'])))
        equal(label, 'cooked_result', target.get('cooked_result', ''), entry.get('cooked_result', ''))
        equal(label, 'threading_result', target.get('threading_result', ''), entry.get('threading_result', ''))

    # The upstream data uses two implementation paths for fixed-food effects:
    # CE effect profiles for custom effects, and item consume events for vanilla effects.
    profiles = load((ROOT / 'catalog/grilling/features/index/effect.food_effects.yml').read_text(encoding='utf8'))['kaleidoscope_grilling:effects']
    items = load((ROOT / 'catalog/grilling/features/index/item.items.yml').read_text(encoding='utf8'))['items']
    def collect_potion_effects(value):
        found = []
        if isinstance(value, dict):
            if value.get('type') == 'potion_effect':
                found.append(value)
            for child in value.values(): found.extend(collect_potion_effects(child))
        elif isinstance(value, list):
            for child in value: found.extend(collect_potion_effects(child))
        return found
    effect_count = 0
    for entry in source['skewers']:
        effect = entry.get('effect', '')
        seconds = entry.get('effect_seconds', 0)
        if not effect or seconds <= 0: continue
        label = entry['id']; expected = normalize(effect); profile = profiles.get(label)
        if profile is not None:
            values = profile.get('levels', {}).get('1', [])
            equal(label, 'food_effect_count', len(values), 1)
            if values:
                equal(label, 'food_effect', normalize(values[0]['effect']), expected)
                equal(label, 'food_effect_duration_seconds', values[0]['duration'], seconds)
                equal(label, 'food_effect_amplifier', values[0].get('amplifier', 0), 0)
            equal(label, 'duplicate_item_effects', len(collect_potion_effects(items.get(label, {}).get('events', []))), 0)
        else:
            values = collect_potion_effects(items.get(label, {}).get('events', []))
            equal(label, 'food_effect_count', len(values), 1)
            if values:
                equal(label, 'food_effect', normalize(values[0]['potion_effect']), expected)
                equal(label, 'food_effect_duration_ticks', values[0]['duration'], seconds * 20)
                equal(label, 'food_effect_amplifier', values[0].get('amplifier', 0), 0)
        effect_count += 1
    checks['fixed_skewer_effects'] = effect_count
    return dict(checked=checks, differences=differences)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(__doc__)
    parser.add_argument('--tavern', type=Path, default=ROOT / '.tmp/upstream-tavern-20261207')
    parser.add_argument('--grilling', type=Path, default=ROOT / '.tmp/upstream-grilling-20261208')
    args = parser.parse_args()
    report = audit(args.tavern, args.grilling)
    (ROOT / 'build/upstream-recipe-audit.json').write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding='utf8')
    print(json.dumps(report, ensure_ascii=True))
    raise SystemExit(bool(report['differences']))
