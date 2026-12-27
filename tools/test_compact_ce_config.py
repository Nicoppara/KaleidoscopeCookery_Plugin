"""Ensure local CE templates are reversible and drink carriers retain their gameplay state."""
from collections import Counter
import json
import unittest

from ce_yaml import expand_static, load
from compact_ce_config import PLANS, ROOT, compact


class CompactCeConfigTest(unittest.TestCase):
    def test_numeric_types_conditions_and_non_static_templates_survive(self):
        path = 'grilling/features/skewers/item.skewer_plate.yml'
        block = """    model:
      template: test:other
      overrides:
        transformation:
          - -0.0
          - 0.125
          - 0
          - 0
          - 1.0
          - 0
          - 0
          - 0
          - 1.25
          - 0
          - 0
          - 0
          - 0
          - 0
          - 0
          - 1.0
    $$>=1.21.2:
      when: ['01', '02']
"""
        before = 'items:\n' + ''.join(f'  test:item_{i}:\n' + block for i in range(4))
        after = compact(path, before)
        self.assertIn(':shared/plate/transformation_01', after)
        self.assertEqual(json.dumps(load(before)), json.dumps(expand_static(load(after))))
        self.assertEqual(after, compact(path, after))

    def test_missing_or_recursive_template_cannot_silently_hide_a_value(self):
        ref = {'template': 'test:shared/drink/states_01'}
        with self.assertRaises(KeyError):
            expand_static({'blocks': {'test:unknown': ref}})
        with self.assertRaises(ValueError):
            expand_static({'templates': {ref['template']: ref}, 'blocks': {'test:loop': ref}})

    def test_shipped_shared_references_are_local_and_unique(self):
        definitions = set()
        drinks = Counter()
        vanilla = {
            'dragon_breath_bottle': 'minecraft:dragon_breath', 'honey_bottle': 'minecraft:honey_bottle',
            'potion_bottle': 'minecraft:potion', 'water_bottle': 'minecraft:potion',
            'xp_bottle': 'minecraft:experience_bottle',
        }
        for path, (kind, _) in PLANS.items():
            data = load((ROOT / path).read_text('utf8'))
            for key in data.get('templates', {}):
                self.assertNotIn(key, definitions, path)
                definitions.add(key)
            expanded = expand_static(data)
            if kind not in ('drink', 'bottle', 'cocktail'):
                continue
            for key, value in expanded['blocks'].items():
                behavior = value['behavior']
                self.assertEqual('kaleidoscope_tavern:drink', behavior['type'], key)
                self.assertEqual(behavior['bottled'], behavior['max_count'] > 1, key)
                if key.startswith('kaleidoscope_tavern:') and key.split(':')[1] in vanilla:
                    self.assertEqual(vanilla.pop(key.split(':')[1]), behavior['stored_item'])
                    self.assertNotIn('item', value['settings'])
                else:
                    self.assertEqual(key, value['settings']['item'])
                    self.assertEqual(key, behavior.get('stored_item', key))
                states = value['states']
                self.assertEqual({'waterlogged'}, set(states['properties']), key)
                self.assertEqual({'waterlogged=false', 'waterlogged=true'}, set(states['variants']))
                for wet in ('true', 'false'):
                    variant = states['variants']['waterlogged=' + wet]
                    self.assertEqual(wet, variant['appearance'])
                    self.assertIn(variant['appearance'], states['appearances'])
                    self.assertEqual('water' if wet == 'true' else None,
                                     variant.get('settings', {}).get('fluid_state'))
                drinks[kind] += 1
        self.assertEqual({'drink': 47, 'bottle': 19, 'cocktail': 7}, drinks)
        self.assertFalse(vanilla)
