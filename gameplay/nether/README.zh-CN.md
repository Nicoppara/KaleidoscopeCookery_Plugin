[KaleidoscopeLib](../../README.zh-CN.md) · [English](README.md)

# 森罗物语 · 下界

将下界食材带回厨房，也可以用星尘加工装备。

## 玩法入门

制作下界菜品时查看厨房配方。装备升级单独使用星尘配方表，修改铁砧规则前，先核对星尘配方里的输入和产物。

输入 `/ksn recipes` 浏览配方，使用 `/ksn status` 查看模块状态。

## 安装

先按[服务端安装说明](../../README.zh-CN.md#installation) 准备 Paper 或 Folia、CraftEngine 和 KaleidoscopeLib。玩法前置模块：[厨房](../cookery/README.zh-CN.md)。

1. 将 `nether` 模块 JAR 放入 `plugins/KaleidoscopeLib/modules/`。
2. 将配套内容包装入 `plugins/CraftEngine/resources/kaleidoscope_nether/`。
3. 重启后用 `/kaleidoscope modules` 检查加载状态，并分发更新后的资源包。

## 配置

`plugins/KaleidoscopeLib/modules/nether/` · [config.yml](resources/config.yml) · [effects.yml](resources/effects.yml) · [knife.yml](resources/knife.yml)

在 `warped_buff.affectedMobs` 调整诡异增益影响的生物，`star-dust` 管理星尘相关行为。刀具修复单独配置。

管理权限 `kaleidoscope.admin` 可执行 `/kaleidoscope reload nether` 重载模块设置。修改 CraftEngine 规则后执行 `/ce reload all`。

### CraftEngine 配置源码

- [厨房配方](../../catalog/nether/features/cooking/recipe.kitchen.yml)
- [星尘升级](../../catalog/nether/features/equipment/recipe.star_dust.yml)
- [铁砧与合成](../../catalog/nether/features/equipment/recipe.anvil_and_crafting.yml)

## 来源与致谢

[下界](https://github.com/NightEpiphany/KaleidoscopeNether-Refabricated) · Fabric 版署名：BmtUltra、NightEpiphany

[玩法源码](logic) · [测试](tests) · [内容许可与声明](../../catalog/nether/licenses) · [项目声明](../../NOTICE.md)
