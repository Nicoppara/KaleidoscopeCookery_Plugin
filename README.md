<p align="center">
  <img src=".github/assets/kaleidoscope-cookery-banner.svg" width="480" alt="Kaleidoscope Cookery Plugin, supporting Paper and Folia">
</p>

<h1 align="center">Kaleidoscope Cookery Plugin</h1>

<p align="center">Chop, stir-fry, steam and serve Chinese dishes in your own Paper or Folia kitchen.</p>

<p align="center">
  <img src="https://img.shields.io/badge/CraftEngine-26.9--26.11-4C8BF5" alt="CraftEngine 26.9–26.11">
  <img src="https://img.shields.io/badge/Paper-1.21--26.3-5865F2" alt="Paper Minecraft 1.21–26.3">
  <img src="https://img.shields.io/badge/Folia-supported-8b5cf6" alt="Folia supported">
  <img src="https://img.shields.io/badge/Java-21%20%2F%2025-orange" alt="Java 21 / 25">
</p>

<p align="center">
  <a href="https://github.com/Nicoppara/KaleidoscopeCookery_Plugin/releases">Downloads &amp; updates</a> ·
  <a href="#installation">Installation</a> ·
  <a href="#documentation">Documentation</a> ·
  <a href="https://github.com/Nicoppara/KaleidoscopeCookery_Plugin/issues">Issues</a><br>
  <strong>English</strong> · <a href="README.zh-CN.md">简体中文</a>
</p>

## 🍳 About

**KaleidoscopeCookeryPlugin** brings [Kaleidoscope Cookery](https://github.com/KaleidoscopeMods/KaleidoscopeCookery) to CraftEngine servers. Players can chop ingredients, stir-fry, simmer soups, steam, grind and plate dishes using a vanilla client and the server resource pack. No client mods are required.

CraftEngine supplies the custom items, blocks and resource pack; this plugin handles cookware interactions, processing, recipe menus and advancement integration. Kaleidoscope Cookery Plugin and [Farmer's Delight](https://github.com/Nodemc-developing/Farmersdelight-Plugin-Pro) are installed separately and can be used with your server's content packs.

## 📊 Usage statistics

<p align="center">
  <a href="https://bstats.org/plugin/bukkit/KaleidoscopeCookeryPlugin/32444">
    <img src="https://bstats.org/signatures/bukkit/KaleidoscopeCookeryPlugin.svg" width="800" alt="bStats server and player statistics for Kaleidoscope Cookery Plugin">
  </a>
</p>

Reports from servers with bStats enabled. Data updates every 30 minutes; image caches may delay changes. Click the chart for the full dashboard.

## ✨ Features

| Feature | Included |
| --- | --- |
| 🍳 Chinese cooking | Woks, stockpots, steamers, shawarma spits, millstones, chopping boards and teapots |
| Candied skewers | Craft five kinds of skewers, cook sugar in a stockpot and dip different flavours into the same batch. The candied skewers attract bees, foxes, chickens or endermen. |
| Kitchen shelves | Store up to 256 matching items. Join shelves in a row and use a recorded recipe to dispense one ingredient from each matching shelf. |
| Kitchen displays | Sneak to stand candied skewers on a block or hang them from its side. Look at a steamer to see each ingredient and its cooking progress. |
| 🥕 Flexible recipes | Exact recipes, ingredient groups, equivalent ingredients, seasonings, ingredient ratios and dish quality |
| ⏱️ Per-recipe processing | Cooking time, stir-fry count, chopping stages and grinding rotations; edits apply to the next batch |
| 📖 Recipe browser | Cookware categories and pagination; results keep their original CE item Lore, with quality advice on a separate hover icon |
| 🛠️ In-game editor | Edit recipes and processing settings, restore inherited values and save changes to the original recipe files |
| 🌾 Farming & dining | Rice and other crops, scarecrows, placeable dishes, tables, chairs, cookware racks and trash cans, provided by the installed content pack |
| 🏆 Kitchen advancements | Optional UltimateAdvancementAPI integration, including cooking, noodle stretching, throwing buns to wolves and fish–rice farming |
| 🛡️ Land protection | Bundled AntiGriefLib integration with compatible land and protection plugins |
| 🌐 Localization & extensions | Multilingual console messages, PlaceholderAPI variables, gameplay events and recipe-menu APIs |

### Cookware

Right-click a kitchen shelf to move one item, or sneak and right-click to move a stack. An empty hand withdraws items from the front of the shelf. To carry up to four occupied steamer slots, look at the steamer with an empty basket in your main hand, sneak and press the swap-hands key (F by default). Repeat on an empty steamer to return the food and resume cooking.

A redstone pulse dispenses one item from each connected shelf or stirs an oiled pan over heat. Power opens a stockpot lid. Cutting power closes it. Aim a hopper at an appliance to add ingredients. A dispenser facing a finished dish uses its carrier and sends the serving to the far side of the pot. A dispenser can also place a packed fruit basket.

Sneak and use the lunch bag to pack food and drinkable potions. Eating from it follows slot order until you are full. At full hunger a use drinks one potion. Attach a red lantern string to two solid faces up to 16 blocks apart. Sneak and left-click an endpoint to take down its strings.

New kitchens can generate in plains, desert, savanna, snowy and taiga villages. An unemployed adult villager can claim a stove as a workstation and become a chef. Quick Knife I–II speeds up chopping. Sweeping Harvest I–III expands the sickle's radius. The plugin installs the village and enchantment data pack on first startup. Restart once to load its registries. Existing villages retain their buildings.

Fresh installations use `cooking.quality-mode: servings`. A superb flexible recipe yields three times its base servings, and an excellent one yields twice as many. Servers with an older configuration keep their nutrition settings until the administrator selects `servings`. A batch already in progress finishes under the rule it started with.

| Cookware | Processing | Recipe setting |
| --- | --- | --- |
| Wok | Add oil and ingredients, stir-fry, then serve | `stir_fry_count` — stir-fry count |
| Stockpot | Add a soup base and ingredients, close the lid and simmer | `cooking_time` — simmering time |
| Steamer | Steam ingredients in separate slots; baskets can stack | `cooking_time` — timed per ingredient |
| Shawarma spit | Redstone-controlled rotation with multiple cooking layers | `cooking_time` — timed per slot |
| Teapot | Add liquid and tea ingredients, brew, then pour into cups | `time`, with `cooking_time` as an alias |
| Chopping board | Cut ingredients with a kitchen knife | `stage` — required cuts |
| Millstone | Grind by hand or with an animal | `rotations` — required rotations |

Stoves control heat, enamel basins store oil and cookware racks hold kitchen tools. YAML durations use integer ticks; the editor displays and accepts seconds. See [processing time and work counts (Chinese)](docs/CONFIGURATION.zh-CN.md#processing).

## 🧩 Requirements

| Component | Version or requirement | Purpose |
| --- | --- | --- |
| Paper or Folia | A corresponding build for Minecraft **1.21–26.3** | Server runtime; Folia requires an available build for your Minecraft version |
| Java | **Java 21 for 1.21.x; Java 25 for 26.x** | Server runtime |
| [CraftEngine](https://github.com/Xiao-MoMi/craft-engine) | **26.9–26.11**, using a build that supports your Minecraft version | Required for items, blocks, recipes and resource packs |
| Complete Kaleidoscope content pack | Matching the plugin version | Required for gameplay configuration, models, textures and sounds |
| [UltimateAdvancementAPI](https://github.com/Nodemc-developing/UltimateAdvancementAPI) | Optional, compatible **2.8.1 Pro** build | Kitchen advancements |
| [PlaceholderAPI](https://github.com/PlaceholderAPI/PlaceholderAPI) | Optional | Plugin status and recipe statistics; the expansion registers automatically |

These versions describe the server adaptation range. Not every Minecraft patch or third-party plugin combination has received a full compatibility check. See the [development guide (Chinese)](docs/DEVELOPMENT.zh-CN.md#build) for the CE compilation baseline and version adapters.

<a id="installation"></a>

## 🚀 Installation

1. Prepare a supported Paper or Folia server, the matching Java version and CraftEngine. Put the plugin JAR in `plugins/`.
2. Manually install a **matching, complete Kaleidoscope content pack** in `plugins/CraftEngine/resources/`. Its root `pack.yml` must declare `namespace: kaleidoscopecookery`.
3. For this development branch, start with the complete 1.4.0 pack and merge the branch’s configuration and resource pack files into it. Keep any server-specific recipe edits when merging `fruit_skewers.yml`. [Content directory](Kaleidoscope/kaleidoscopecookery/)
4. Install any optional dependencies you need, start the server and check that CraftEngine loads the content.
5. Generate and distribute the client resource pack through CraftEngine. Players can accept it and browse recipes with `/kcrecipe`.

Plugin settings are in `plugins/KaleidoscopeCookeryPlugin/config.yml`; cookware, ingredients and recipes belong to CraftEngine content packs. The plugin does not automatically extract complete Kaleidoscope or Farmer's Delight packs. Back up your configuration, worlds and player data before updating. Restart after replacing the JAR. Reload content configuration with `/ce reload all`; model, texture and font changes also require an updated client resource pack.

<a id="commands"></a>

## 🎮 Commands & permissions

| Command | Action | Permission |
| --- | --- | --- |
| `/kcrecipe` | Browse recipes | `kaleidoscopecookery.recipe.browse` |
| `/kcrecipe edit` | Edit recipes and processing settings | `kaleidoscopecookery.recipe.edit` |
| `/kcfood`, `/kcfood edit` | Aliases for the commands above | Same as the corresponding command |
| `/ce reload all` | Reload CraftEngine content and Kaleidoscope settings | Corresponding CraftEngine administration permission |

Recipe browsing and editing both default to OP. To let regular players browse, grant only the browse permission. The land-protection bypass permission is `kaleidoscopecookery.antigrief.bypass`.

<a id="documentation"></a>

## 📚 Documentation

The detailed guides below are currently in Chinese.

| Guide | Contents |
| --- | --- |
| [Configuration & recipes](docs/CONFIGURATION.zh-CN.md) | Content layout, templates, factories, tags, cookware behaviors and recipe formats |
| [Processing time & work counts](docs/CONFIGURATION.zh-CN.md#processing) | Cookware fields, defaults, inheritance and when edits take effect |
| [Ingredient groups & seasonings](docs/CONFIGURATION.zh-CN.md#food-groups) | Equivalent ingredients, seasonings and their switches |
| [Kitchen advancements](docs/ADVANCEMENTS.zh-CN.md) | Available advancements, conditions, setup and settings |
| [Development & API](docs/DEVELOPMENT.zh-CN.md) | Building, events, registries and recipe-menu extensions |
| [Menu appearance](docs/DEVELOPMENT.zh-CN.md#recipe-menu) · [PlaceholderAPI](docs/CONFIGURATION.zh-CN.md#placeholders) | Menu settings, custom interfaces and available variables |

## 🙏 Credits & licenses

The standalone source file explicitly listed in [LICENSE-OWN-CODE.txt](LICENSE-OWN-CODE.txt) is marked `LicenseRef-ARR` (All Rights Reserved). This limited notice does not relicense the plugin as a whole; all other content retains its existing terms.

Thanks to the **Kaleidoscope Official Production Team** for the [original mod](https://github.com/KaleidoscopeMods/KaleidoscopeCookery), its gameplay, artwork and game text, and to projects including [CraftEngine](https://github.com/Xiao-MoMi/craft-engine) and [AntiGriefLib](https://github.com/Xiao-MoMi/AntiGriefLib).

Upstream code uses [BSD-3-Clause](src/main/resources/licenses/KaleidoscopeCookery-LICENSE-CODE.txt). Upstream artwork and game text use [CC BY-NC-SA 4.0](src/main/resources/licenses/KaleidoscopeCookery-LICENSE-ASSETS.txt), retaining their attribution and license terms. See the [source notice](src/main/resources/licenses/KaleidoscopeCookery-NOTICE.txt) for the ported material.

The kitchen logo comes from the [original mod's MC百科 page](https://www.mcmod.cn/class/20850.html). The Paper and Folia icons come from the [PaperMC website](https://github.com/PaperMC/website/tree/ff5fe868b2ceec6456eaa42368e46afa72a28381/src/assets/brand) and identify compatible server platforms.
