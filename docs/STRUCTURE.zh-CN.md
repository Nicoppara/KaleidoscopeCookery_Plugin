# 目录与职责

插件负责烹饪玩法、菜单、存档和展示发包。CraftEngine 资源包负责注册工位和物品，并提供客户端要用的模型、贴图和声音。

## 插件

Java 源码根目录为 `src/main/java/net/kaleidoscope/cookery/`。

| 路径 | 职责 |
| --- | --- |
| `CookeryPlugin.java` | 插件入口，接线工位、配置、公共服务和事件。 |
| `wok/` | 炒锅的加油、翻炒、火候、出锅、锅身动画和菜谱目录实现。 |
| `stockpot/` | 汤锅的装水、加料、炖煮和盛出，管理锅盖、汤面和食材展示。 |
| `basin/` | 猪油瓷盆的存取油、锅铲上油、开盖和液面。 |
| `chopping/` | 砧板交互、切片进度、切菜动画和切片模型生成。 |
| `millstone/` | 石磨配方、研磨状态、手推、供料箱、绕磨地形、发包动物与出料。 |
| `recipe/` | 精确配方与可选菜谱工位的共用契约。 |
| `menu/` | 菜谱菜单、格位布局、物品图标、收藏和菜单命令执行。 |
| `hint/` | 锅顶食材与数字、短射线判定、观众范围及提示退场。 |
| `render/` | 共用液面、盖板观众、食材展示定时器、音效和粒子播放。各工位决定自己的音效参数。 |
| `render/packet/` | 组包、发送和增量更新虚拟展示实体。 |
| `world/` | 热源、方块支撑和盖板空间查询。 |
| `item/` | 工位共用的 NMS 物品掉落入口。 |
| `config/`、`message/` | 配置读取与校验、语言消息和原版容器提示。 |
| `api/` | 自建界面可读取的炒锅食材、菜谱和成品目录。 |

各工位之间没有直接依赖。工位通过公共接口使用菜单、提示等服务，入口负责把具体实现和配置接好。

| `src/main/resources/` 中的配置 | 职责 |
| --- | --- |
| `plugin.yml` | 插件入口、版本和 CraftEngine 依赖。 |
| `config.yml` | 语言、`pot` 下的炒锅参数和顶层 `hints` 下的共用锅顶提示。 |
| `wok-ingredients.yml`、`wok-recipes.yml` | 食材所需铲数和炒锅菜谱。 |
| `stockpot-recipes.yml` | 汤锅菜谱、所需液体、炖煮时间和出锅容器。 |
| `wok-menu.yml`、`stockpot-menu.yml` | 菜谱界面的格位、按钮、物品说明和菜单模板。 |
| `chopping-ingredients.yml` | 砧板支持的食材和对应的切片贴图。 |
| `lang/`、`licenses/` | 插件消息和随 JAR 分发的授权文件。 |

服主的运行配置在 `plugins/KaleidoscopeCookeryPlugin/`。这里还会生成 `generated-chopping.zip`，由插件在 CraftEngine 打包时加入客户端资源包。Gradle 构建出的插件 JAR 在 `build/libs/`。

## CraftEngine 资源包

源目录为 `Kaleidoscope/kaleidoscopecookery/`，安装到 `plugins/CraftEngine/resources/`。

| 路径 | 职责 |
| --- | --- |
| `pack.yml` | 声明 `kaleidoscopecookery` 命名空间。 |
| `configuration/appliance/` | 各工位的定义、模型和插件行为绑定。石磨使用 `millstone.yml` 中的家具与碰撞配置。 |
| `configuration/item/` | `cooking_tools.yml` 定义油脂、普通锅铲和带油锅铲，供炒锅和瓷盆使用。 |
| `configuration/dish/` | 炒锅成品物品定义。配方和食材数量在插件 YAML 中配置。 |
| `configuration/template/` | 炒锅外观与支架的共用模板。 |
| `configuration/lang/` | 客户端物品名称的多语言翻译。 |
| `configuration/sound/` | 烹饪声音的注册与音频文件映射。 |
| `resourcepack/assets/kaleidoscopecookery/models/` | `block/kitchen/` 存放工位模型，`item/kitchen/` 存放菜刀等物品模型。 |
| `resourcepack/assets/kaleidoscopecookery/textures/` | 工位、工具和菜品贴图，按 `block/kitchen/`、`item/kitchen/` 和 `item/dish/` 放置。 |
| `resourcepack/assets/kaleidoscopecookery/sounds/` | 汤锅等烹饪音频。 |

改配方和菜单布局看插件配置，改物品 ID、方块外观、贴图或声音看 CraftEngine 包。 [配置说明](CONFIGURATION.zh-CN.md)
