[KaleidoscopeLib](../../README.md) · [简体中文](README.zh-CN.md)

# Kaleidoscope Grilling

Prepare skewers, press cooking oil and time each turn of the grill.

## Getting started

Choose a skewer recipe, assemble its ingredients and place the raw skewer on a lit grill. Turn and season it as cooking progresses. Use `/ksg rack` near an advanced utensil rack to borrow or return tools.

Browse recipes with `/ksg recipes`. Use `/ksg status` to check the module.

## Installation

Follow the [server setup guide](../../README.md#installation) for Paper or Folia with CraftEngine and KaleidoscopeLib. Required gameplay modules: [Cookery](../cookery/README.md).

1. Place the `grilling` module JAR in `plugins/KaleidoscopeLib/modules/`.
2. Install its matching content pack at `plugins/CraftEngine/resources/kaleidoscope_grilling/`.
3. Restart the server, check `/kaleidoscope modules` and distribute the updated resource pack.

## Configuration

`plugins/KaleidoscopeLib/modules/grilling/` · [config.yml](resources/config.yml) · [effects.yml](resources/effects.yml)

Keep skewer ingredients separate from seasoning bases. If a skewer works but the seasoning bottle does not, check `seasoning-ingredients` and the CE seasoning definitions before changing the grill recipe.

Run `/kaleidoscope reload grilling` with `kaleidoscope.admin` to reload module settings. Use `/ce reload all` after editing CraftEngine rules.

### CraftEngine source files

- [Skewers](../../catalog/grilling/features/skewers/recipe.skewers.yml)
- [Grill and press](../../catalog/grilling/features/grill/recipe.workstations.yml)
- [Seasonings](../../catalog/grilling/features/pantry/recipe.seasoning.yml)

## Credits and sources

[Grilling](https://github.com/breezeth-CN/KaleidoscopeGrilling) · [breezeth](https://github.com/breezeth-CN)

[Gameplay code](logic) · [Tests](tests) · [Content notices](../../catalog/grilling/licenses) · [Project notices](../../NOTICE.md)
