[KaleidoscopeLib](../../README.md) · [简体中文](README.zh-CN.md)

# Kaleidoscope Cookery

Chop ingredients, grind grain, stir-fry dishes and serve a meal. Cookery supplies the kitchen stations used by the other food modules.

## Getting started

Open `/ksrecipes` and choose Cookery, then a station. For a wok dish, check the ingredients and stir count before heating the pan. Use `/ksc status` with `kaleidoscope.admin` to inspect the module.

**Migrating Cookery commands** — Update menus, NPCs and shortcuts. The old commands have been removed. Cookery permission nodes are unchanged.

| Old command | Current command | Cookery permission |
| --- | --- | --- |
| `/kcrecipe`, `/kcfood` | Choose Cookery in `/ksrecipes` or open it directly with `/ksc recipes` | `kaleidoscopecookery.recipe.browse` |
| `/kcrecipe edit`, `/kcfood edit` | Choose Cookery in `/ksrecipes edit` | `kaleidoscopecookery.recipe.edit` |

Open this module’s recipes directly with `/ksc recipes`.

## Installation

Follow the [server setup guide](../../README.md#installation) for Paper or Folia with CraftEngine and KaleidoscopeLib. Required gameplay modules: None.

1. Place the `cookery` module JAR in `plugins/KaleidoscopeLib/modules/`.
2. Install its matching content pack at `plugins/CraftEngine/resources/kaleidoscopecookery/`.
3. Restart the server, check `/kaleidoscope modules` and distribute the updated resource pack.

When migrating from the standalone plugin, back up its data and remove its JAR before starting the module. See the [migration guide](../../docs/MODULE_MIGRATION.md).

## Configuration

`plugins/KaleidoscopeLib/modules/cookery/` · [config.yml](resources/config.yml) · [effects.yml](resources/effects.yml)

Grant `kaleidoscopecookery.recipe.browse` for browsing. Reserve `kaleidoscopecookery.recipe.edit` for editors using `/ksrecipes edit`. Both default to operators. Back up recipes before editing.

Run `/kaleidoscope reload cookery` with `kaleidoscope.admin` to reload module settings. Use `/ce reload all` after editing CraftEngine rules.

### CraftEngine source files

- [Exact recipes](../../catalog/cookery/features/hearth/recipe.source_exact.yml)
- [Ingredient ratios](../../catalog/cookery/features/hearth/recipe.source_proportional.yml)
- [Millstone](../../catalog/cookery/features/milling/recipe.generated_millstone.yml)
- [Teapot](../../catalog/cookery/features/tea/recipe.teapot.yml)

## Credits and sources

[Cookery](https://github.com/KaleidoscopeMods/KaleidoscopeCookery) · Kaleidoscope Official Production Team

[Gameplay code](logic) · [Tests](tests) · [Content notices](../../catalog/cookery/licenses) · [Project notices](../../NOTICE.md)
