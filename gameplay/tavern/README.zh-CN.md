[KaleidoscopeLib](../../README.zh-CN.md) · [English](README.md)

# 森罗物语 · 酒馆

种植葡萄、压榨果汁、用酒桶酿造基酒，再用雪克杯调制鸡尾酒。

## 玩法入门

默认放入三份原料，空手拿起雪克杯。长按使用，在第 69～88 tick 松手可调出普通鸡尾酒，第 89～98 tick 松手则优先匹配特调配方。最后倒入已放置的空酒杯。

输入 `/kst recipes` 浏览配方，使用 `/kst status` 查看模块状态。

## 安装

先按[服务端安装说明](../../README.zh-CN.md#installation) 准备 Paper 或 Folia、CraftEngine 和 KaleidoscopeLib。玩法前置模块：[厨房](../cookery/README.zh-CN.md)。

1. 将 `tavern` 模块 JAR 放入 `plugins/KaleidoscopeLib/modules/`。
2. 将配套内容包装入 `plugins/CraftEngine/resources/kaleidoscope_tavern/`。
3. 重启后用 `/kaleidoscope modules` 检查加载状态，并分发更新后的资源包。

## 配置

`plugins/KaleidoscopeLib/modules/tavern/` · [config.yml](resources/config.yml) · [effects.yml](resources/effects.yml)

`shaker.potion-balance` 在倒酒时限制药水提供的效果，默认同名效果取最长一份，上限 300 秒、I 级。设为 `enabled: false` 恢复原合并规则。穿草隐身需在指定植物或成熟作物中潜行。其他玩家默认能看见盔甲，看不见手持物，分别由 `grass-stealth.show-armor` 和 `grass-stealth.show-held-items` 控制。

管理权限 `kaleidoscope.admin` 可执行 `/kaleidoscope reload tavern` 重载模块设置。修改 CraftEngine 规则后执行 `/ce reload all`。

### CraftEngine 配置源码

- [压榨](../../catalog/tavern/features/cellar/recipe.pressing_tub.yml)
- [酒桶酿造](../../catalog/tavern/features/cellar/recipe.barrel.yml)
- [原料容器与品质](../../catalog/tavern/features/mixology/recipe.cocktail_ingredients.yml)
- [调酒配方](../../catalog/tavern/features/mixology/recipe.workstations.yml)

## 来源与致谢

[酒馆](https://github.com/KaleidoscopeMods/KaleidoscopeTavern) · 森罗物语官方制作组

[玩法源码](logic) · [测试](tests) · [内容许可与声明](../../catalog/tavern/licenses) · [项目声明](../../NOTICE.md)
