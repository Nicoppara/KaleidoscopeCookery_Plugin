[KaleidoscopeLib](../../README.zh-CN.md) · [English](README.md)

# 森罗物语 · 烟火

串好食材、榨取食用油，在烤架上掌握翻面和调味的时机。

## 玩法入门

先查烤串配方，按要求搭配食材，把生串放上点燃的烤架，按烤制阶段翻面、调味。靠近高级厨具架可用 `/ksg rack` 选择仓格、借还工具。

输入 `/ksg recipes` 浏览配方，使用 `/ksg status` 查看模块状态。

## 安装

先按[服务端安装说明](../../README.zh-CN.md#installation) 准备 Paper 或 Folia、CraftEngine 和 KaleidoscopeLib。玩法前置模块：[厨房](../cookery/README.zh-CN.md)。

1. 将 `grilling` 模块 JAR 放入 `plugins/KaleidoscopeLib/modules/`。
2. 将配套内容包装入 `plugins/CraftEngine/resources/kaleidoscope_grilling/`。
3. 重启后用 `/kaleidoscope modules` 检查加载状态，并分发更新后的资源包。

## 配置

`plugins/KaleidoscopeLib/modules/grilling/` · [config.yml](resources/config.yml) · [effects.yml](resources/effects.yml)

烤串食材和调味基料分别配置。若烤串能制作却无法调味，先检查 `seasoning-ingredients` 和 CE 调味料定义，再核对烤架配方。

管理权限 `kaleidoscope.admin` 可执行 `/kaleidoscope reload grilling` 重载模块设置。修改 CraftEngine 规则后执行 `/ce reload all`。

### CraftEngine 配置源码

- [烤串](../../catalog/grilling/features/skewers/recipe.skewers.yml)
- [烤架与榨油](../../catalog/grilling/features/grill/recipe.workstations.yml)
- [调味料](../../catalog/grilling/features/pantry/recipe.seasoning.yml)

## 来源与致谢

[烟火](https://github.com/breezeth-CN/KaleidoscopeGrilling) · [breezeth](https://github.com/breezeth-CN)

[玩法源码](logic) · [测试](tests) · [内容许可与声明](../../catalog/grilling/licenses) · [项目声明](../../NOTICE.md)
