"""Check the shipped sound chain and preserve native loot rules while editing CE sounds."""
import json
from pathlib import Path
import unittest
from ce_yaml import load

PACK=Path(__file__).resolve().parents[1]/'catalog/grilling'

class GrillingContentTest(unittest.TestCase):
    def test_upstream_sound_events_resolve_to_shipped_audio(self):
        assets=PACK/'assets'
        sounds=json.loads((assets/'kaleidoscope_grilling/sounds.json').read_text(encoding='utf8'))
        events={'action_success','grill_flip','grill_loop','pickup_item','skewer_disassemble','season','shake_seasoning','seasoning_bottle_place','seasoning_bottle_stack','one_skewer_eat','two_skewer_eat','three_skewer_eat','four_skewer_eat'}
        self.assertTrue(events.issubset(sounds))
        for event in events:
            for sound in sounds[event]['sounds']:
                value=sound if isinstance(sound,str) else sound['name']
                namespace,name=value.split(':',1)
                self.assertTrue((assets/namespace/'sounds'/(name+'.ogg')).is_file(),value)

    def test_all_ordinary_blocks_have_five_material_sounds(self):
        for path in (PACK/'features').rglob('*.yml'):
            for key,block in (load(path.read_text(encoding='utf8')) or {}).get('blocks',{}).items():
                if key.endswith('_oil') or key.endswith('snow_surface'):
                    continue
                self.assertEqual({'break','place','hit','step','fall'},set(block['settings'].get('sounds',{})),key)

    def test_sound_changes_preserve_crop_fortune_and_leaf_tool_rules(self):
        crops=load((PACK/'features/orchard/crop.crops.yml').read_text(encoding='utf8'))['blocks']
        for crop,extra in [('canola',2),('onion',2),('sweet_potato',3),('houttuynia',1)]:
            pools=crops['kaleidoscope_grilling:'+crop+'_crop']['loot']['pools']
            self.assertEqual(2,len(pools))
            self.assertEqual({'age':7},pools[1]['conditions'][0]['properties'])
            bonus=next(f for f in pools[1]['entries'][0]['functions'] if f['type']=='apply_bonus')
            self.assertEqual('minecraft:fortune',bonus['enchantment'])
            self.assertEqual(extra,bonus['formula']['extra'])
        leaves=load((PACK/'features/orchard/crop.pepper_tree.yml').read_text(encoding='utf8'))['blocks']['kaleidoscope_grilling:pepper_leaves']
        tools=leaves['loot']['pools'][0]['entries'][0]['conditions'][0]['terms']
        self.assertIn({'type':'match_item','id':'minecraft:shears'},tools)
        self.assertIn({'type':'enchantment','predicate':'minecraft:silk_touch>=1'},tools)

if __name__=='__main__':unittest.main()
