[KaleidoscopeLib](../../README.md) · [简体中文](README.zh-CN.md)

# Kaleidoscope Nether

Bring Nether ingredients into the kitchen and use star dust for equipment upgrades.

## Getting started

Look up kitchen recipes for Nether dishes. Equipment upgrades use a separate star dust table. Check the input item and result there before changing an anvil recipe.

Browse recipes with `/ksn recipes`. Use `/ksn status` to check the module.

## Installation

Follow the [server setup guide](../../README.md#installation) for Paper or Folia with CraftEngine and KaleidoscopeLib. Required gameplay modules: [Cookery](../cookery/README.md).

1. Place the `nether` module JAR in `plugins/KaleidoscopeLib/modules/`.
2. Install its matching content pack at `plugins/CraftEngine/resources/kaleidoscope_nether/`.
3. Restart the server, check `/kaleidoscope modules` and distribute the updated resource pack.

## Configuration

`plugins/KaleidoscopeLib/modules/nether/` · [config.yml](resources/config.yml) · [effects.yml](resources/effects.yml) · [knife.yml](resources/knife.yml)

Edit `warped_buff.affectedMobs` to change the mobs affected by the warped buff. The `star-dust` section controls star dust behavior. Knife repair has its own settings file.

Run `/kaleidoscope reload nether` with `kaleidoscope.admin` to reload module settings. Use `/ce reload all` after editing CraftEngine rules.

### CraftEngine source files

- [Kitchen recipes](../../catalog/nether/features/cooking/recipe.kitchen.yml)
- [Star dust](../../catalog/nether/features/equipment/recipe.star_dust.yml)
- [Anvil and crafting](../../catalog/nether/features/equipment/recipe.anvil_and_crafting.yml)

## Credits and sources

[Nether](https://github.com/NightEpiphany/KaleidoscopeNether-Refabricated) · Fabric edition credits BmtUltra and NightEpiphany

[Gameplay code](logic) · [Tests](tests) · [Content notices](../../catalog/nether/licenses) · [Project notices](../../NOTICE.md)
