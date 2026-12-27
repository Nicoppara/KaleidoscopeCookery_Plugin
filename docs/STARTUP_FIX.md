# Folia 模块启动修复

2026-12-06：DTest 的 `shiroha-26.2` 禁止调用 `MinecraftServer.reloadResources()`。旧逻辑在烧烤模块准备阶段失败，随后整批模块回滚，导致 CE 报告大量未知行为；命令清理另有不可删除迭代器异常。

修复后：

- 不再打包、安装或重载 `datapack.zip`。模块标签由十套版本对应的 NMS 实现直接注册，保留原版和其他插件的成员，失败及停用时可恢复。
- 三模块成就统一经 Lib 接入 UltimateAdvancementAPI；烧烤 21 条、酒馆 114 条源定义，保留条件分组、经验奖励和配方解锁。厨房原有 UAA 服务保留。
- 启动阶段先注册模块、后由 CE 进行首次解析；运行时新增模块才请求合并后的 CE 重载。
- 修复模块初始化状态、CE 26.9 隔离类加载、旧式命令表清理、要塞结构查询签名、Bukkit 属性类/接口兼容和灯串 YAML `on` 键。
- UAA 重载时替换已关闭会话，避免在模块资源列表中积累旧成就树。离线玩家待发奖励在退出时清理。

UAA 测试插件基于已有 `UltimateAdvancementAPI-Plugin-2.8.0-folia.jar`，加入 [IOVEYOUMC0 的 UAA 分支](https://github.com/IOVEYOUMC0/UltimateAdvancementAPI/commit/041ec52) 的 26.2/26.3 NMS 适配器及版本表；保留原 Folia 调度实现。不是官方原版 2.8.2。来源和改动记录同时写入 JAR 内 `FOLIA-ADAPTER-SOURCE.txt`。

验证使用隔离目录、DTest 相同 26.2 内核、CE 26.9.2 和上述 UAA；没有打开 DTest 世界。三个模块启用成功，厨房 34 个 UAA 定义、烧烤 21 个、酒馆 114 个，CE 厨房方块自检 11/11。交互、多人跨区域场景及所有旧版本仍需各自实服验收。

部署只在停服后进行，备份被替换的 JAR/CE 配置，保留全部 CE 方块状态编号；移走之前失败逻辑写下的 `world/datapacks/kaleidoscope-grilling.zip`、`kaleidoscope-tavern.zip`。不提高 2000 状态上限。
