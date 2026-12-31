"""Check the gallery's complete asset chain and the migrated material sounds."""
import json
from pathlib import Path
import unittest
from ce_yaml import expand_static, load

ROOT = Path(__file__).resolve().parents[1]
PACK = ROOT / 'catalog/tavern'


class TavernContentTest(unittest.TestCase):
    def test_tap_cracks_follow_the_open_and_closed_model_geometry(self):
        config=load((PACK/'features/mixology/item.tap_break.yml').read_text(encoding='utf8'))
        assets=PACK/'assets/kaleidoscope_tavern'
        for variant in ['close','open']:
            original=json.loads((assets/f'models/block/brew/tap/{variant}.json').read_text(encoding='utf8'))
            stages=config['templates']['kaleidoscope_tavern:tap_break/'+variant]['items']
            self.assertEqual(10,len(stages))
            for i,key in enumerate(stages):
                definition=config['items'][key]
                model=json.loads((assets/('models/'+definition['model'].split(':',1)[1]+'.json')).read_text(encoding='utf8'))
                self.assertEqual(f'minecraft:block/destroy_stage_{i}',model['textures']['crack'])
                self.assertEqual(len(original['elements']),len(model['elements']))
                for before,after in zip(original['elements'],model['elements']):
                    for field in ['from','to','rotation']:
                        self.assertEqual(before.get(field),after.get(field))

    def test_private_head_texture_does_not_replace_player_skins(self):
        from PIL import Image
        path=PACK/'assets/kaleidoscope_tavern/textures/entity/tap_carrier.png'
        with Image.open(path) as texture:
            self.assertEqual((64,64),texture.size)
            self.assertEqual((0,0),texture.convert('RGBA').getchannel('A').getextrema())
        for namespace in ['minecraft','kaleidoscope_tavern']:
            base=PACK/f'assets/{namespace}'
            self.assertFalse((base/'shaders').exists(),'No global player/entity shader override is required')
        base=PACK/'assets/minecraft/textures/entity'
        self.assertFalse((base/'player').exists())
        self.assertFalse((base/'steve.png').exists())
        self.assertFalse((base/'alex.png').exists())

    def test_special_grape_soils_are_registered_and_used_by_planting(self):
        config=load((PACK / 'features/vineyard/crop.crops.yml').read_text(encoding='utf8'))
        rules=config['blocks']['kaleidoscope_tavern:grapevine_trellis']['behavior']['planting']
        native=ROOT/'gameplay/tavern/native-content'
        for strain,name,soils in [('ICE','can_grow_ice_grape', ['#minecraft:ice','minecraft:snow_block']),
                                  ('GOLD','can_grow_gold_grape',['minecraft:netherrack','minecraft:magma_block'])]:
            rule=next(rule for rule in rules if rule['strain']==strain)
            self.assertEqual(['kaleidoscope_tavern:'+name],rule['ground_tags'])
            path=f'kaleidoscope_tavern/tags/block/{name}.json'
            self.assertEqual(soils,json.loads((native/path).read_text(encoding='utf8'))['values'])
            self.assertIn(path,(native/'index.txt').read_text(encoding='utf8').splitlines())

    def test_gallery_entries_have_items_furniture_models_and_textures(self):
        gallery = load((PACK / 'features/index/category.tavern.yml').read_text(encoding='utf8'))
        ids = set()
        def collect(value):
            if isinstance(value, dict):
                for child in value.values(): collect(child)
            elif isinstance(value, list):
                for child in value: collect(child)
            elif isinstance(value, str) and value.endswith('_painting'): ids.add(value)
        collect(gallery)
        self.assertEqual(22, len(ids))
        items = load((PACK / 'features/interior/furniture.decorations.yml').read_text(encoding='utf8'))['items']
        shows = load((PACK / 'features/signage/display.painting_models.yml').read_text(encoding='utf8'))['items']
        assets = PACK / 'assets/kaleidoscope_tavern'
        for key in ids:
            item = items[key]
            self.assertEqual('furniture_item', item['behavior']['type'])
            furniture = item['behavior']['furniture']
            self.assertEqual({'ground', 'wall', 'ceiling'}, set(furniture['variants']))
            for variant in furniture['variants'].values():
                model = shows[variant['elements'][0]['item']]['model'].split(':', 1)[1]
                doc = json.loads((assets / ('models/' + model + '.json')).read_text(encoding='utf8'))
                texture = doc['textures']['texture'].split(':', 1)[1]
                self.assertTrue((assets / ('textures/' + texture + '.png')).is_file(), texture)
            self.assertEqual(key, furniture['loot']['pools'][0]['entries'][0]['item'])
            tooltip = 'tooltip.' + key.replace(':', '.')
            for language in (assets / 'lang').glob('*.json'):
                self.assertIn(tooltip, json.loads(language.read_text(encoding='utf8')))

    def test_all_player_placeable_blocks_and_furniture_have_material_sounds(self):
        checked = 0
        for name in ['features/mixology/appliance.drinks.yml', 'features/cellar/appliance.workstations.yml', 'features/lighting/appliance.string_lights.yml',
                     'features/vineyard/crop.crops.yml', 'features/interior/furniture.decorations.yml']:
            doc = expand_static(load((PACK / name).read_text(encoding='utf8')))
            definitions = list(doc.get('blocks', {}).items())
            definitions += [(key, value['behavior']['furniture']) for key, value in doc.get('items', {}).items()
                            if isinstance(value.get('behavior'), dict) and 'furniture' in value['behavior']]
            for key, value in definitions:
                if isinstance(value, str):
                    value = doc['furniture'][value]
                sounds = value['settings']['sounds']
                self.assertEqual({'place','break','hit','step','fall'}, set(sounds), key)
                self.assertFalse(any('empty' in sound for sound in sounds.values()), key)
                if key.endswith('_sofa'): self.assertEqual('minecraft:block.wool.break', sounds['break'])
                if key.endswith('_incense'): self.assertEqual('minecraft:block.decorated_pot.break', sounds['break'])
                if name == 'features/mixology/appliance.drinks.yml': self.assertEqual('minecraft:block.glass.break', sounds['break'])
                if ':wild_grapevine' in key: self.assertEqual('minecraft:block.cave_vines.break', sounds['break'])
                checked += 1
        self.assertEqual(165, checked)


if __name__ == '__main__': unittest.main()
