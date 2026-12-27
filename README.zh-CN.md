<p align="center">
  <img src=".github/assets/kaleidoscope-lib.png" width="480" alt="KaleidoscopeLib">
</p>

<h1 align="center">KaleidoscopePlugin(Lib)</h1>

<p align="center">从厨房开火到酒馆调酒，在 Paper 和 Folia 上体验森罗物语。</p>

<p align="center">
  <img src="https://img.shields.io/badge/Paper-1.21.2%E2%80%9326.4.1-5865F2" alt="Paper 1.21.2–26.4.1">
  <img src="https://img.shields.io/badge/Folia-supported-8B5CF6" alt="Folia">
  <img src="https://img.shields.io/badge/CraftEngine-26.9%E2%80%9326.12.1-3279B5" alt="CraftEngine 26.9–26.12.1">
  <img src="https://img.shields.io/badge/Java-21%20%2F%2025-E78336" alt="Java 21 / 25">
</p>

<p align="center">
  <a href="../../releases">版本下载</a> · <a href="#installation">安装</a> · <a href="#commands">命令</a> · <a href="#documentation">文档</a> · <a href="../../issues">问题反馈</a><br>
  <a href="README.md">English</a> · <strong>简体中文</strong><br>
  QQ 交流群 <strong>2161068984</strong>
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
| [CraftEngine](https://github.com/Xiao-MoMi/craft-engine) | 26.9–26.12.1，搭配对应版本的内容包 |
| 可选联动 | WorldGuard、PlaceholderAPI、UltimateAdvancementAPI |

请选用支持当前 Minecraft 版本的 CraftEngine。表中列出适配目标，具体核心和插件组合请在测试服验证后再上线。

<a id="installation"></a>

## 🚀 安装

1. 停服并备份世界、玩家数据、插件和内容包。从独立厨房迁移时，先移走旧厨房插件 JAR，保留原数据目录。
2. 安装 CraftEngine，将 **KaleidoscopeLib.jar** 放到 `plugins/`，将厨房和其他所需模块的 JAR 放到 `plugins/KaleidoscopeLib/modules/`。
3. 从配套 CE 压缩包的 `plugins/CraftEngine/resources/` 取出所需内容包，复制到服务器同名路径。升级前先将对应旧包移出资源目录，避免残留 YAML 重复注册，再从备份合并自定义配置。
4. 启动服务器，执行 `/kaleidoscope status` 和 `/kaleidoscope modules` 检查加载情况。通过 CraftEngine 生成并分发资源包。
5. 进入服务器接受资源包，执行 `/ksrecipes` 检查配方菜单。需要查看厨房和国味的玩家还需取得厨房浏览权限。

以厨房和酒馆为例，安装后目录如下。

```text
plugins/
├── KaleidoscopeLib.jar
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

| 模块 | 浏览权限 | 编辑权限 |
| --- | --- | --- |
| 厨房 | `kaleidoscopecookery.recipe.browse` | `kaleidoscopecookery.recipe.edit` |
| 国味 | `kaleidoscopecookery.recipe.browse` | 仅浏览 |
| 酒馆 | `kaleidoscope_tavern.recipe.browse` | `kaleidoscope_tavern.admin` |
| 烟火 | `kaleidoscope_grilling.recipe.browse` | `kaleidoscope_grilling.admin` |
| 下界 | `kaleidoscope_nether.recipe.browse` | 仅浏览 |
| 末地 | `kaleidoscope_end.recipe.browse` | 仅浏览 |
| 世界名酒 | `kaleidoscope_world_liquor.recipe.browse` | 仅浏览 |

厨房与国味的浏览权限默认仅 OP 拥有，其余模块默认允许浏览。编辑权限默认仅 OP 拥有。酒馆与烟火的管理权限也允许发放物品和重载配置，请谨慎授予。

- **厨房**　选择厨具后新增或修改配方，也可管理汤底和食材分组。编辑前请备份 CE 配置。
- **酒馆与烟火**　选择雪克杯或烧烤架配方，用箭头切换同类设备的兼容成品，点击保存。修改立即用于后续制作，保存在模块目录的 `recipe-results.properties`。点击“恢复 CE 默认成品”可撤销该条修改。其他特殊工艺仍需修改 CE 配置。

### Lib 管理命令

下列命令需要 `kaleidoscope.admin`，默认仅 OP 拥有。

| 命令 | 用途 |
| --- | --- |
| `/kaleidoscope modules` | 查看模块 ID、版本和 JAR 文件名 |
| `/kaleidoscope status` | 检查加载状态、Minecraft、NMS 和 CraftEngine 适配 |
| `/kaleidoscope reload` | 重载全部模块配置，与 `/kaleidoscope reload all` 相同 |
| `/kaleidoscope reload tavern` | 只重载酒馆。将 `tavern` 换成其他已加载模块 ID 即可 |
| `/kaleidoscope load <文件名.jar>` | 从模块目录加载新 JAR。先启用依赖，替换已加载的 JAR 需重启 |
| `/kcstatus` | 查看厨房服务是否就绪、物品数和 CE 版本 |

### 模块快捷命令

酒馆 `/kt`、烟火 `/kg`、下界 `/kn`、末地 `/ke`、世界名酒 `/kwl` 共用以下子命令。以酒馆为例，`/kt recipes` 打开配方，`/kt recipes shaker 1` 查看雪克杯配方第一页，`/kt status` 查看模块状态。`/kt reload` 和 `/kt give <玩家> <物品ID> [数量]` 需要对应模块的 `.admin` 权限。

- `/kg hud on` 和 `/kg hud off` 切换个人设备提示。`/kgrack` 打开附近高级厨具架。
- `/kg grill unlock` 解除准星指向的烧烤架的自动化占用，需要当地交互权限。`/kg grill unlockall` 需要 `kaleidoscope_grilling.admin`。
- `/ktbrew add` 和 `/ktbrew max` 提升五格内目标酒桶的品质，需要 `kaleidoscope_world_liquor.admin`。

### 自定义效果

拥有 `minecraft.command.effect` 或 `kaleidoscope.admin` 可使用 `/keffect list` 查看效果 ID，使用 `/keffect give <目标> <效果ID> [秒数] [放大器]` 添加效果，默认 30 秒、放大器 0。`/keffect clear <目标> [效果ID]` 省略 ID 时清除目标的全部森罗效果。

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
