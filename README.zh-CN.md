<p align="center">
  <img src=".github/assets/kaleidoscope-lib.png" width="480" alt="KaleidoscopeLib">
</p>

<h1 align="center">KaleidoscopePlugin(Lib)</h1>

<p align="center">从厨房开火到酒馆调酒，在 Paper 和 Folia 上体验森罗物语。</p>

<p align="center">
  <img src="https://img.shields.io/badge/Paper-1.21.2%E2%80%9326.4.1-5865F2" alt="Paper 1.21.2–26.4.1">
  <img src="https://img.shields.io/badge/Folia-supported-8B5CF6" alt="Folia">
  <img src="https://img.shields.io/badge/CraftEngine-26.9%E2%80%9326.12.3-3279B5" alt="CraftEngine 26.9–26.12.3">
  <img src="https://img.shields.io/badge/Java-21%20%2F%2025-E78336" alt="Java 21 / 25">
</p>

<p align="center">
  <a href="../../releases">版本下载</a> · <a href="#installation">安装</a> · <a href="#commands">命令</a> · <a href="#documentation">文档</a> · <a href="../../issues">问题反馈</a><br>
  <a href="README.md">English</a> · <strong>简体中文</strong><br>
  <a href="https://qm.qq.com/q/KQb4VL0eIi">QQ 交流群</a> · <a href="https://discord.gg/f2ssagVab">Discord</a>
</p>

## 🍳 简介

**KaleidoscopeLib** 是森罗物语的 Paper / Folia 模块宿主。先装厨房，再按服务器需要添加其他玩法。玩家使用原版客户端接受服务器资源包后，就可以推磨、炒菜、烤串和调酒。

CraftEngine 提供自定义物品、方块、家具和资源包。Lib 负责加载模块、调度区域任务，并为各模块提供配方菜单、背包交付和领地保护检查。[可选客户端模组](client/effect-hud/ports/README.md) 提供效果提示和额外的渲染功能。

## 🧩 玩法模块

| 模块 | 玩法 | 前置模块 |
| --- | --- | --- |
| [厨房](gameplay/cookery/README.zh-CN.md) · `cookery` | 切菜、翻炒、煲汤、蒸制、石磨加工 | — |
| [酒馆](gameplay/tavern/README.zh-CN.md) · `tavern` | 葡萄种植、压榨、酒桶酿造、雪克杯调酒 | `cookery` |
| [烟火](gameplay/grilling/README.zh-CN.md) · `grilling` | 串制食材、烤架翻面、榨油、调味 | `cookery` |
| [国味](gameplay/chinesefood/README.zh-CN.md) · `chinesefood` | 地方菜、食材和特色配方 | `cookery` |
| [世界名酒](gameplay/worldliquor/README.zh-CN.md) · `worldliquor` | 特色酒品、冰柜和饮酒效果 | `cookery` + `tavern` |
| [下界](gameplay/nether/README.zh-CN.md) · `nether` | 下界作物、食材和食物效果 | `cookery` |
| [末地](gameplay/end/README.zh-CN.md) · `end` | 末地食材、考古和末影螨繁殖 | `cookery` |

## 📦 运行环境

| 组件 | 玩法模块要求 |
| --- | --- |
| Paper 或 Folia | Minecraft 1.21.2–26.4.1 |
| Java | 1.21.x 使用 Java 21，26.x 使用 Java 25 |
| [CraftEngine](https://github.com/Xiao-MoMi/craft-engine) | 26.9–26.12.3，搭配对应版本的内容包 |
| 可选联动 | WorldGuard、PlaceholderAPI、UltimateAdvancementAPI |

请选用支持当前 Minecraft 版本的 CraftEngine。表中列出适配目标，具体核心和插件组合请在测试服验证后再上线。

<a id="installation"></a>

## 🚀 安装

Lib 和七个官方模块使用同一版本号。升级时先停服，移出旧版 Lib 与已安装模块的 JAR，保留数据目录和配置，再放入同版本的新文件。构建时只需在 [gradle.properties](gradle.properties) 修改 `releaseVersion`。

1. 停服并备份世界、玩家数据、插件和内容包。从独立厨房迁移时，先移走旧厨房插件 JAR，保留原数据目录。
2. 安装 CraftEngine，将 `KaleidoscopeLib-<version>.jar` 放到 `plugins/`，将厨房和其他所需模块的 JAR 放到 `plugins/KaleidoscopeLib/modules/`。
3. 从配套 CE 压缩包的 `plugins/CraftEngine/resources/` 取出所需内容包，复制到服务器同名路径。升级前先将对应旧包移出资源目录，避免残留 YAML 重复注册，再从备份合并自定义配置。
4. 启动服务器，执行 `/kaleidoscope status` 和 `/kaleidoscope modules` 检查加载情况。通过 CraftEngine 生成并分发资源包。
5. 进入服务器接受资源包，执行 `/ksrecipes` 检查配方菜单。需要查看厨房和国味的玩家还需取得厨房浏览权限。

以厨房和酒馆为例，安装后目录如下。

```text
plugins/
├── KaleidoscopeLib-<version>.jar
├── KaleidoscopeLib/
│   └── modules/
│       ├── KaleidoscopeCookeryModule-<version>.jar
│       ├── KaleidoscopeTavernModule-<version>.jar
│       ├── cookery/
│       └── tavern/
└── CraftEngine/
    └── resources/
        ├── kaleidoscopecookery/
        └── kaleidoscope_tavern/
```

<a id="commands"></a>

## 🎮 命令与权限

### 配方菜单

在游戏内输入 `/ksrecipes`，选择已启用的模块。输入 `/ksrecipes edit` 或点击菜单右下角的书进入管理界面。菜单只显示你有权限使用的入口。

**旧版厨房命令迁移**　请同步更新菜单、NPC 和快捷指令。旧命令已移除，厨房权限节点保持不变。

| 旧命令 | 现用命令 | 厨房权限 |
| --- | --- | --- |
| `/kcrecipe`、`/kcfood` | `/ksrecipes` 选择厨房，或直接输入 `/ksc recipes` | `kaleidoscopecookery.recipe.browse` |
| `/kcrecipe edit`、`/kcfood edit` | `/ksrecipes edit` 选择厨房 | `kaleidoscopecookery.recipe.edit` |

| 模块 | 直接查配方 | 浏览权限 | 编辑权限 | 管理权限 |
| --- | --- | --- | --- | --- |
| 厨房 | `/ksc recipes` | `kaleidoscopecookery.recipe.browse` | `kaleidoscopecookery.recipe.edit` | `kaleidoscope.admin` |
| 国味 | `/kscf recipes` | `kaleidoscopecookery.recipe.browse` | 仅浏览 | — |
| 酒馆 | `/kst recipes` | `kaleidoscope_tavern.recipe.browse` | `kaleidoscope_tavern.admin` | `kaleidoscope_tavern.admin` |
| 烟火 | `/ksg recipes` | `kaleidoscope_grilling.recipe.browse` | `kaleidoscope_grilling.admin` | `kaleidoscope_grilling.admin` |
| 下界 | `/ksn recipes` | `kaleidoscope_nether.recipe.browse` | 仅浏览 | `kaleidoscope_nether.admin` |
| 末地 | `/kse recipes` | `kaleidoscope_end.recipe.browse` | 仅浏览 | `kaleidoscope_end.admin` |
| 世界名酒 | `/kswl recipes` | `kaleidoscope_world_liquor.recipe.browse` | 仅浏览 | `kaleidoscope_world_liquor.admin` |

厨房和国味的浏览权限默认仅 OP 拥有，其他模块默认允许浏览。编辑与管理权限默认仅 OP 拥有。酒馆和烟火的编辑权限同时允许发放物品、重载配置，请谨慎授予。Lib 的管理权限不会自动授予各模块的独立权限。

- **厨房**　按厨具新增或修改配方，管理汤底和食材分组。编辑前请备份 CE 配置。
- **酒馆与烟火**　选择雪克杯或烧烤架配方，用箭头选择兼容成品。保存后对新制作生效，覆盖记录位于模块目录的 `recipe-results.properties`。点击“恢复默认成品”撤销单条修改。
- **模块开发**　参阅[配方 API 和示例模块](docs/RECIPE_API.zh-CN.md)。

### 模块命令

前四行适用于酒馆 `/kst`、烟火 `/ksg`、下界 `/ksn`、末地 `/kse` 和世界名酒 `/kswl`。玩家执行 `/kst recipes` 或 `/kst recipes all` 打开菜单，指定设备后按页列出配方，例如 `/kst recipes shaker 1`。

厨房和国味分别使用 `/ksc recipes` 和 `/kscf recipes`。管理员可用 `/kaleidoscope reload cookery` 重载厨房配置。修改 CE 内容包后执行 `/ce reload all`，替换 JAR 后需重启服务器。

| 命令 | 用途 | 权限 |
| --- | --- | --- |
| `/kst recipes [设备] [页码]` | 按设备与页码查询配方 | 对应模块浏览权限 |
| `/kst status` | 检查模块物品、配方和效果 | 无额外权限 |
| `/kst reload` | 重载模块配置与效果 | 对应模块管理权限 |
| `/kst give <玩家> <物品ID> [数量]` | 向在线玩家发放 1–64 件物品 | 对应模块管理权限 |
| `/ksc status` | 检查厨房就绪状态、物品数和 CE 版本 | `kaleidoscope.admin` |
| `/ksg hud on`、`/ksg hud off` | 开关个人设备提示 | 玩家可用 |
| `/ksg rack` | 打开附近的高级厨具架 | 玩家可用，受厨具架访问限制 |
| `/ksg grill unlock` | 解除准星指向的烧烤架的自动化占用 | 当地交互权限 |
| `/ksg grill unlockall` | 解除全部烧烤架的自动化占用 | `kaleidoscope_grilling.admin` |
| `/kswl barrel add`、`/kswl barrel max` | 提升或拉满五格内目标酒桶的品质 | `kaleidoscope_world_liquor.admin` |

### Lib 管理与效果

| 命令 | 用途 | 权限 |
| --- | --- | --- |
| `/kaleidoscope modules` | 列出模块 ID、版本和 JAR 文件名 | `kaleidoscope.admin` |
| `/kaleidoscope status` | 检查加载状态、Minecraft、NMS 和 CE 适配 | `kaleidoscope.admin` |
| `/kaleidoscope reload [模块ID]` | 重载指定模块，省略 ID 或填 `all` 时重载全部 | `kaleidoscope.admin` |
| `/kaleidoscope load <文件名.jar>` | 加载新模块，需先启用依赖，替换已加载的模块须重启 | `kaleidoscope.admin` |
| `/keffect list` | 列出效果 ID | `minecraft.command.effect` 或 `kaleidoscope.admin` |
| `/keffect give <目标> <效果ID> [秒数] [放大器]` | 添加效果，默认 30 秒、放大器 0 | `minecraft.command.effect` 或 `kaleidoscope.admin` |
| `/keffect clear <目标> [效果ID]` | 清除指定效果，省略 ID 时清除全部森罗效果 | `minecraft.command.effect` 或 `kaleidoscope.admin` |

### 修改后如何生效

- **模块设置**　修改 `plugins/KaleidoscopeLib/modules/<id>/config.yml` 或模块提供的 `effects.yml`，执行 `/kaleidoscope reload <id>`。[酒馆默认配置](gameplay/tavern/resources/config.yml) 包含药水调酒上限和穿草隐身装备显示选项。
- **配方与资源**　修改 CE 数据后执行 `/ce reload all`。换模型、贴图或字体后还要重新生成并分发资源包。
- **更新 JAR**　替换后重启服务器。当前运行的模块会继续使用已加载的副本。

## 📊 使用统计

<p align="center">
  <a href="https://bstats.org/plugin/bukkit/KaleidoscopeCookeryPlugin/32444">
    <img src="https://bstats.org/signatures/bukkit/KaleidoscopeCookeryPlugin.svg" width="800" alt="bStats 项目 32444 的服务器数与玩家数">
  </a>
</p>

Lib 使用 [bStats 项目 32444](https://bstats.org/plugin/bukkit/KaleidoscopeCookeryPlugin/32444) 提交匿名使用统计，统计页沿用独立厨房插件的名称。若要关闭，在 `plugins/bStats/config.yml` 中设置 `enabled: false` 后重启服务器。

<a id="documentation"></a>

## 📚 文档

- [安装与升级](docs/INSTALL_BUNDLE.md)
- [独立插件迁移](docs/MODULE_MIGRATION.md)
- [构建、内容包与 WorldGuard](docs/DEVELOPMENT.zh-CN.md)
- [模块 API 与示例](docs/MODULES.md)
- [CraftEngine 版本适配](docs/CRAFTENGINE.md)
- [实服验收清单](docs/VALIDATION.md)
- [源码结构](docs/ARCHITECTURE.md)

## 🙏 致谢与许可

感谢**森罗物语官方制作组**创作的[厨房](https://github.com/KaleidoscopeMods/KaleidoscopeCookery)和[酒馆](https://github.com/KaleidoscopeMods/KaleidoscopeTavern)。同时感谢以下扩展模组的作者与 Fabric 移植维护者。

| 扩展模组 | 作者与移植维护者 |
| --- | --- |
| [烟火](https://github.com/breezeth-CN/KaleidoscopeGrilling) | [breezeth](https://github.com/breezeth-CN) |
| [国味](https://github.com/Dobelring/KaleidoscopeChineseFood-Refabricated) | 原作：辰笺渡月（ChenjdyUltra）、白馒头（BmtUltra）、白帆小喵L（bf_meow）、witzig梦行粥。Fabric 移植：Dobelring |
| [世界名酒](https://github.com/Dobelring/KaleidoscopeWorldLiquor-Refabricated) | 原作：白馒头（BmtUltra）、辰笺渡月（ChenjdyUltra）、白帆小喵L（bf_meow）。Fabric 移植：Dobelring |
| [下界](https://github.com/NightEpiphany/KaleidoscopeNether-Refabricated) | Fabric 版署名：BmtUltra、NightEpiphany |
| [末地](https://github.com/NightEpiphany/KaleidoscopeEnd-Refabricated) | Fabric 版署名：BmtUltra、NightEpiphany |

项目来源见 [NOTICE](NOTICE.md)，各模块与内容包的授权以 [gameplay](gameplay) 和 [catalog](catalog) 中随附的许可文件为准。

厨房原模组的[代码](gameplay/cookery/resources/licenses/KaleidoscopeCookery-LICENSE-CODE.txt)使用 BSD-3-Clause，[美术与游戏文本](gameplay/cookery/resources/licenses/KaleidoscopeCookery-LICENSE-ASSETS.txt)使用 CC BY-NC-SA 4.0。详见[厨房来源声明](gameplay/cookery/resources/licenses/KaleidoscopeCookery-NOTICE.txt)。
