"""Check generated menus against the shipping packs."""
import json
import unittest
from collections import Counter

from generate_recipe_previews import MODULES, ROOT, generate, render


class RecipePreviewTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.tables = {module: generate(module) for module in MODULES}

    def test_menus_are_current(self):
        for module, rows in self.tables.items():
            with self.subTest(module=module):
                path = ROOT / 'gameplay' / module / 'resources/recipe-previews.json'
                self.assertEqual(render(rows), path.read_text('utf8'))
                for row in rows:
                    self.assertNotIn('${', json.dumps(row))
                    self.assertTrue(row['count'] > 0 and any(row['slots']), row['id'])
                    self.assertNotIn('minecraft:air', row['containers'])
                    for slot in row['slots']:
                        self.assertEqual(len(slot), len(set(slot)))
                        self.assertTrue(all('|' not in item and ':' in item for item in slot))

    def test_proportional_and_exact(self):
        rows = self.tables['chinesefood']
        self.assertEqual(sum('按比例' in row['method'] for row in rows), 31)
        self.assertFalse(any('配比示例' in row['method'] for row in rows))
        meatballs, = [row for row in rows if row['result'].endswith(':four_joy_meatballs')]
        self.assertEqual(len(meatballs['slots']), 5)
        self.assertEqual(meatballs['method'], '汤锅')
        soups = [row for row in rows if '液体 黄花鱼桶' in row['notes']]
        self.assertEqual(Counter(row['method'] for row in soups), {'汤锅': 2, '汤锅 · 按比例': 2})
        self.assertEqual(len({row['result'] for row in soups}), 2)
        pasta, = [row for row in self.tables['end'] if row['id'].endswith('/chorus_pasta')]
        self.assertEqual(sum('minecraft:chorus_fruit' in slot and 'kaleidoscope_end:chorus_seed' in slot
                             for slot in pasta['slots']), 3)

    def test_cabinet_blueprints_and_devices(self):
        rows = self.tables['worldliquor']
        methods = Counter(row['method'] for row in rows)
        self.assertEqual(methods['切石机'], 6)
        self.assertNotIn('冰柜', methods)  # Already supplied by the live freezer registry.
        self.assertEqual(methods['酒桶'], 19)
        self.assertEqual(sum(row['result'].endswith('_cabinet') for row in rows), 36)

    def test_juice_and_optional_content(self):
        rows = self.tables['nether']
        for color in ('crimson', 'warped'):
            juice, = [row for row in rows if row['id'].endswith('pressing_tub/' + color + '_bucket')]
            self.assertEqual(juice['slots'], [[f'kaleidoscope_nether:{color}_fruit']] * 8)
            self.assertEqual(juice['containers'], ['minecraft:bucket'])
            self.assertEqual(juice['result'], f'kaleidoscope_nether:{color}_bucket')
        for row in rows:
            self.assertEqual(':optional/' in row['id'], bool(row.get('requires')), row['id'])
