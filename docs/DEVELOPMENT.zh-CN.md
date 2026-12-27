# KaleidoscopeLib 开发与运维

## 开发目录与发布

七个玩法模块包括厨房、酒馆、烟火、国味、世界名酒、下界和末地。源码与 CE 资源独立维护。

- 在 `gameplay/<模块>/logic`、`tests`、`resources` 编写玩法、测试和模块资源。Gradle 仍使用 `:modules:<模块>`，通用依赖在 `gradle/gameplay.gradle`。
- 在 `catalog/<模块>/features/<玩法>` 编写 CE 规则。文件名采用 `配置类型.名称.yml`，如 `mixology/display.shaker_models.yml`。模型、贴图和语言资源放在 `assets/<命名空间>`。`index.yml` 声明命名空间。厨房现在包含完整资源，`patch.list` 只限制旧版迁移工具可写入的文件。
- `gradlew stageCatalog` 生成 `build/catalog`，供规则检查和旧版迁移工具读取。`moduleDistribution` 保留旧的分包和厨房补丁格式。不要直接编辑构建产物。
- `gradlew releaseBundle` 在原有 Java 构建依赖之外需要 Python 3.10+、PyYAML 和 Pillow。可用 `-Ppython=路径` 指定解释器。任务从七份源码生成完整的 `build/distributions/Kaleidoscope-All-7-26.2.zip`，CE 单独包为 `Kaleidoscope-CE.zip`。详见 [安装说明](INSTALL_BUNDLE.md)。
- `python -X utf8 -m unittest discover -s tools` 验证资源，`python tools/verify_distribution.py` 检查旧格式分发包、版本适配器和客户端依赖。

## 当前能力

- 模块发现、依赖排序、独立类加载器、缓存副本及重复加载检查。
- 允许新增模块热加载；不提供热卸载、运行中替换或文件监听。
- 模块拥有自己的目录、日志、监听器、命令、服务和任务。候选模块失败时自动清理。
- Paper/Folia 的全局、区域、实体和异步调度接口；任务在提交后开始运行。
- `entities()` 统一复活观察、旁观传送锁和普通实体传送；厨房只保留垃圾桶恢复逻辑，包适配随 Lib 提供。
- `inventories()` 统一背包交付、手持消耗、世界掉落与失败回滚，并提供按模块隔离的持久化返还队列。
- `clientViews()` 统一临时显示的连接监听和拦截器回收；玩法模块负责具体的显示规则。
- CraftEngine 26.5–26.12.1 的独立编译适配器：物品创建、物品 ID、内容状态、物品目录及重载事件。不使用反射调用 CE API，不支持旧版 `buildItemStack()`。
- 共享配方分页 GUI 和 AntiGriefLib 领地保护服务，模块通过统一接口调用。
- `ModuleContext.messages()` 提供模块自己的 messages.yml、MiniMessage 参数和消息动作；`gui()` 提供模块命名空间菜单及可重载布局。
- 按 Minecraft 版本选择原生桥，提供伤害类型注册、客户端配置同步、原生油、植被、标签和成就数据包接口。
- AntiGriefLib 与 UltimateAdvancementAPI 由 Lib 对接，模块只使用公共接口。权限由各模块自行声明。

## 构建

需要 JDK 21 和 JDK 25，Gradle Wrapper 为 9.7.0。常规模块和核心编译为 Java 21；26.x NMS 是单独的 Java 25 嵌套 JAR，仅在对应版本加载。

```powershell
# 不需要 NMS 开发环境即可构建 API、核心和普通示例
.\gradlew.bat :KaleidoscopeLib-Bukkit:api:build :KaleidoscopeLib-Bukkit:core:build :examples:hello:build

# 完整插件需要对应的 Mojang 映射 26.2 服务端开发 JAR
.\gradlew.bat build "-PnmsServerJar=C:\development\mapped-server-26.2.jar" "-Pnms263ServerJar=C:\development\paper-server-26.3.jar"
```

`nmsServerJar` 也可用环境变量 `KALEIDOSCOPE_NMS_26_2` 提供。使用 Paperweight 26.2.build.134-stable 开发包生成的映射服务端 JAR；不能使用启动器、未映射的 Spigot JAR 或任意 26.3 JAR 代替。仅作为编译依赖，服务端及其库不打进 Lib。

26.4 和 26.4.1 共用 v26_4 玩家、玩法和原生适配器。请使用 Java 25 和支持相应游戏版本的 CraftEngine，开发基线为 CE 26.12.1。执行 `py tools/prepare_addon_dependencies.py --ce-libraries <CE依赖目录>` 准备 Paper 26.4 构建 71 和 26.4.1 构建 91。默认编译目标为 26.4.1，可追加 `-Ppaper264Version=26.4` 切换。`:KaleidoscopeLib-Bukkit:nms:v26_4:test` 会初始化当前目标版本的注册表，检查油液注册与流动等级。客户端多版本包见 [构建说明](../client/effect-hud/ports/README.md)。

26.3 玩法桥使用 `-Pnms263ServerJar` 指定的 Paper 26.3 服务端编译。该版本的物品复制和镜像方法与 Spigot 签名不同。

完整构建会分别下载并编译 CE 26.5.3、26.6.4、26.7.4、26.8.2、26.9.1、26.10、26.11、26.12.1 的 API。使用预下载包时传 `-PceApiDirectory=<目录>`，目录按版本分文件夹，每个文件夹放 `craft-engine-core.jar`、`craft-engine-bukkit.jar`、`craft-engine-bukkit-proxy.jar`。编译每个适配器使用其对应依赖，服务器只加载匹配版本的那个。

输出：

- 完整插件：`KaleidoscopeLib-Bukkit/build/libs/`
- 公共 API：`KaleidoscopeLib-Bukkit/api/build/libs/`
- 普通示例：`examples/hello/build/libs/`，模块 ID `example_hello`，命令 `/khello`。
- 原生示例：`examples/damage/build/libs/`，模块 ID `example_damage`，注册 `example_damage:heat`；不主动伤害玩家或改变世界。

完整构建时追加 `moduleDistribution` 任务可生成 `build/distributions/KaleidoscopeLib-modules-<version>.zip`，内含 Lib、七个玩法模块、`client-mods/` 下的 Fabric HUD 模组及测试安装说明。单独构建 Minecraft 26.2 客户端模组可在工程根目录用 Java 25 执行 `./gradlew :client:effect-hud:build`，JAR 输出到 `client/effect-hud/build/libs/`。

## 迁移与客户端同步

Lib 统一注册 /ksrecipes 与 /ksrecipes edit。首次加载复制旧 `plugins/KaleidoscopeCookeryPlugin/` 中尚未存在的配置文件到 `plugins/KaleidoscopeLib/modules/cookery/`，保留原文件和既有持久化键。先移走独立厨房插件 JAR，再启动或加载厨房模块；同时存在会明确拒绝。完整 CE 厨房内容包仍由服主安装。请先在测试服使用，见迁移验收清单。

需要客户端同步的加载会关闭打开的容器，让玩家短暂进入配置阶段，然后返回游戏，可能触发正常退出/加入事件。只有失败或超时时才断开受影响连接，避免一直停在配置页面。

## 烧烤与酒馆

产物位于 `gameplay/grilling/build/libs/` 和 `gameplay/tavern/build/libs/`。二者依赖厨房，使用 /ksg、/ksg rack 与 /kst。`/ksg recipes` 和 `/kst recipes` 使用 Lib 的公共分页菜单。模块设置只导入旧插件目录中缺失的文件。CraftEngine 内容包必须手动复制，运行时不解压、不下载、不补充包内文件。

首次迁移先使用独立测试服。通过 `/kaleidoscope load <jar>` 加载新增模块；原生或 CE 注册后失败会要求重启。运行中替换和卸载仍不支持，详见[迁移说明](MODULE_MIGRATION.md)。

### WorldGuard 区域权限

- `/rg flag <区域> kaleidoscope-use deny` 禁止空手右键取走茶杯、酒类、雪克杯、调料瓶、油脂和烤架上的成品。使用 `allow` 允许取物，省略值可清除设置。
- `kaleidoscope-sit` 管理入座，`kaleidoscope-eat` 只管理已经摆放的食物。
- 手持右键吃喝（含嬗变饭袋、虚空饭袋）遵循原生进食事件和服务器已有的 `eat` 状态旗标。未提供 `eat` 时，插件不会自行注册该旗标，其他插件仍可正常取消进食。
- 爆炸、炽热冲撞、冰霜行者和燃烧瓶必须通过建造、使用、交互、放置、破坏权限检查。冒险和旁观模式默认无法使用这些危险酒。`kaleidoscope-use deny` 也可禁止这些操作。爆炸同时尊重 `tnt` 和 `other-explosion`，点火尊重 `lighter`，结冰尊重 `frosted-ice-form`。检查依据为实际酒效、品质和调酒时保存的效果，普通酒无需建造权限。
- 玩家无权使用时保留原物品。爆炸、点火、冲撞和结冰还会按实际影响位置逐一检查，防止跨领地破坏。发射器等无玩家来源只在能确认允许自动操作的位置生效。OP 和 `kaleidoscope.protection.bypass` 保留原有豁免。
- 未设置取物旗标时沿用原领地检查。其他领地插件的拒绝仍然生效。普通拆除、放置和储物容器保留原权限。

## 同步版本与分包

在项目根目录 `gradle.properties` 中设置 `releaseVersion`。Lib、七个模块和各加载器客户端使用同一发行版本。模块 API 版本、Minecraft 兼容范围和 CE 内容包格式独立管理。

配置好构建依赖后，在项目根目录运行以下命令。

```sh
./gradlew moduleDistribution compactCatalog :client:effect-hud:clientMatrix
python tools/verify_distribution.py
python tools/package_release.py
```

默认输出目录为 `build/Kaleidoscope-<version>/`，包含 Lib JAR、七个模块及对应 CE 合包、三个加载器的客户端压缩包。可用 `--output` 指定新目录。安装时先移出旧 JAR，避免同一模块出现多个版本。
