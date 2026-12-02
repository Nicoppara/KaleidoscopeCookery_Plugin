# 目录与职责

插件负责烹饪玩法、菜单、存档和展示发包。CraftEngine 资源包负责注册工位和物品，并提供客户端要用的模型、贴图和声音。

## 插件

Java 源码根目录为 `src/main/java/net/kaleidoscope/cookery/`。

| 目录 | 职责 |
| --- | --- |
| `wok/` | `CookeryPlugin` 初始化四种工位、配置、菜单和事件。其余类负责炒锅加油、翻炒、火候、出锅，以及两口锅共用的菜谱菜单和食材提示。 |
| `wok/render/` | 装配并发送虚拟展示实体的数据包，处理观众追踪、槽位差量和短射线提示复用。 |
| `stockpot/` | 汤锅装桶、加料、精确匹配、炖煮和盛出。管理锅盖、液面、锅内食材及其交互选区。 |
| `basin/` | 猪油瓷盆放油、取油和给锅铲上油。管理开盖、液面和交互选区。 |
| `chopping/` | 砧板交互、切片进度和切菜动画。按食材贴图生成切片模型。 |
| `recipe/` | 炒锅与汤锅共用的精确配方数据、食材替换组和出锅容器。 |
| `render/` | 共用的液面、锅盖空间与观众判断、粒子和声音，以及盛出容器提示。 |
| `api/` | 对外提供只读的炒锅食材、菜谱和成品目录，供自建菜单读取。 |

| `src/main/resources/` 中的配置 | 职责 |
| --- | --- |
| `plugin.yml` | 插件入口、版本和 CraftEngine 依赖。 |
| `config.yml` | 语言、炒锅参数和锅顶提示。提示可选 `ce` 或 `ray`。 |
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
| `configuration/appliance/` | 砧板、炒锅、汤锅和瓷盆的工位定义、方块状态、模型和插件行为绑定。 |
| `configuration/item/` | 油脂、普通锅铲和带油锅铲等物品定义。 |
| `configuration/dish/` | 炒锅成品物品定义。配方和食材数量在插件 YAML 中配置。 |
| `configuration/template/` | 炒锅外观与支架的共用模板。 |
| `configuration/lang/` | 客户端物品名称的多语言翻译。 |
| `configuration/sound/` | 烹饪声音的注册与音频文件映射。 |
| `resourcepack/assets/kaleidoscopecookery/models/` | `block/kitchen/` 存放工位模型，`item/kitchen/` 存放菜刀等物品模型。 |
| `resourcepack/assets/kaleidoscopecookery/textures/` | 工位、工具和菜品贴图，按 `block/kitchen/`、`item/kitchen/` 和 `item/dish/` 放置。 |
| `resourcepack/assets/kaleidoscopecookery/sounds/` | 汤锅等烹饪音频。 |

改配方和菜单布局看插件配置，改物品 ID、方块外观、贴图或声音看 CraftEngine 包。 [配置说明](CONFIGURATION.zh-CN.md)
