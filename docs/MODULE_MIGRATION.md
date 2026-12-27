# 模块准备与下一步迁移

厨房、烧烤和酒馆玩法已接入模块入口。构建及自动化检查通过，未完成实服验收。

| 模块 | 必需模块 | 已具备 |
| --- | --- | --- |
| cookery | 无 | 厨房玩法、九套 NMS、配方浏览编辑、`CookeryService`、`/kcrecipe`、`/kcfood`、`/kcstatus` |
| grilling | cookery | 烧烤架、串签、调味、原生油、花椒生成、厨房联动、`/kg`、`/kgrack` |
| tavern | cookery | 压汁、酿造、调酒、容器、家具、灯串、葡萄生成、配方解锁、`/kt` |

三个 JAR 输出在各自 `gameplay/<模块>/build/libs/`。放入 Lib 的模块目录即可按依赖顺序加载。单独加载烧烤或酒馆会因缺少厨房而拒绝。描述文件同时声明所需 CE 能力，未安装或不支持 CE 时在候选模块实例化前拒绝。

## 共用层

- `ModuleContext.scheduler()`：模块所有的 Folia/Paper 任务。
- `ModuleContext.craftEngine()`：七条 CE 版本路线的编译适配。
- `ModuleContext.protection()`：统一 AntiGriefLib，保留厨房使用的放置、破坏、交互、开容器检查语义。
- `ModuleContext.recipeMenus()`：公共配方列表、图标、分页、权限和回调注册，不把 `ApplianceType` 或某一种配方模型硬编码到 Lib。
- `ModuleContext.messages()`：模块消息服务支持 chat/actionbar/title/sound、字面量参数和失败重载保留旧快照。厨房控制台翻译也通过该服务加载。
- `ModuleContext.gui()`：按语义角色定义菜单布局和展示窗口。各模块的配置位于自己的 `ui/menus/` 目录，使用独立命名空间。
- `CookeryService`：厨房内容状态、物品查询与识别；保留 `kaleidoscopecookery:*` 的既有 ID。

厨房的首页与列表已使用公共 GUI，列表按当前页构造物品图标，保留详情和编辑表单；加工、掉落、厨具行为仍属于厨房模块。领地判断已改为公共保护服务，并保留旧厨房显式绕过权限。空玩家仍拒绝操作。原有详细页面的 CE GUI 暂保留；公共窗口是展示型，不承担编辑器里的物品交易。

烧烤和酒馆的 48 个相同公共类，以及一个辅助类，合并为 `content-runtime`。它只随 Lib 打包和加载一次。模块类加载器可访问声明依赖的厨房类及字节码，配置资源始终优先读取自己的 JAR。公共效果的 CE 回调改为类型调用。

三个原插件工程没有修改。厨房旧菜单的详情与编辑配置仍可使用；首页与列表布局转为 `ui/menus/home.yml`、`ui/menus/list.yml`。PAPI 使用 Lib 作为 Bukkit 注册归属。成就后端移至 Lib，模块保留玩法条件。

## 加载与数据边界

厨房要求 CE 26.9–26.11；检测到旧独立厨房插件时拒绝加载，避免相同 CE 类型与命令重复注册。静态行为注册放在模块 `onActivate()` 阶段，若该阶段失败则保留原有模块、阻止继续重试并要求重启，因为 CE 类型注册没有完整的公开卸载能力。

首次加载只复制旧厨房目录中目标不存在的文件，不删除或覆盖旧配置。持久化物品配方键、垃圾桶恢复键等保持原 `kaleidoscopecookeryplugin:*`。模块启动后等待 CE 初始加载完成，再请求一次内容重载以应用新注册的解析器；失败会明确写日志。

## 构建厨房

运行 `python tools/prepare_cookery_dependencies.py` 准备编译依赖与本地 BuildTools 的 NMS JAR；可用 `--ultimate-api-jar <路径>` 提供兼容的 UltimateAdvancementAPI。默认 Maven 构建依赖 2.8.1，本地此次使用兼容的 2.8.0 Folia API 编译。运行时仍需单独安装成就插件。

本地依赖构建增加 `-PcookeryDependencies=.tmp/cookery-deps`。九个 NMS 编译输入位于 `.tmp/cookery-deps/nms/`，对应七个 1.21.x 分支与 26.1/26.2；26.3 使用 26.2 兼容实现。打包时将 1.21.x 的版本化 CraftBukkit 引用重定位为 Paper/Folia 的非版本化包，避免自定义模块类加载器绕过 Paper 插件重映射。

## 本轮原生与公共接口边界

AntiGriefLib 的唯一实例属于 Lib，模块通过 `ProtectionService` 检查方块、实体操作。厨房的浏览、编辑、保护绕过权限仍由厨房模块声明。

UltimateAdvancementAPI 仅在 Lib 的可选集成 JAR 中引用。厨房提供成就树与触发条件，Lib 负责后端、语言和进度；烧烤与酒馆通过 `AdvancementService.awardCriterion` 授予数据包成就。

`onPrepare()` 在玩法启用前等待原生资源准备。26.3 油、植被编解码器、伤害注册和客户端门控由 Lib NMS 实现；模块通过接口提供类型定义及生成回调。标签和原版成就压缩为数据包，由 Lib 安装和重载。普通 `/reload` 不能替代该事务。

Folia 全局、实体、区域、异步任务统一归属模块；初始化失败和关闭会取消。已有的 NMS/ByteBuddy 拦截仍保留，未整体重写成无反射实现；CE 版本桥继续使用各版本真实依赖独立编译。

烧烤和酒馆使用 Minecraft 1.21–26.3 / CE 26.9–26.11；1.21.x 使用 Java 21，26.x 使用 Java 25。`/kg recipes` 与 `/kt recipes` 接入公共分页菜单。烧烤定量配方按食材多重集匹配，同时保留模糊配方。Lib 只追加原生类型，不支持卸载或替换这些类型；注册后失败需要重启。

烧烤和酒馆构建前运行 `python tools/prepare_addon_dependencies.py --ce-libraries <CraftEngine/libs> --java <JDK25/bin/java>`。脚本只生成并校验编译依赖，不启动服务端。完整构建增加 `-Pnms263ServerJar=.tmp/addon-deps/paper-server-26.3.jar`。CE 26.10 的三个 API JAR 仍由 `tools/check_ce_api.py --directory .tmp/ce-api --download --versions 26.10` 准备。

## 待实服验收

Paper/Folia 1.21–26.3 启动及在线追加、原版客户端重配置、CE 全量资源重载、已有厨具的厨房联动、原生油流动与跨区交互、花椒及葡萄新地形生成、酒馆配方解锁、家具和灯串、UAA 语言及持久化均待实服验证。已有世界区块不补生成植物。本次未运行或修改已有服务器。
