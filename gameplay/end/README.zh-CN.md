[KaleidoscopeLib](../../README.zh-CN.md) · [English](README.md)

# 森罗物语 · 末地

探索末地考古、繁育末影螨，制作带有梦境、薄荷和虚空侵蚀效果的食物。

## 玩法入门

在厨房配方中查原料，在食物效果表中查每种菜品提供的效果。考古和种植分别由独立目录管理。

输入 `/kse recipes` 浏览配方，使用 `/kse status` 查看模块状态。

## 安装

先按[服务端安装说明](../../README.zh-CN.md#installation) 准备 Paper 或 Folia、CraftEngine 和 KaleidoscopeLib。玩法前置模块：[厨房](../cookery/README.zh-CN.md)。

1. 将 `end` 模块 JAR 放入 `plugins/KaleidoscopeLib/modules/`。
2. 将配套内容包装入 `plugins/CraftEngine/resources/kaleidoscope_end/`。
3. 重启后用 `/kaleidoscope modules` 检查加载状态，并分发更新后的资源包。

## 配置

`plugins/KaleidoscopeLib/modules/end/` · [config.yml](resources/config.yml) · [effects.yml](resources/effects.yml) · [knife.yml](resources/knife.yml)

`effects.yml` 中的 `chance` 控制获得效果的概率。虚空侵蚀生效后，保命和穿透分别由 CE 战斗规则中的 `void_erosion_survival_chance` 和 `void_erosion_bypass_chance` 控制。

管理权限 `kaleidoscope.admin` 可执行 `/kaleidoscope reload end` 重载模块设置。修改 CraftEngine 规则后执行 `/ce reload all`。

### CraftEngine 配置源码

- [厨房配方](../../catalog/end/features/cooking/recipe.kitchen.yml)
- [食物效果](../../catalog/end/features/dream/effect.food_effects.yml)
- [虚空战斗](../../catalog/end/features/dream/effect.void_combat.yml)
- [考古](../../catalog/end/features/excavation)
- [种植](../../catalog/end/features/gardening)

## 来源与致谢

[末地](https://github.com/NightEpiphany/KaleidoscopeEnd-Refabricated) · Fabric 版署名：BmtUltra、NightEpiphany

[玩法源码](logic) · [测试](tests) · [内容许可与声明](../../catalog/end/licenses) · [项目声明](../../NOTICE.md)
