[KaleidoscopeLib](../../README.zh-CN.md) · [English](README.md)

# 森罗物语 · 世界名酒

为酒馆增加特色酒品、特调配方和可换框的画作。

## 玩法入门

先安装厨房和酒馆。对照特调配方准备原料，使用酒馆雪克杯，在特调时间段松手。配方缺失时，先确认酒馆和世界名酒都已加载。

输入 `/kswl recipes` 浏览配方，使用 `/kswl status` 查看模块状态。

使用 `/kswl barrel add` 或 `/kswl barrel max` 提升准星指向的酒桶品质，需要 `kaleidoscope_world_liquor.admin`。

## 安装

先按[服务端安装说明](../../README.zh-CN.md#installation) 准备 Paper 或 Folia、CraftEngine 和 KaleidoscopeLib。玩法前置模块：[厨房](../cookery/README.zh-CN.md) + [酒馆](../tavern/README.zh-CN.md)。

1. 将 `worldliquor` 模块 JAR 放入 `plugins/KaleidoscopeLib/modules/`。
2. 将配套内容包装入 `plugins/CraftEngine/resources/kaleidoscope_world_liquor/`。
3. 重启后用 `/kaleidoscope modules` 检查加载状态，并分发更新后的资源包。

## 配置

`plugins/KaleidoscopeLib/modules/worldliquor/` · [config.yml](resources/config.yml) · [effects.yml](resources/effects.yml)

`world_liquor.creative_flight_enabled` 控制饮酒能否授予飞行能力。`effects.yml` 的 `creative_flight` 默认使用 `speed-multiplier: 0.1`。如需保留效果提示但不授予飞行权限，关闭 `config.yml` 中的飞行开关。

管理权限 `kaleidoscope.admin` 可执行 `/kaleidoscope reload worldliquor` 重载模块设置。修改 CraftEngine 规则后执行 `/ce reload all`。

### CraftEngine 配置源码

- [调酒原料](../../catalog/worldliquor/features/mixology/recipe.cocktail_ingredients.yml)
- [特调配方](../../catalog/worldliquor/features/mixology/recipe.shaker_recipes.yml)
- [画框更换](../../catalog/worldliquor/features/interior/recipe.painting_reframes.yml)

## 来源与致谢

[世界名酒](https://github.com/Dobelring/KaleidoscopeWorldLiquor-Refabricated) · 原作：白馒头（BmtUltra）、辰笺渡月（ChenjdyUltra）、白帆小喵L（bf_meow）。Fabric 移植：Dobelring

[玩法源码](logic) · [测试](tests) · [内容许可与声明](../../catalog/worldliquor/licenses) · [项目声明](../../NOTICE.md)
