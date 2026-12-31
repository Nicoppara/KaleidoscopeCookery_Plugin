import json
import re
import unittest
from pathlib import Path

from ce_yaml import load

CATALOG = Path(__file__).resolve().parents[1] / "catalog"


def feature(module, path):
    return load((CATALOG / module / "features" / path).read_text(encoding="utf8"))


class CatalogRegressionTest(unittest.TestCase):
    def test_catalog_locales(self):
        locales = ("zh_cn", "zh_tw", "en_us")
        for module in CATALOG.iterdir():
            if not (module / "features").is_dir():
                continue
            client = {locale: {} for locale in locales}
            for directory in module.glob("assets/*/lang"):
                for locale in locales:
                    path = directory / (locale + ".json")
                    client[locale].update(json.loads(path.read_text(encoding="utf8")))
            for locale in locales:
                self.assertEqual(client[locale].keys(), client["zh_cn"].keys(), module.name)
            categories, = module.glob("features/*/*categ*.yml")
            doc = load(categories.read_text(encoding="utf8"))
            for entry in doc["categories"].values():
                tag = re.search(r"<(l10n|lang):([^>]+)>", entry["name"])
                self.assertIsNotNone(tag, entry["name"])
                source = client if tag[1] == "lang" else doc["translations#catalog_categories"]
                for locale in locales:
                    self.assertTrue(source[locale].get(tag[2]), (locale, tag[2]))

    def test_oil_pots_share_kitchen_items(self):
        kitchen = feature("cookery", "crafting/item.tool.yml")
        grill = feature("grilling", "index/item.items.yml")["items"]
        for name in ("oil_pot", "oil_pot_empty"):
            self.assertIn("kaleidoscopecookery:" + name, kitchen["items"])
            self.assertNotIn("kaleidoscope_grilling:" + name, grill)
        for oil in ("canola", "secret_chili", "premium_chili"):
            self.assertIn("kaleidoscope_grilling:oil_pot_" + oil, grill)
        block = feature("grilling", "pantry/appliance.oil_pot.yml")["blocks"]["kaleidoscope_grilling:oil_pot"]
        self.assertEqual(block["settings"]["item"], "kaleidoscopecookery:oil_pot_empty")
        state = kitchen["templates"]["kaleidoscopecookery:appearance/oil_pot"]["state"]
        self.assertEqual(state, block["states"]["appearances"]["device"]["state"])
        self.assertEqual(set(state.values()), {"minecraft:chain", "minecraft:iron_chain"})

    def test_table_and_rack_displays(self):
        blocks = feature("tavern", "interior/furniture.decorations.yml")["blocks"]
        helpers = feature("tavern", "interior/display.interior.yml")["items"]
        for name in ("table", "holder", "circular_rack"):
            states = blocks["kaleidoscope_tavern:" + name]["states"]
            if name == "table":
                self.assertEqual(states["properties"]["axis"]["values"], ["x", "z", "y"])
                self.assertEqual(len(states["variants"]), 24)
            for key, variant in states["variants"].items():
                visual = states["appearances"][variant["appearance"]]
                self.assertTrue(visual["transparent"])
                helper = helpers[visual["entity_renderer"]["item"]]
                self.assertTrue(helper["data"]["item_name"])
                model = helper["model"].split(":")[1]
                self.assertTrue((CATALOG / "tavern/assets/kaleidoscope_tavern/models" / (model + ".json")).exists())
                if name == "table":
                    self.assertIn(key.split(",")[-1], visual["state"])

    def test_tilted_rack_is_storage_furniture(self):
        data = feature("tavern", "interior/furniture.decorations.yml")
        key = "kaleidoscope_tavern:tilted_rack"
        self.assertNotIn(key, data["blocks"])
        behavior = data["items"][key]["behavior"]
        self.assertEqual(behavior["type"], "furniture_item")
        self.assertEqual(behavior["furniture"], key)
        rack = data["furniture"][key]
        self.assertEqual(rack["behaviors"], [{"type": key}])
        ground = rack["variants"]["ground"]
        box, = ground["hitboxes"]
        self.assertEqual(box["type"], "shulker")
        self.assertTrue(box["interactive"] and box["blocks_building"])
        self.assertTrue(data["kaleidoscope_tavern:cabinet_items"][key]["bottles_only"])
        helpers = feature("tavern", "interior/display.interior.yml")["items"]
        model = helpers[ground["elements"][0]["item"]]["model"]
        self.assertTrue((CATALOG / "tavern/assets/kaleidoscope_tavern/models" / (model.split(":")[1] + ".json")).is_file())

    def test_serving_loot_matches_remaining_portions(self):
        templates = feature("cookery", "dining/template.servings.yml")["templates"]
        dishes = set()
        for module, path in [("cookery", "dining/dish.dishes.yml"),
                             ("cookery", "index/item.generated_full_items.yml"),
                             ("chinesefood", "dining/item.foods.yml")]:
            for key, item in feature(module, path)["items"].items():
                behavior = item.get("merges", item).get("behavior", {})
                if not isinstance(behavior, dict) or not behavior.get("template", "").startswith("kaleidoscopecookery:serving/"):
                    continue
                dishes.add(key)
                self.assertEqual(behavior["arguments"]["dish"], key)
                furniture = templates[behavior["template"]]["furniture"]
                self.assertNotIn("events", furniture)
                controller, = furniture["behaviors"]
                self.assertEqual(controller["type"], "kaleidoscopecookery:serving")
                stack = controller.get("stack", False)
                capacity = controller["capacity"]
                expected = [] if stack else [(None, "minecraft:bowl", 1)]
                for i in range(capacity + (not stack)):
                    stage = "stage_" + str(i) if i else "ground"
                    self.assertIn(stage, furniture["variants"])
                    count = i + 1 if stack else capacity - i
                    if count:
                        expected.append((stage, controller["food"], count))
                        if "second" in controller:
                            expected.append((stage, controller["second"], count))
                actual = [(pool.get("conditions", [{}])[0].get("variants"), pool["entries"][0]["item"], pool["rolls"])
                          for pool in furniture["loot"]["pools"]]
                self.assertCountEqual(expected, actual, key)
        self.assertEqual(len(dishes), 16)

    def test_table_legs(self):
        def legs(model):
            path = CATALOG / "tavern/assets/kaleidoscope_tavern/models/block/deco/table" / (model + ".json")
            elements = json.loads(path.read_text(encoding="utf8"))["elements"]
            return sorted((e["from"], e["to"]) for e in elements if e["from"][1] < 13)
        for end in ("left", "right", "left_rot", "right_rot"):
            self.assertEqual(legs(end), legs("single"))

    def test_doll_furniture_drops(self):
        dolls = feature("worldliquor", "interior/furniture.dolls.yml")
        self.assertEqual(len(dolls["items"]), 6)
        for key, item in dolls["items"].items():
            self.assertEqual(item["behavior"]["type"], "furniture_item")
            furniture = item["behavior"]["furniture"]
            self.assertEqual(furniture["loot"]["pools"][0]["entries"][0]["item"], key)

    def test_square_stools_have_no_solid_hitbox(self):
        data = feature("worldliquor", "interior/furniture.stools.yml")
        self.assertEqual(16, len(data["items"]))
        for key, item in data["items"].items():
            behavior = item["behavior"]
            self.assertEqual("furniture_item", behavior["type"])
            furniture = behavior["furniture"]
            ground = furniture["variants"]["ground"]
            self.assertEqual(key, ground["elements"][0]["item"])
            self.assertEqual(["interaction"], [box["type"] for box in ground["hitboxes"]])
            seat = furniture["behaviors"][0]
            self.assertEqual("kaleidoscope_tavern:seat_furniture", seat["type"])
            self.assertFalse(seat["swivel"])
            self.assertEqual(data["blocks"][key]["behavior"]["seat"], seat["seat"])

    def test_open_models_do_not_occlude_terrain(self):
        for module, group, kind, name in [
            ("cookery", "furnishing", "block", "dining_sets"),
            ("chinesefood", "furnishing", "block", "dining_sets"),
            ("chinesefood", "cooking", "block", "bowl_stack"),
            ("chinesefood", "cooking", "block", "freezer"),
            ("chinesefood", "cooking", "block", "kongming_lantern"),
            ("tavern", "interior", "furniture", "decorations"),
            ("tavern", "interior", "furniture", "legacy_decorations"),
        ]:
            blocks = feature(module, f"{group}/{kind}.{name}.yml")["blocks"]
            items = feature(module, f"{group}/display.{name}.yml")["items"]
            referenced = set()
            for key, block in blocks.items():
                for visual in block.get("states", {}).get("appearances", {}).values():
                    self.assertNotIn(visual.get("auto_state"), ("solid", "note_block"))
                    item = visual.get("entity_renderer", {}).get("item")
                    if item not in items:
                        continue
                    referenced.add(item)
                    self.assertTrue(visual["transparent"])
                    if key.endswith("eight_immortals_table"):
                        self.assertIn("iron_trapdoor[open=false,half=top", visual["state"])
                    namespace, model = items[item]["model"].split(":")
                    self.assertTrue((CATALOG / module / "assets" / namespace / "models" / (model + ".json")).is_file())
            self.assertEqual(set(items), referenced)

    def test_suspicious_egg_fall_and_break_are_exclusive(self):
        egg = feature("end", "excavation/block.archaeology.yml")["blocks"]["kaleidoscope_end:suspicious_dragon_egg"]
        pool, = egg["loot"]["pools"]
        entry, = pool["entries"]
        self.assertEqual("alternatives", entry["type"])
        fall, normal = entry["children"]
        self.assertEqual([{"type": "falling_block"}], fall["conditions"])
        self.assertEqual("kaleidoscope_end:suspicious_dragon_egg", fall["item"])
        self.assertEqual("minecraft:dragon_egg", normal["item"])
