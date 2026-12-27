import json
from pathlib import Path
import unittest

from ce_yaml import load

ROOT = Path(__file__).resolve().parents[1] / 'catalog/chinesefood'
NS = 'kaleidoscope_chinesefood:'
ASSETS = ROOT / 'assets/kaleidoscope_chinesefood'


class FestivalPackTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.doc = load((ROOT / 'features/festival/recipe.new_year.yml').read_bytes())

    def test_usable_items_and_variants(self):
        expected = {'couplet': {'wall','wall_0_2','wall_1_1'},
                    'horizontal_scroll': {'wall','wall_0_1','wall_1_0','wall_2_0','wall_0_2','wall_1_1'},
                    'fu_character': {'wall','back','left','right','top','bottom'},
                    'firecracker': {'ground'}}
        for name, variants in expected.items():
            key = NS + name
            self.assertEqual(self.doc['recipes'][key]['result']['id'], key)
            behavior = self.doc['items'][key]['behavior']
            self.assertEqual(behavior['type'], NS+'festival_item')
            furniture = behavior['furniture']
            self.assertEqual(furniture['behaviors'], [{'type': NS+'festival'}])
            self.assertEqual(set(furniture['variants']), variants)
            self.assertEqual(furniture['loot']['pools'][0]['entries'], [{'type':NS+'festival_drop','item':key}])
            for frame in furniture['variants'].values():
                self.assertTrue(frame['hitboxes'])
                self.assertTrue(frame['elements'])
                for item in frame['elements']:
                    self.assertIn(item['item'], self.doc['items'])

    def test_models_and_textures(self):
        for item in self.doc['items'].values():
            if 'texture' in item:
                self.assertTrue((ASSETS / ('textures/'+item['texture'].split(':')[1]+'.png')).is_file())
                continue
            model = json.loads((ASSETS / ('models/'+item['model'].split(':')[1]+'.json')).read_bytes())
            for texture in model['textures'].values():
                self.assertTrue((ASSETS / ('textures/'+texture.split(':')[1]+'.png')).is_file())
