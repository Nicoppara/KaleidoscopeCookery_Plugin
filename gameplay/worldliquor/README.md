[KaleidoscopeLib](../../README.md) · [简体中文](README.zh-CN.md)

# Kaleidoscope World Liquor

Add specialty spirits, cocktail recipes and framed paintings to an existing tavern.

## Getting started

Install both Cookery and Tavern first. Compare the ingredient list with a shaker recipe, then use the Tavern shaker during its special recipe window. Check both modules if a recipe is missing.

Browse recipes with `/kswl recipes`. Use `/kswl status` to check the module.

Use `/kswl barrel add` or `/kswl barrel max` on a barrel with `kaleidoscope_world_liquor.admin`.

## Installation

Follow the [server setup guide](../../README.md#installation) for Paper or Folia with CraftEngine and KaleidoscopeLib. Required gameplay modules: [Cookery](../cookery/README.md) + [Tavern](../tavern/README.md).

1. Place the `worldliquor` module JAR in `plugins/KaleidoscopeLib/modules/`.
2. Install its matching content pack at `plugins/CraftEngine/resources/kaleidoscope_world_liquor/`.
3. Restart the server, check `/kaleidoscope modules` and distribute the updated resource pack.

## Configuration

`plugins/KaleidoscopeLib/modules/worldliquor/` · [config.yml](resources/config.yml) · [effects.yml](resources/effects.yml)

`world_liquor.creative_flight_enabled` controls whether a drink can grant flight. The `creative_flight` entry in `effects.yml` defaults to `speed-multiplier: 0.1`. To keep the effect indicator without granting flight, disable the ability in `config.yml`.

Run `/kaleidoscope reload worldliquor` with `kaleidoscope.admin` to reload module settings. Use `/ce reload all` after editing CraftEngine rules.

### CraftEngine source files

- [Ingredients](../../catalog/worldliquor/features/mixology/recipe.cocktail_ingredients.yml)
- [Cocktails](../../catalog/worldliquor/features/mixology/recipe.shaker_recipes.yml)
- [Picture frames](../../catalog/worldliquor/features/interior/recipe.painting_reframes.yml)

## Credits and sources

[World Liquor](https://github.com/Dobelring/KaleidoscopeWorldLiquor-Refabricated) · Original mod by BmtUltra, ChenjdyUltra and bf_meow. Fabric port by Dobelring

[Gameplay code](logic) · [Tests](tests) · [Content notices](../../catalog/worldliquor/licenses) · [Project notices](../../NOTICE.md)
