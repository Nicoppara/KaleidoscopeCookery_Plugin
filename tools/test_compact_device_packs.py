"""Integration checks for the manually installed packs and their physical-state budget."""
from pathlib import Path
import itertools
import unittest
import yaml
from ce_yaml import load

ROOT = Path(__file__).resolve().parents[1]
COLORS = 'black blue brown cyan gray green light_blue light_gray lime magenta orange pink purple red white yellow'.split()


def document(module, relative):
    return load((ROOT / f'catalog/{module}/features' / relative).read_text(encoding='utf8'))


def assert_model(test, module, path):
    namespace, name = path.split(':', 1)
    test.assertTrue((ROOT / f'catalog/{module}/assets' / namespace / 'models' / (name + '.json')).is_file(), path)


class CompactDevicePacksTest(unittest.TestCase):
    def test_all_seventeen_lights_keep_their_placeable_items_and_models(self):
        data = document('tavern', 'lighting/appliance.string_lights.yml')
        keys = {f'kaleidoscope_tavern:string_lights_{color}' for color in COLORS + ['colorless']}
        self.assertEqual(keys, set(data['items']))
        self.assertEqual({'kaleidoscope_tavern:string_lights_colorless'}, set(data['blocks']))
        for key, item in data['items'].items():
            assert_model(self, 'tavern', item['model'])
            furniture = item['behavior']['furniture']
            self.assertEqual(['left_click', 'furniture_break'], [event['on'] for event in furniture['events']])
            self.assertEqual(key, furniture['settings']['item'])
            self.assertEqual('furniture_item', furniture['loot']['pools'][0]['entries'][0]['type'])
            for variant in furniture['variants'].values():
                self.assertTrue(variant['hitboxes'])

    def test_shared_light_preserves_every_orientation_water_and_light_combination(self):
        data = document('tavern', 'lighting/appliance.string_lights.yml')
        block = data['blocks']['kaleidoscope_tavern:string_lights_colorless']
        self.assertTrue(block['behavior']['palette'])
        self.assertEqual(15, block['settings']['luminance'])
        self.assertEqual({'facing', 'waterlogged'}, set(block['states']['properties']))
        for facing, wet in itertools.product(['north', 'south', 'east', 'west'], ['false', 'true']):
            variant = block['states']['variants'][f'facing={facing},waterlogged={wet}']
            appearance = block['states']['appearances'][variant['appearance']]
            self.assertEqual(f'minecraft:light[level=15,waterlogged={wet}]', appearance['state'])
            self.assertNotIn('entity_renderer', appearance)
            self.assertEqual(f'kaleidoscope_tavern:light_break/{facing}', variant['settings']['destroy_stages']['template'])
            if wet == 'true':
                self.assertEqual('water', variant['settings']['fluid_state'])
        self.assertEqual('kaleidoscope_tavern:light_item', block['loot']['pools'][0]['entries'][0]['type'])

    def test_rack_and_pot_visuals_resolve_without_reintroducing_state_products(self):
        shows = document('grilling', 'grill/display.device_models.yml')['items']
        self.assertEqual(5, len(shows))
        for item in shows.values():
            assert_model(self, 'grilling', item['model'])
        for feature, name in [('rack', 'advanced_rack'), ('pantry', 'oil_pot')]:
            block = document('grilling', f'{feature}/appliance.{name}.yml')['blocks'][f'kaleidoscope_grilling:{name}']
            self.assertFalse(block['states']['properties'])
            self.assertEqual({''}, set(block['states']['variants']))
            self.assertEqual(f'kaleidoscope_grilling:{name}', block['behavior']['type'])
            self.assertTrue(block['states']['appearances']['device']['transparent'])
            self.assertTrue(all('entity_renderer' not in value for value in block['states']['appearances'].values()))

        self.assertEqual({f'show:kaleidoscope_grilling/advanced_rack/{level}' for level in range(5)}, set(shows))
        pots = document('grilling', 'index/item.items.yml')['items']
        for oil in ('empty', 'fat', 'canola', 'secret_chili', 'premium_chili'):
            model = pots['show:kaleidoscope_grilling/oil_pot/' + oil]['model']
            if oil == 'premium_chili':
                self.assertEqual('composite', model['type'])
                self.assertEqual(2, len(model['models']))
                for layer in model['models']:
                    assert_model(self, 'grilling', layer)
            else:
                assert_model(self, 'grilling', model)

    def test_colliding_drinks_are_backed_by_real_items_and_never_pick_display_helpers(self):
        hitbox = document('tavern', 'mixology/appliance.drink_collision.yml')['furniture']['kaleidoscope_tavern:drink_collision']
        self.assertNotIn('item', hitbox['settings'])
        self.assertEqual([{'type': 'kaleidoscope_tavern:drink_collision'}], hitbox['behaviors'])
        self.assertTrue(all(box['interactive'] and box['interaction_entity'] for box in hitbox['variants']['ground']['hitboxes']))
        blocks = {}
        items = {}
        for module in ('tavern', 'worldliquor'):
            for path in (ROOT / f'catalog/{module}/features').rglob('*.yml'):
                text = path.read_text('utf8')
                if 'kaleidoscope_tavern:drink' not in text and 'show:kaleidoscope_tavern/drink/' not in text:
                    continue
                data = load(text)
                items.update(data.get('items', {}))
                for key, block in data.get('blocks', {}).items():
                    behavior = block.get('behavior')
                    if not isinstance(behavior, dict) or behavior.get('type') != 'kaleidoscope_tavern:drink':
                        continue
                    self.assertTrue(behavior.get('collision_furniture', True), key)
                    appearances = data['templates'][block['states']['template']]['appearances']
                    for wet in ('false', 'true'):
                        self.assertEqual('minecraft:light[level=0,waterlogged=' + wet + ']', appearances[wet]['state'], key)
                        self.assertTrue(appearances[wet]['transparent'], key)
                blocks.update((key, block['behavior']) for key, block in data.get('blocks', {}).items()
                              if isinstance(block.get('behavior'), dict) and block['behavior'].get('type') == 'kaleidoscope_tavern:drink')
        self.assertTrue({'kaleidoscope_tavern:wine', 'kaleidoscope_tavern:empty_glassware',
                         'kaleidoscope_tavern:potion_bottle', 'kaleidoscope_world_liquor:highball'} <= blocks.keys())
        for block, behavior in blocks.items():
            stored = behavior.get('stored_item', block)
            if not stored.startswith('minecraft:'):
                self.assertEqual(block, items[stored]['behavior']['block'])
            model = block.removeprefix('kaleidoscope_tavern:').replace(':', '/')
            for count in range(1, behavior['max_count'] + 1):
                self.assertIn(f'show:kaleidoscope_tavern/drink/{model}/{count}', items)

    def test_incense_keeps_redstone_modes_and_both_models(self):
        data = document('tavern', 'interior/furniture.decorations.yml')
        shows = document('tavern', 'cellar/display.device_models.yml')['items']
        incense = {key: value for key, value in data['items'].items() if key.endswith('_incense')}
        self.assertEqual(8, len(incense))
        for key, item in incense.items():
            self.assertNotIn(key,data['blocks'])
            self.assertEqual('furniture_item',item['behavior']['type'])
            furniture=item['behavior']['furniture']
            self.assertEqual({'ground','open'},set(furniture['variants']))
            self.assertEqual('kaleidoscope_tavern:incense',furniture['behaviors'][0]['type'])
            for mode in ['open', 'closed']:
                item = shows[f'show:kaleidoscope_tavern/incense/{key.split(":", 1)[1]}/{mode}']
                assert_model(self, 'tavern', item['model'])

    def test_seasoning_bottles_share_one_interactive_furniture_hitbox(self):
        data = document('grilling', 'pantry/appliance.seasoning.yml')
        key = 'kaleidoscope_grilling:seasoning_bottle'
        self.assertNotIn(key, data.get('blocks', {}))
        bottle = data['furniture'][key]
        self.assertEqual('kaleidoscope_grilling:empty_seasoning_bottle', bottle['settings']['item'])
        self.assertEqual([{'type': key}], bottle['behaviors'])
        hitbox, = bottle['variants']['ground']['hitboxes']
        self.assertEqual('interaction', hitbox['type'])
        self.assertTrue(hitbox['interactive'] and hitbox['blocks_building'])
        self.assertEqual((0.625, 0.5), (hitbox['width'], hitbox['height']))


if __name__ == '__main__':
    unittest.main()
