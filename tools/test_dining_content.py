import json
import unittest
from pathlib import Path

from ce_yaml import load

ROOT = Path(__file__).resolve().parents[1] / "catalog"


def feature(module, path):
    return load((ROOT / module / "features" / path).read_text(encoding="utf8"))


class DiningContentTest(unittest.TestCase):
    def test_chinese_dish_stages(self):
        items = feature("chinesefood", "dining/item.foods.yml")["items"]
        templates = feature("chinesefood", "dining/template.dining.yml")["templates"]
        models = feature("chinesefood", "dining/display.dishes.yml")["config_factory#chinese_dishes"]["instances"]
        expected = {"sichuan_boiled_fish": 4, "sichuan_boiled_pork_slices": 4, "stuffed_eggplant": 5,
                    "four_joy_meatballs": 4, "yellow_croaker_soup": 3, "yellow_croaker_tofu_soup": 3,
                    "steamed_rice_rolls": 2, "red_rice_roll": 3}
        for dish, count in expected.items():
            item = items["kaleidoscope_chinesefood:" + dish]
            args = item["behavior"]["arguments"]
            self.assertEqual(item["data"]["use_remainder"]["id"], args["carrier"])
            template = templates[item["behavior"]["template"]]
            variants = template["merges"]["furniture"]["variants"]
            self.assertEqual(len(variants), count + 1)
            transitions = template["arguments"]["transitions"]
            self.assertEqual([step["when"] for step in transitions], list(variants))
            self.assertEqual(transitions[-1]["when"], template["arguments"]["empty"])
            self.assertEqual(transitions[-1]["functions"][-1], {"type": "remove_furniture", "drop_loot": False})
            for i in range(count + 1):
                self.assertIn({"dish": dish, "stage": str(i)}, models)
                self.assertGreater(args["h" + str(i)], 0)
                root = ROOT / "chinesefood/assets/kaleidoscope_chinesefood"
                model = root / "models/block/food" / dish / (str(i) + ".json")
                self.assertTrue(json.loads(model.read_text(encoding="utf8"))["elements"])
                self.assertTrue((root / "textures/block" / (dish + ".png")).is_file())

    def test_portion_values_and_leftovers(self):
        items = feature("cookery", "dining/dish.dishes.yml")["items"]
        values = {"blaze_lamb_chop": (2, 1.6), "braised_fish": (2, 3.2), "cold_style_sashimi": (3, 1.8),
                  "crystal_lamb_chop": (2, 1.6), "fondant_pie": (2, 2.0), "fondant_spider_eye": (1, 1.0),
                  "frost_lamb_chop": (2, 1.6), "pan_seared_knight_steak": (2, 1.6), "slime_ball_meal": (1, 0),
                  "spicy_chicken": (2, 3.2), "stargazy_pie": (1, 1.4), "suspicious_stir_fry": (4, 3.2),
                  "sweet_and_sour_ender_pearls": (1, 1.0), "yakitori": (2, 2.4)}
        for key, pair in values.items():
            args = items["kaleidoscopecookery:" + key]["arguments"]
            self.assertEqual(pair, (args["food"], args["saturation"]), key)
        for dish, drops in [("cold_style_sashimi", ["snowball"] * 2), ("braised_fish", ["bone", "bone_meal"])]:
            args = items["kaleidoscopecookery:" + dish]["arguments"]
            for kind in ["eaten_pools", "broken_pools"]:
                self.assertEqual(["minecraft:" + x for x in drops],
                                 [pool["arguments"]["byproduct"] for pool in args[kind]])
                if kind == "broken_pools":
                    self.assertTrue(all(p["template"].endswith("when_bitten") for p in args[kind]))

    def test_end_dishes(self):
        items = feature("end", "index/item.items.yml")["items"]
        def furniture(key):
            return items["kaleidoscope_end:" + key]["behavior"]["furniture"]
        egg = furniture("dragon_egg_custard")
        eat, switch = egg["events"][0]["functions"]
        self.assertEqual(eat["conditions"][0]["variants"], "stage_3")
        cases = {case["when"]: case["functions"] for case in switch["cases"]}
        stage = "ground"
        for _ in range(4):
            self.assertNotEqual(stage, "stage_3")
            self.assertIn(stage, egg["variants"])
            stage = cases[stage][0]["variant"]
        self.assertEqual(stage, "stage_3")
        self.assertEqual(cases[stage][-1]["type"], "remove_furniture")
        ice = furniture("dragon_egg_ice_cream")["events"][0]["functions"][0]["functions"]
        self.assertEqual((ice[0]["food"], ice[1]["saturation"]), (16, 57.6))
        for variant in furniture("dragon_head_with_sauce")["variants"].values():
            self.assertEqual([h["arguments"]["position"] for h in variant["hitboxes"]], ["-0.5,0,0", "0.5,0,0"])
            self.assertEqual([e["position"] for e in variant["elements"]], ["-0.5,0.5,0", "0.5,0.5,0"])

    def test_collision_furniture(self):
        for module, path, key, variants, parts in [
                ("chinesefood", "furnishing/block.dining_sets.yml", "kaleidoscopecookery:stripped_bamboo_bench", 4, 4),
                ("tavern", "interior/furniture.decorations.yml", "kaleidoscope_tavern:stepladder", 1, 18)]:
            doc = feature(module, path)
            behavior = doc["items"][key]["behavior"]
            self.assertEqual(behavior["type"], "furniture_item")
            data = doc["furniture"][behavior["furniture"]]["variants"]
            self.assertEqual(len(data), variants)
            for v in data.values():
                interaction, *boxes = v["hitboxes"]
                self.assertTrue(interaction["arguments"]["interactive"])
                self.assertEqual(len(boxes), parts)
                self.assertTrue(all(b["template"].endswith("/shulker") for b in boxes))
                if key.endswith("stepladder"):
                    rows = [tuple(map(float, b["arguments"]["position"].split(","))) for b in boxes[::3]]
                    self.assertEqual(len(rows), 6)
                    for (_, y, z), (_, next_y, next_z) in zip(rows, rows[1:]):
                        self.assertLess(next_z, z)
                        self.assertAlmostEqual(next_y - y, 1 / 3, places=5)
        jar = feature("chinesefood", "dining/item.foods.yml")["items"]["kaleidoscope_chinesefood:pickle_jar"]
        self.assertIn("chorus_plant", jar["behavior"]["block"]["state"]["state"])
        self.assertNotIn("entity_renderer", jar["behavior"]["block"]["state"])  # KitchenDevice switches the lid

    def test_incense_glyphs(self):
        assets = ROOT / "tavern/assets/kaleidoscope_tavern"
        glyphs = json.loads((assets / "font/incense.json").read_text())["providers"]
        self.assertEqual([g["chars"][0] for g in glyphs], [chr(0xe100 + i) for i in range(19)])
        for glyph in glyphs:
            self.assertTrue((assets / "textures" / glyph["file"].split(":")[1]).is_file())
