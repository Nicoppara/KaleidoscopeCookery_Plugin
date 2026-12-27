"""Checks the persisted state budget and transparent carriers for all trellis variants."""
from pathlib import Path
import unittest
from ce_yaml import load

ROOT = Path(__file__).resolve().parents[1]


class TrellisRenderingTest(unittest.TestCase):
    def test_existing_properties_and_all_growth_water_shapes(self):
        data = load((ROOT / 'catalog/tavern/features/vineyard/crop.crops.yml').read_text(encoding='utf8'))
        checked = 0
        for block in data['blocks'].values():
            if block.get('behavior', {}).get('type') != 'kaleidoscope_tavern:trellis':
                continue
            states = block['states']
            self.assertEqual({'type', 'waterlogged','age'}, set(states['properties']))
            self.assertEqual(0,states['properties']['age']['max'])
            self.assertEqual(7, len(states['properties']['type']['values']))
            self.assertEqual(14, len(states['variants']))
            self.assertFalse(block['settings']['can_occlude'])
            self.assertEqual(0, block['settings']['light_block'])
            for selector, variant in states['variants'].items():
                props = dict(pair.split('=') for pair in selector.split(','))
                appearance = states['appearances'][variant['appearance']]
                shape, wet = props['type'], props['waterlogged']
                self.assertTrue(appearance['transparent'])
                self.assertNotIn('entity_renderer', appearance)  # Dynamic renderer reads the shared block entity.
                self.assertNotIn('auto_state', appearance)
                carrier = appearance['state']
                self.assertIn(f'waterlogged={wet}', carrier)
                if shape in ('east_west', 'north_south'):
                    self.assertTrue(carrier.startswith('minecraft:lightning_rod['))
                    self.assertIn('facing=' + ('east' if shape == 'east_west' else 'north'), carrier)
                else:
                    self.assertTrue(carrier.startswith('minecraft:nether_brick_fence['))
                    x = shape in ('cross_east_west', 'cross_up_down', 'six_direction')
                    z = shape in ('cross_north_south', 'cross_up_down', 'six_direction')
                    for side, value in (('east', x), ('west', x), ('north', z), ('south', z)):
                        self.assertIn(f'{side}={str(value).lower()}', carrier)
                if wet == 'true':
                    self.assertEqual('water', variant['settings']['fluid_state'])
                checked += 1
        self.assertEqual(14, checked)

    def test_grapes_share_moss_carriers_and_keep_every_stage_model(self):
        data = load((ROOT / 'catalog/tavern/features/vineyard/crop.crops.yml').read_text(encoding='utf8'))
        items = load((ROOT / 'catalog/tavern/features/vineyard/display.grape_models.yml').read_text(encoding='utf8'))['items']
        self.assertEqual(20, len(items))
        for item in items.values():
            namespace, path = item['model'].split(':')
            self.assertTrue((ROOT / f'catalog/tavern/assets/{namespace}/models/{path}.json').is_file())
        for suffix in ['grape_crop', 'wild_grapevine', 'wild_grapevine_plant']:
            block = data['blocks']['kaleidoscope_tavern:' + suffix]
            self.assertTrue(all(prop.get('min',0)==prop.get('max',0) and len(prop.get('values',[0]))==1 for prop in block['states']['properties'].values()))
            appearance = next(iter(block['states']['appearances'].values()))
            self.assertEqual('minecraft:pale_hanging_moss[tip=' + ('false' if suffix.endswith('_plant') else 'true') + ']', appearance['state'])
            self.assertTrue(appearance['transparent'])
            self.assertNotIn('auto_state', appearance)
            if suffix == 'grape_crop': self.assertNotIn('entity_renderer', appearance)
        self.assertEqual(4, len(data['blocks']))

    def test_dynamic_trellis_models_cover_all_strains_shapes_and_stages(self):
        items=load((ROOT/'catalog/tavern/features/index/item.items.yml').read_text(encoding='utf8'))['items']
        shapes=['single','north_south','east_west','six_direction','cross_north_south','cross_east_west','cross_up_down']
        for strain in ['trellis','grapevine_trellis','ice_grapevine_trellis','gold_grapevine_trellis']:
            for shape in shapes:
                suffixes=[shape] if shape!='single' or strain=='trellis' else ['single_stage'+str(i) for i in range(4)]
                for suffix in suffixes:
                    self.assertIn(f'show:kaleidoscope_tavern/plant/{strain}/{suffix}',items)


if __name__ == '__main__':
    unittest.main()
