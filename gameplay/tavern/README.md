[KaleidoscopeLib](../../README.md) · [简体中文](README.zh-CN.md)

# Kaleidoscope Tavern

Grow grapes, press juice, age wine in barrels and mix drinks in a shaker.

## Getting started

With default settings, add three ingredients to a placed shaker and pick it up with an empty hand. Hold use and release at 69–88 ticks for a signature cocktail. At 89–98 ticks the shaker checks special recipes first. Pour into a placed empty glass.

Browse recipes with `/kst recipes`. Use `/kst status` to check the module.

## Installation

Follow the [server setup guide](../../README.md#installation) for Paper or Folia with CraftEngine and KaleidoscopeLib. Required gameplay modules: [Cookery](../cookery/README.md).

1. Place the `tavern` module JAR in `plugins/KaleidoscopeLib/modules/`.
2. Install its matching content pack at `plugins/CraftEngine/resources/kaleidoscope_tavern/`.
3. Restart the server, check `/kaleidoscope modules` and distribute the updated resource pack.

## Configuration

`plugins/KaleidoscopeLib/modules/tavern/` · [config.yml](resources/config.yml) · [effects.yml](resources/effects.yml)

`shaker.potion-balance` limits effects supplied by potions when poured. Defaults keep the longest duration, capped at 300 seconds and level I. Set `enabled` to `false` for the original merge rules. Grass stealth requires crouching in eligible plants or mature crops. Other players see armor by default, while held items are hidden. Adjust `grass-stealth.show-armor` and `grass-stealth.show-held-items` independently.

Run `/kaleidoscope reload tavern` with `kaleidoscope.admin` to reload module settings. Use `/ce reload all` after editing CraftEngine rules.

### CraftEngine source files

- [Pressing](../../catalog/tavern/features/cellar/recipe.pressing_tub.yml)
- [Barrel aging](../../catalog/tavern/features/cellar/recipe.barrel.yml)
- [Ingredient containers and quality](../../catalog/tavern/features/mixology/recipe.cocktail_ingredients.yml)
- [Shaker recipes](../../catalog/tavern/features/mixology/recipe.workstations.yml)

## Credits and sources

[Tavern](https://github.com/KaleidoscopeMods/KaleidoscopeTavern) · Kaleidoscope Official Production Team

[Gameplay code](logic) · [Tests](tests) · [Content notices](../../catalog/tavern/licenses) · [Project notices](../../NOTICE.md)
