import json
import unittest
from pathlib import Path

from ce_yaml import load

CATALOG = Path(__file__).resolve().parents[1] / "catalog"


def feature(module, path):
    return load((CATALOG / module / "features" / path).read_text(encoding="utf8"))


class CatalogRegressionTest(unittest.TestCase):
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
        for name in ("table", "holder", "tilted_rack", "circular_rack"):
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
