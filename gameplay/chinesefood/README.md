[KaleidoscopeLib](../../README.md) · [简体中文](README.zh-CN.md)

# Kaleidoscope Chinese Food

Expand the kitchen with regional dishes, tea, cold storage and festival decorations.

## Getting started

Start with a chopping-board recipe and follow the prepared ingredient into a wok or stockpot dish. Tea and cold storage have separate recipe files. For festival items, check the New Year recipes.

Use `/ksrecipes` for kitchen recipes. Check the module list with `/kaleidoscope modules`.

Open this module’s recipes directly with `/kscf recipes`.

## Installation

Follow the [server setup guide](../../README.md#installation) for Paper or Folia with CraftEngine and KaleidoscopeLib. Required gameplay modules: [Cookery](../cookery/README.md).

1. Place the `chinesefood` module JAR in `plugins/KaleidoscopeLib/modules/`.
2. Install its matching content pack at `plugins/CraftEngine/resources/kaleidoscope_chinesefood/`.
3. Restart the server, check `/kaleidoscope modules` and distribute the updated resource pack.

## Configuration

`plugins/KaleidoscopeLib/modules/chinesefood/` · [effects.yml](resources/effects.yml)

This module ships `effects.yml` for `kaleidoscope_chinesefood:lava_swim`. Change the acquisition chance there. Edit the food effect assigned to a dish in the CE food rules.

Run `/kaleidoscope reload chinesefood` with `kaleidoscope.admin` to reload module settings. Use `/ce reload all` after editing CraftEngine rules.

### CraftEngine source files

- [Chopping](../../catalog/chinesefood/features/cooking/recipe.chopping_board_raws.yml)
- [Cold storage](../../catalog/chinesefood/features/cooking/recipe.freezer.yml)
- [New Year](../../catalog/chinesefood/features/festival/recipe.new_year.yml)
- [Food effects](../../catalog/chinesefood/features/dining/effect.food_effects.yml)

## Credits and sources

[Chinese Food](https://github.com/Dobelring/KaleidoscopeChineseFood-Refabricated) · Original mod by ChenjdyUltra, BmtUltra, bf_meow and witzig梦行粥. Fabric port by Dobelring

[Gameplay code](logic) · [Tests](tests) · [Content notices](../../catalog/chinesefood/licenses) · [Project notices](../../NOTICE.md)
