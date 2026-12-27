[KaleidoscopeLib](../../README.md) · [简体中文](README.zh-CN.md)

# Kaleidoscope End

Explore End archaeology, breed endermites and prepare dishes with dream, mint and void effects.

## Getting started

Check kitchen recipes for ingredients and food rules for the effect granted by each dish. Excavation and gardening are configured separately.

Browse recipes with `/kse recipes`. Use `/kse status` to check the module.

## Installation

Follow the [server setup guide](../../README.md#installation) for Paper or Folia with CraftEngine and KaleidoscopeLib. Required gameplay modules: [Cookery](../cookery/README.md).

1. Place the `end` module JAR in `plugins/KaleidoscopeLib/modules/`.
2. Install its matching content pack at `plugins/CraftEngine/resources/kaleidoscope_end/`.
3. Restart the server, check `/kaleidoscope modules` and distribute the updated resource pack.

## Configuration

`plugins/KaleidoscopeLib/modules/end/` · [config.yml](resources/config.yml) · [effects.yml](resources/effects.yml) · [knife.yml](resources/knife.yml)

The `chance` setting in `effects.yml` controls acquisition. Once void erosion is active, `void_erosion_survival_chance` and `void_erosion_bypass_chance` in the CE combat rules control survival and bypass rolls separately.

Run `/kaleidoscope reload end` with `kaleidoscope.admin` to reload module settings. Use `/ce reload all` after editing CraftEngine rules.

### CraftEngine source files

- [Kitchen recipes](../../catalog/end/features/cooking/recipe.kitchen.yml)
- [Food effects](../../catalog/end/features/dream/effect.food_effects.yml)
- [Void combat](../../catalog/end/features/dream/effect.void_combat.yml)
- [Archaeology](../../catalog/end/features/excavation)
- [Gardening](../../catalog/end/features/gardening)

## Credits and sources

[End](https://github.com/NightEpiphany/KaleidoscopeEnd-Refabricated) · Fabric edition credits BmtUltra and NightEpiphany

[Gameplay code](logic) · [Tests](tests) · [Content notices](../../catalog/end/licenses) · [Project notices](../../NOTICE.md)
