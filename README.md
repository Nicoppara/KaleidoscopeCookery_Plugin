<p align="center">
  <img src=".github/assets/kaleidoscope-lib.png" width="480" alt="KaleidoscopeLib">
</p>

<h1 align="center">KaleidoscopePlugin(Lib)</h1>

<p align="center">Build a kitchen, open a tavern and explore Kaleidoscope on Paper and Folia.</p>

<p align="center">
  <img src="https://img.shields.io/badge/Paper-1.21.2%E2%80%9326.4.1-5865F2" alt="Paper 1.21.2–26.4.1">
  <img src="https://img.shields.io/badge/Folia-supported-8B5CF6" alt="Folia">
  <img src="https://img.shields.io/badge/CraftEngine-26.9%E2%80%9326.12.3-3279B5" alt="CraftEngine 26.9–26.12.3">
  <img src="https://img.shields.io/badge/Java-21%20%2F%2025-E78336" alt="Java 21 / 25">
</p>

<p align="center">
  <a href="../../releases">Releases</a> · <a href="#installation">Installation</a> · <a href="#commands">Commands</a> · <a href="#documentation">Documentation</a> · <a href="../../issues">Issues</a><br>
  <strong>English</strong> · <a href="README.zh-CN.md">简体中文</a><br>
  <a href="https://qm.qq.com/q/KQb4VL0eIi">QQ Group</a> · <a href="https://discord.gg/f2ssagVab">Discord</a>
</p>

## 🍳 About

**KaleidoscopeLib** runs the Kaleidoscope gameplay modules on Paper and Folia. Start with Cookery and add the modules your server needs. Players can grind grain, stir-fry dishes, grill skewers and mix cocktails using a vanilla client with the server resource pack.

CraftEngine supplies custom items, blocks, furniture and resource packs. Lib loads the modules, schedules work on the correct server region and provides shared recipe menus, inventory handling and protection checks. The optional [client mod](client/effect-hud/ports/README.md) adds effect indicators and rendering improvements.

## 🧩 Modules

| Module | Gameplay | Requires |
| --- | --- | --- |
| [Cookery](gameplay/cookery/README.md) · `cookery` | Chopping boards, woks, stockpots, steamers and millstones | — |
| [Tavern](gameplay/tavern/README.md) · `tavern` | Grapevines, pressing tubs, barrel aging and cocktail shakers | `cookery` |
| [Grilling](gameplay/grilling/README.md) · `grilling` | Skewers, grills, cooking oil and seasonings | `cookery` |
| [Chinese Food](gameplay/chinesefood/README.md) · `chinesefood` | Regional dishes, ingredients and recipes | `cookery` |
| [World Liquor](gameplay/worldliquor/README.md) · `worldliquor` | Specialty spirits, freezers and drink effects | `cookery` + `tavern` |
| [Nether](gameplay/nether/README.md) · `nether` | Nether crops, ingredients and food effects | `cookery` |
| [End](gameplay/end/README.md) · `end` | End ingredients, archaeology and endermite breeding | `cookery` |

## 📦 Requirements

| Component | Gameplay modules |
| --- | --- |
| Paper or Folia | Minecraft 1.21.2–26.4.1 |
| Java | 21 for 1.21.x, 25 for 26.x |
| [CraftEngine](https://github.com/Xiao-MoMi/craft-engine) | 26.9–26.12.3 with matching content packs |
| Optional integrations | WorldGuard, PlaceholderAPI and UltimateAdvancementAPI |

Choose a CraftEngine release that supports your Minecraft version. The ranges above are compatibility targets. Test your exact server build and plugin combination before upgrading a live world.

<a id="installation"></a>

## 🚀 Installation

Lib and all seven official modules share a version. Stop the server, remove the previous Lib and module JARs, keep the data and configuration directories, then install matching versions. Set `releaseVersion` in [gradle.properties](gradle.properties) when building a release.

1. Stop the server. Back up worlds, player data, plugins and content packs. When migrating, remove the standalone Cookery plugin JAR and keep its data folder.
2. Install CraftEngine and put `KaleidoscopeLib-<version>.jar` in `plugins/`. Place Cookery and the other module JARs in `plugins/KaleidoscopeLib/modules/`.
3. From the matching CE distribution, copy the required folders under `plugins/CraftEngine/resources/` into that same path on the server. Move previous versions of those packs outside the resources directory first. Merge local edits from your backup.
4. Start the server. Check `/kaleidoscope status` and `/kaleidoscope modules`, then generate and distribute the resource pack through CraftEngine.
5. Join the server, accept the resource pack and run `/ksrecipes`. Grant Cookery browse access to players who need Cookery or Chinese Food.

For a kitchen and tavern, the installed layout looks like this:

```text
plugins/
├── KaleidoscopeLib-<version>.jar
├── KaleidoscopeLib/
│   └── modules/
│       ├── KaleidoscopeCookeryModule-<version>.jar
│       ├── KaleidoscopeTavernModule-<version>.jar
│       ├── cookery/
│       └── tavern/
└── CraftEngine/
    └── resources/
        ├── kaleidoscopecookery/
        └── kaleidoscope_tavern/
```

<a id="commands"></a>

## 🎮 Commands & permissions

### Recipe menus

Run `/ksrecipes` in game and choose a loaded module. Use `/ksrecipes edit` or the book in the bottom right to manage recipes. The menu shows only the options you can access.

**Migrating Cookery commands** — Update menus, NPCs and shortcuts. The old commands have been removed. Cookery permission nodes are unchanged.

| Old command | Current command | Cookery permission |
| --- | --- | --- |
| `/kcrecipe`, `/kcfood` | Choose Cookery in `/ksrecipes` or open it directly with `/ksc recipes` | `kaleidoscopecookery.recipe.browse` |
| `/kcrecipe edit`, `/kcfood edit` | Choose Cookery in `/ksrecipes edit` | `kaleidoscopecookery.recipe.edit` |

| Module | Recipes | Browse permission | Edit permission | Admin permission |
| --- | --- | --- | --- | --- |
| Cookery | `/ksc recipes` | `kaleidoscopecookery.recipe.browse` | `kaleidoscopecookery.recipe.edit` | `kaleidoscope.admin` |
| Chinese Food | `/kscf recipes` | `kaleidoscopecookery.recipe.browse` | View only | — |
| Tavern | `/kst recipes` | `kaleidoscope_tavern.recipe.browse` | `kaleidoscope_tavern.admin` | `kaleidoscope_tavern.admin` |
| Grilling | `/ksg recipes` | `kaleidoscope_grilling.recipe.browse` | `kaleidoscope_grilling.admin` | `kaleidoscope_grilling.admin` |
| Nether | `/ksn recipes` | `kaleidoscope_nether.recipe.browse` | View only | `kaleidoscope_nether.admin` |
| End | `/kse recipes` | `kaleidoscope_end.recipe.browse` | View only | `kaleidoscope_end.admin` |
| World Liquor | `/kswl recipes` | `kaleidoscope_world_liquor.recipe.browse` | View only | `kaleidoscope_world_liquor.admin` |

Only operators can browse Cookery and Chinese Food by default. The other modules allow browsing by default. Edit and admin permissions default to operators. Tavern and Grilling editors can also give items and reload settings. Grant individual module permissions separately from Lib administration.

- **Cookery** — Choose a station to create or change recipes, soup bases and ingredient groups. Back up the CE configuration first.
- **Tavern and Grilling** — Choose a shaker or grill recipe and cycle through compatible outputs. Changes apply to new crafts and persist in the module's `recipe-results.properties`. The reset button restores the default output.
- **Module authors** — See the [recipe API and example module](docs/RECIPE_API.zh-CN.md).

### Module commands

The first four rows apply to Tavern `/kst`, Grilling `/ksg`, Nether `/ksn`, End `/kse` and World Liquor `/kswl`. For players, `/kst recipes` and `/kst recipes all` open the menu. Specify a station for a paginated list, for example `/kst recipes shaker 1`.

Cookery and Chinese Food use `/ksc recipes` and `/kscf recipes` respectively. Admins can reload Cookery settings with `/kaleidoscope reload cookery`. Run `/ce reload all` after editing CE packs. Restart the server after replacing JARs.

| Command | Action | Permission |
| --- | --- | --- |
| `/kst recipes [station] [page]` | List recipes by station and page | Module browse permission |
| `/kst status` | Check items, recipes and effects | No extra permission |
| `/kst reload` | Reload settings and effects | Module admin permission |
| `/kst give <player> <item-id> [count]` | Give 1–64 items to an online player | Module admin permission |
| `/ksc status` | Check kitchen readiness, item count and CE version | `kaleidoscope.admin` |
| `/ksg hud on`, `/ksg hud off` | Toggle your machine HUD | Players |
| `/ksg rack` | Open a nearby advanced utensil rack | Players with rack access |
| `/ksg grill unlock` | Release automation on the targeted grill | Local interaction access |
| `/ksg grill unlockall` | Release automation on all grills | `kaleidoscope_grilling.admin` |
| `/kswl barrel add`, `/kswl barrel max` | Raise or maximize the quality of a barrel within five blocks | `kaleidoscope_world_liquor.admin` |

### Lib administration and effects

| Command | Action | Permission |
| --- | --- | --- |
| `/kaleidoscope modules` | List module IDs, versions and JAR filenames | `kaleidoscope.admin` |
| `/kaleidoscope status` | Check loading state, Minecraft, NMS and CE adapters | `kaleidoscope.admin` |
| `/kaleidoscope reload [module-id]` | Reload one module. Omit the ID or use `all` for all modules | `kaleidoscope.admin` |
| `/kaleidoscope load <file.jar>` | Load a new module after its dependencies. Restart to replace loaded modules | `kaleidoscope.admin` |
| `/keffect list` | List effect IDs | `minecraft.command.effect` or `kaleidoscope.admin` |
| `/keffect give <targets> <effect-id> [seconds] [amplifier]` | Apply an effect for 30 seconds at amplifier 0 by default | `minecraft.command.effect` or `kaleidoscope.admin` |
| `/keffect clear <targets> [effect-id]` | Clear one effect or all Kaleidoscope effects when omitted | `minecraft.command.effect` or `kaleidoscope.admin` |

### What to reload

- **Settings** — Edit `plugins/KaleidoscopeLib/modules/<id>/config.yml` or `effects.yml` where provided. Run `/kaleidoscope reload <id>`. Tavern's [default configuration](gameplay/tavern/resources/config.yml) includes potion mixing limits and armor visibility during grass stealth.
- **Recipes and assets** — Run `/ce reload all` after editing CE data. Rebuild and redistribute the resource pack after model, texture or font changes.
- **JAR updates** — Restart the server. The host keeps a loaded copy for the current session.

## 📊 Usage statistics

<p align="center">
  <a href="https://bstats.org/plugin/bukkit/KaleidoscopeCookeryPlugin/32444">
    <img src="https://bstats.org/signatures/bukkit/KaleidoscopeCookeryPlugin.svg" width="800" alt="bStats server and player counts for project 32444">
  </a>
</p>

Lib reports anonymous usage through [bStats project 32444](https://bstats.org/plugin/bukkit/KaleidoscopeCookeryPlugin/32444). The dashboard retains the original Cookery plugin name. To opt out, set `enabled: false` in `plugins/bStats/config.yml` and restart.

<a id="documentation"></a>

## 📚 Documentation

Detailed guides are available in Chinese.

- [Installation and upgrades](docs/INSTALL_BUNDLE.md)
- [Migrating standalone plugins](docs/MODULE_MIGRATION.md)
- [Build, content packs and WorldGuard](docs/DEVELOPMENT.zh-CN.md)
- [Module API and examples](docs/MODULES.md)
- [CraftEngine compatibility](docs/CRAFTENGINE.md)
- [Server verification checklist](docs/VALIDATION.md)
- [Source layout](docs/ARCHITECTURE.md)

## 🙏 Credits & licenses

Thanks to the **Kaleidoscope Official Production Team** for creating [Cookery](https://github.com/KaleidoscopeMods/KaleidoscopeCookery) and [Tavern](https://github.com/KaleidoscopeMods/KaleidoscopeTavern). We also thank the creators and Fabric port maintainers of the following expansions.

| Expansion | Credits |
| --- | --- |
| [Grilling](https://github.com/breezeth-CN/KaleidoscopeGrilling) | [breezeth](https://github.com/breezeth-CN) |
| [Chinese Food](https://github.com/Dobelring/KaleidoscopeChineseFood-Refabricated) | Original mod by ChenjdyUltra, BmtUltra, bf_meow and witzig梦行粥. Fabric port by Dobelring |
| [World Liquor](https://github.com/Dobelring/KaleidoscopeWorldLiquor-Refabricated) | Original mod by BmtUltra, ChenjdyUltra and bf_meow. Fabric port by Dobelring |
| [Nether](https://github.com/NightEpiphany/KaleidoscopeNether-Refabricated) | Fabric edition credits BmtUltra and NightEpiphany |
| [End](https://github.com/NightEpiphany/KaleidoscopeEnd-Refabricated) | Fabric edition credits BmtUltra and NightEpiphany |

See [NOTICE](NOTICE.md) and the license files shipped with each [module](gameplay) and [content pack](catalog).

The original Cookery [code](gameplay/cookery/resources/licenses/KaleidoscopeCookery-LICENSE-CODE.txt) uses BSD-3-Clause. Its [artwork and game text](gameplay/cookery/resources/licenses/KaleidoscopeCookery-LICENSE-ASSETS.txt) use CC BY-NC-SA 4.0. See the [Cookery source notice](gameplay/cookery/resources/licenses/KaleidoscopeCookery-NOTICE.txt) for details.
