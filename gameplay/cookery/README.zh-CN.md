[KaleidoscopeLib](../../README.zh-CN.md) · [English](README.md)

# 森罗物语 · 厨房

从砧板切配、石磨磨粉到炒锅翻炒、汤锅炖煮，厨房提供其他食材扩展共用的厨具与配方入口。

## 玩法入门

输入 `/ksrecipes`，选择厨房后按厨具浏览配方。做炒菜时先确认原料和翻炒次数，再开火下锅。管理员可用 `/ksc status` 查看状态，需要 `kaleidoscope.admin`。

**旧版厨房命令迁移**　请同步更新菜单、NPC 和快捷指令。旧命令已移除，厨房权限节点保持不变。

| 旧命令 | 现用命令 | 厨房权限 |
| --- | --- | --- |
| `/kcrecipe`、`/kcfood` | `/ksrecipes` 选择厨房，或直接输入 `/ksc recipes` | `kaleidoscopecookery.recipe.browse` |
| `/kcrecipe edit`、`/kcfood edit` | `/ksrecipes edit` 选择厨房 | `kaleidoscopecookery.recipe.edit` |

输入 `/ksc recipes` 可直接打开本模块的配方。

## 安装

先按[服务端安装说明](../../README.zh-CN.md#installation) 准备 Paper 或 Folia、CraftEngine 和 KaleidoscopeLib。玩法前置模块：无。

1. 将 `cookery` 模块 JAR 放入 `plugins/KaleidoscopeLib/modules/`。
2. 将配套内容包装入 `plugins/CraftEngine/resources/kaleidoscopecookery/`。
3. 重启后用 `/kaleidoscope modules` 检查加载状态，并分发更新后的资源包。

从独立厨房迁入时，先备份旧数据并移走旧插件 JAR，再启动模块。详见[迁移说明](../../docs/MODULE_MIGRATION.md)。

## 配置

`plugins/KaleidoscopeLib/modules/cookery/` · [config.yml](resources/config.yml) · [effects.yml](resources/effects.yml)

浏览权限为 `kaleidoscopecookery.recipe.browse`，编辑命令 `/ksrecipes edit` 需要 `kaleidoscopecookery.recipe.edit`。两项默认仅 OP 可用，编辑前请备份配方。

管理权限 `kaleidoscope.admin` 可执行 `/kaleidoscope reload cookery` 重载模块设置。修改 CraftEngine 规则后执行 `/ce reload all`。

### CraftEngine 配置源码

- [精确配方](../../catalog/cookery/features/hearth/recipe.source_exact.yml)
- [比例配方](../../catalog/cookery/features/hearth/recipe.source_proportional.yml)
- [石磨](../../catalog/cookery/features/milling/recipe.generated_millstone.yml)
- [茶壶](../../catalog/cookery/features/tea/recipe.teapot.yml)

## 来源与致谢

[厨房](https://github.com/KaleidoscopeMods/KaleidoscopeCookery) · 森罗物语官方制作组

[玩法源码](logic) · [测试](tests) · [内容许可与声明](../../catalog/cookery/licenses) · [项目声明](../../NOTICE.md)
