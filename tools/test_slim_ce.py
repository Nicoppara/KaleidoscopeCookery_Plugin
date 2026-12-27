from pathlib import Path
import json
import unittest
from ce_yaml import load
from slim_ce import bundle_rules, combine, prompts, strip_comments

PACK = Path(__file__).resolve().parents[1] / "catalog/tavern"


class ShakerPackTest(unittest.TestCase):
    def test_anchor_and_model_bounds(self):
        appliance = PACK / "features"
        key = "kaleidoscope_tavern:shaker"
        anchor = load((appliance/"cellar/appliance.workstations.yml").read_bytes())["blocks"][key]
        furniture = load((appliance/"mixology/appliance.drink_collision.yml").read_bytes())["furniture"][key+"_collision"]
        self.assertTrue(anchor["state"]["state"].startswith("minecraft:light["))
        self.assertEqual(anchor["loot"]["pools"], [])
        self.assertEqual(furniture["loot"]["pools"], [])
        ground = furniture["variants"]["ground"]
        self.assertEqual(len(ground["elements"]), 1)
        self.assertEqual(ground["elements"][0]["position"], "0,0.5,0")
        self.assertEqual([(h["position"], h["scale"]) for h in ground["hitboxes"]],
                         [("0,0,0",0.5), ("0,0.5,0",0.5)])
        model = PACK / "assets/kaleidoscope_tavern/models/item"
        parts = json.loads((model/"shaker_3d.json").read_bytes())["elements"]
        self.assertEqual(min(p["from"][1] for p in parts), 0)
        self.assertEqual(max(p["to"][1] for p in parts), 16)
        frames = load((PACK/"features/mixology/display.shaker_models.yml").read_bytes())["items"]
        visual = ground["elements"][0]["item"]
        self.assertEqual(visual, "show:kaleidoscope_tavern/shaker/idle")
        self.assertEqual(frames[visual]["model"]["model"], "kaleidoscope_tavern:item/shaker_3d")
        for age in range(1,8):
            pieces = frames[f"show:kaleidoscope_tavern/shaker/put_{age}"]["model"]["models"]
            self.assertEqual(len(pieces), 5)
            for part in pieces:
                path = model / (part["model"].split(":item/")[1]+".json")
                element = json.loads(path.read_bytes())["elements"][0]
                matrix = part["transformation"]
                self.assertEqual(len(matrix),16)
                if path.stem == "root_0":
                    bottom = 0.5 + matrix[7] + matrix[5] * (element["to"][1]-8)/16
                    self.assertAlmostEqual(bottom, 0, places=6)

    def test_comments_and_quoted_recipe_symbols(self):
        original = "# comment\nrecipe: ' # '\ntext: |\n  # lore\n  second line\n"
        result = strip_comments(original)
        self.assertFalse(result.startswith("#"))
        self.assertEqual(load(original),load(result))
        hint = '    lore.kaleidoscopecookery.config_only.crop_harvest: "右键收割"\n'
        self.assertEqual(prompts('kaleidoscopecookery/configuration/lang/zh_cn.yml',hint,{}),hint)

class CatalogTest(unittest.TestCase):
    def test_effect_icon_factories_reference_real_textures(self):
        from verify_distribution import effect_images
        for path in PACK.parent.glob('*/features/*/font.effect_icons.yml'):
            images = effect_images(path.read_bytes())
            self.assertTrue(images, path)
            for key, image in images.items():
                domain, effect = key.split(':status/')[1].split('/')
                self.assertEqual(f'{domain}:mob_effect/{effect}.png', image['file'])
                texture = path.parents[2] / 'assets' / domain / 'textures/mob_effect' / (effect + '.png')
                self.assertTrue(texture.is_file(), texture)

    def test_sofa_and_six_cup_displays(self):
        from generate_recipe_previews import expand_instance
        for path, section, count in [
                (PACK / 'features/interior/display.sofa_models.yml', 'tavern_sofas', 96),
                (PACK.parent / 'end/features/cooking/item.tea_models.yml', 'end_six_cup_trays', 11)]:
            factory = load(path.read_bytes())['config_factory#' + section]
            models = {}
            for row in factory['instances']:
                for key, item in expand_instance(factory['blueprint']['items'], row).items():
                    self.assertNotIn(key, models)
                    models[key] = item['model']
            self.assertEqual(count, len(models))
            if section == 'end_six_cup_trays':
                self.assertEqual('kaleidoscope_end:block/teacup/ported_six/ender_dragon_tea/count6_6',
                                 models['show:kaleidoscope_end/tea_tray/ender_dragon_tea/6_6'])


    def test_lantern_anchors_are_furniture(self):
        root = PACK.parent / 'cookery/features'
        key = 'kaleidoscopecookery:red_lantern_string'
        item = load((root/'preparation/item.kitchen_devices.yml').read_bytes())['items'][key]
        self.assertEqual({'type': 'kaleidoscopecookery:lantern_item'}, item['behavior'])
        anchor = load((root/'furnishing/furniture.lantern_string.yml').read_bytes())['furniture'][key]
        self.assertEqual(key, anchor['settings']['item'])
        self.assertEqual([], anchor['loot']['pools'])
        self.assertEqual('kaleidoscopecookery:lantern_anchor', anchor['behaviors'][0]['type'])
        self.assertTrue(anchor['variants']['default']['hitboxes'])

    def test_pack_layout_matches_cookery(self):
        for index in PACK.parent.glob('*/index.yml'):
            pack = load(index.read_bytes())['namespace']
            for group in ('appliance', 'furniture', 'lang', 'recipe'):
                path = f'{pack}/configuration/{group}/example.yml'
                files = {path: b'items: {}'}
                bundle_rules(files)
                self.assertEqual(list(files), [path])


    def test_feature_exports_are_unambiguous(self):
        for index in PACK.parent.glob('*/index.yml'):
            pack = index.parent
            rules = {}
            for rule in (pack / 'features').rglob('*.yml'):
                section, name = rule.name.split('.', 1)
                self.assertRegex(section, r'^[a-z_]+$')
                self.assertTrue(name.endswith('.yml'), rule)
                destination = name if section == 'root' else section + '/' + name
                self.assertNotIn(destination, rules, (rule, rules.get(destination)))
                rules[destination] = rule
            self.assertTrue(rules, pack)
            if (pack / 'patch.list').exists():
                for entry in (pack / 'patch.list').read_text('utf8').splitlines():
                    if entry.startswith('configuration/'):
                        self.assertIn(entry.removeprefix('configuration/'), rules)

    def test_combine_preserves_scalar_types_and_order(self):
        a = "items:\n  a:\n    lore: |\n      test\n    id: '01'\n"
        b = "items:\n  b: -0.0\nrecipes:\n  x: true\n"
        result = load(combine([a, b]))
        self.assertEqual(list(result["items"]), ["a", "b"])
        self.assertEqual(result["items"]["a"], {"lore": "test\n", "id": "01"})
        self.assertEqual(json.dumps(result["items"]["b"]), "-0.0")
        self.assertIs(result["recipes"]["x"], True)
        self.assertIsNone(combine([a, a]))

    def test_conflicts_and_runtime_paths_are_left_alone(self):
        paths = ["kaleidoscope_tavern/configuration/crop/crops.yml",
                 "kaleidoscopecookery/configuration/font/generated_item_icons.yml",
                 "kaleidoscope_end/configuration/item/a.yml",
                 "kaleidoscope_end/configuration/item/b.yml"]
        files = dict.fromkeys(paths, b"items:\n  a: 1\n")
        bundle_rules(files)
        self.assertEqual(list(files), paths)
