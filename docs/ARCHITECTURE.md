# 工程分层与修改入口

| 目录 | 负责内容 | 不应放入 |
| --- | --- | --- |
| `KaleidoscopeLib-Bukkit/api` | 模块契约、任务接口、公共服务、插件兼容门面 | Minecraft 实现类、某一玩法的权限与规则 |
| `KaleidoscopeLib-Bukkit/core` | 模块发现、依赖排序、准备/激活事务、类加载生命周期 | Bukkit 玩法、CE 实现 |
| `KaleidoscopeLib-Bukkit/src` | Bukkit 宿主、任务回收、连接、消息、GUI、领地与服务适配 | 烧烤/酒馆/厨房的业务规则 |
| `content-runtime` | 共享的 CE 运行组件、实体扫描、组件桥、显示和效果设施 | 新版 NMS 签名、模块自己的内容配置 |
| `gameplay/<模块>` | 玩法、模块设置、权限和原生挂钩回调 | 复制宿主的任务/GUI/消息/保护实现 |
| `compat/gameplay` | 精确版本的原生操作；模板和生成器维护版本差异 | CE 版本猜测、玩法配置 |
| `compat/player` | 各版本玩家连接包 | 模块玩法 |
| `compat/craftengine` | 按真实 CE 依赖编译的桥 | 反射猜测不同 CE 方法 |
| `integrations/advancements` | 可选成就后端 | 模块权限 |
| `tools`、`tests`、`docs` | 依赖准备、生成/产物检查、跨模块约束、验证说明 | 发布运行时状态 |

依赖方向：玩法模块 → 公共 API/共享运行库；宿主 → core/API/按需加载的版本桥。厨房公共服务契约在 API，烧烤和酒馆通过该契约使用。各玩法入口位于 `com.dirges.kaleidoscope.<模块>`。共享运行库使用 `com.dirges.kaleidoscope.runtime`。模块标识、物品和方块 ID 保持不变。油的区块同步格式由服务端与客户端共用的 `net.kaleidoscope.lib.api.client.OilSection` 定义。

## 生命周期规则

- `onEnable` 声明服务和资源，`onPrepare` 完成原生与数据包准备，`onActivate` 激活玩法；只有提交后的任务才真正调度。
- 普通模块任务走 `ModuleContext.scheduler()`；移植代码走 `ModuleTasks`。不要把模块门面直接传给 Bukkit 原生调度器。
- 玩家/实体状态由所属实体线程读写；方块/区块由区域线程读写。异步线程只处理不可变快照与文件/计算任务。Paper 上也不能把异步线程当成主线程。
- 使用 `context.own()` 登记可关闭资源；关闭动作须幂等。注销监听器之前，已打开的菜单需停止回调并在玩家线程关闭。
- 服务端注入的类只保留 JDK/Bukkit/原生对象或可清空的回调，不能直接链接模块类加载器中的 API。
- `LoadedEntityScanner` 合并同一模块、同一启动轮次的已加载实体扫描，限制区域任务积压；后续加载实体继续由已有实体事件处理。
- CE/原生注册表条目可能随整个服务器进程存活，因此目前支持新增模块加载，不支持运行中替换/卸载注册玩法。关服回收与完整热卸载是不同的能力。

## 版本代码与生成产物

`compat/gameplay/*.java.template` 和 `tools/generate_gameplay_adapters.py` 是 gameplay 桥的修改源；生成后再编译对应版本。`compat/gameplay/v*/src/main/java` 不应手工单改，否则下次生成会覆盖。`build/`、`.tmp/`、`.gradle-user-home/` 都是构建或验证目录，不属于功能源代码。

构建必须使用每个版本真实的 CodeMC/CE 依赖。构建与字节码挂钩检查通过后，还需实际服务器验证线程边界、客户端显示、重启保存和性能。参见 `VALIDATION.md`、`COMPATIBILITY_PROGRESS.md` 与 `OPTIMIZATION_AUDIT.md`。

CE 包与模块设置分开部署：模块 JAR 放在 Lib 的 `modules/`，CE 包由管理员复制到 CE `resources/`。`ManualContentPack` 只检查路径；`PortableItemData` 只转换本模块已有组件字段并保留备份。`ChunkReadiness` 按模块复用轮询、按世界区块共享就绪状态，实际玩法回调回到所属区域。

## 玩法与配置的对应关系

先按模块和玩法查找。Java 包位于 `gameplay/<模块>/logic/com/dirges/kaleidoscope/<模块>/`，配置位于 `catalog/<模块>/features/`。

| 修改内容 | Java 包 | CE 配置举例 |
| --- | --- | --- |
| 酒馆调酒和雪克杯 | `tavern.mixology` | `mixology/display.shaker_models.yml` |
| 酒馆葡萄和藤架 | `tavern.vineyard` | `vineyard/crop.crops.yml` |
| 烟火烤串 | `grilling.skewers` | `skewers/recipe.skewers.yml` |
| 烟火油料 | `grilling.oil` 和 `grilling.pantry` | `pantry/fluid.world_oils.yml` |
| 厨房茶具 | `cookery.stations` 和 `cookery.stations.tea` | `tea/furniture.teapot.yml` |
| 末地考古 | `end.excavation` | `excavation/block.archaeology.yml` |
| 下界装备 | `nether.equipment` | `equipment/recipe.anvil_and_crafting.yml` |
| 世界名酒冷冻柜 | `worldliquor.freezer` | `cellar/appliance.freezer.yml` |
| 国味春节道具 | `chinesefood` | `festival/recipe.new_year.yml` |

每个模块保留独立的 `index.yml` 和 `assets`。`stageCatalog` 将 `features/<玩法>/<类型>.<名称>.yml` 导出为 `configuration/<类型>/<名称>.yml`，`root` 类型直接导出到 `configuration`。同一个包内两个功能不能使用同一导出路径。`compactCatalog` 再合并可安全合并的规则。仅移动功能目录不会改变配置 ID 和导出路径。

酒馆、烟火、下界、末地、世界名酒使用 `ContentModule` 共享依赖检查、原生内容注册、激活和清理。烟火在注册前准备辣椒和油，酒馆在重载前处理葡萄载体。厨房负责发布服务，国味有独立的激活流程。厨房与烟火的业务接口跟随玩法移动。升级时请配套替换宿主与七个模块。
