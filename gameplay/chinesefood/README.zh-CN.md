[KaleidoscopeLib](../../README.zh-CN.md) · [English](README.md)

# 森罗物语 · 国味

为厨房添加地方菜、茶饮、冷藏加工和节庆装饰。

## 玩法入门

从砧板配方开始，查看切配后的原料适用于哪道炒菜或汤品。茶饮、冷藏加工各有单独配方，节庆物品可查新春配方。

厨房配方使用 `/ksrecipes` 浏览，模块加载状态使用 `/kaleidoscope modules` 检查。

输入 `/kscf recipes` 可直接打开本模块的配方。

## 安装

先按[服务端安装说明](../../README.zh-CN.md#installation) 准备 Paper 或 Folia、CraftEngine 和 KaleidoscopeLib。玩法前置模块：[厨房](../cookery/README.zh-CN.md)。

1. 将 `chinesefood` 模块 JAR 放入 `plugins/KaleidoscopeLib/modules/`。
2. 将配套内容包装入 `plugins/CraftEngine/resources/kaleidoscope_chinesefood/`。
3. 重启后用 `/kaleidoscope modules` 检查加载状态，并分发更新后的资源包。

## 配置

`plugins/KaleidoscopeLib/modules/chinesefood/` · [effects.yml](resources/effects.yml)

模块随附的 `effects.yml` 管理 `kaleidoscope_chinesefood:lava_swim`（岩浆畅游）。在这里调整获得概率，具体菜品附带的效果则在 CE 食物规则中修改。

管理权限 `kaleidoscope.admin` 可执行 `/kaleidoscope reload chinesefood` 重载模块设置。修改 CraftEngine 规则后执行 `/ce reload all`。

### CraftEngine 配置源码

- [切配](../../catalog/chinesefood/features/cooking/recipe.chopping_board_raws.yml)
- [冷藏](../../catalog/chinesefood/features/cooking/recipe.freezer.yml)
- [新春配方](../../catalog/chinesefood/features/festival/recipe.new_year.yml)
- [食物效果](../../catalog/chinesefood/features/dining/effect.food_effects.yml)

## 来源与致谢

[国味](https://github.com/Dobelring/KaleidoscopeChineseFood-Refabricated) · 原作：辰笺渡月（ChenjdyUltra）、白馒头（BmtUltra）、白帆小喵L（bf_meow）、witzig梦行粥。Fabric 移植：Dobelring

[玩法源码](logic) · [测试](tests) · [内容许可与声明](../../catalog/chinesefood/licenses) · [项目声明](../../NOTICE.md)
