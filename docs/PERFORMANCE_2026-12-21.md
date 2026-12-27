# 森罗物语 26.2 性能优化与验证记录

2026-12-21（香港时间） · [七个上游的玩法差异](./UPSTREAM_GAMEPLAY_2026-12-21.md) · [420 行配方对照表](./UPSTREAM_RECIPES_2026-12-21.csv)

## 结果摘要

使用隔离服注册的 148 条精确配方，在同一台机器上做了两次独立对照。**精确匹配的单次耗时下降 91.5% 至 91.6%，线程分配量下降 98.0%**。六种状态并存时，效果计时单步耗时下降 22.7% 至 36.1%，分配量下降 61.8% 至 63.4%。这两处有直接计时。其他改动以访问次数、调度上限、回归用例和隔离服行为验证，未测整服 TPS、MSPT 或客户端帧率提升。

本轮以开始检查时的工作区为对照，保留已有的迁移和未提交内容。涉及 42 个生产 Java 文件、15 个测试或集成探针文件。未调整配方成本、食物增益、战斗数值、掉落或飞行策略。另修复两处旧版 CraftEngine 兼容问题，恢复原先会中断的生成及冰柜重载流程。

## 独立测量

| 测量对象 | 轮次 | 优化前 → 后（纳秒/次） | 耗时降幅 | 优化前 → 后（字节/次） | 分配降幅 |
| --- | --- | ---: | ---: | ---: | ---: |
| 精确配方查询 | 首轮 | 6,015.4 → 503.1 | 91.6% | 6,248.1 → 122.9 | 98.0% |
| 精确配方查询 | 复跑 | 6,362.7 → 540.5 | 91.5% | 6,248.1 → 122.9 | 98.0% |
| 效果计时 | 首轮 | 219.6 → 140.3 | 36.1% | 263.4 → 100.6 | 61.8% |
| 效果计时 | 复跑 | 257.8 → 199.4 | 22.7% | 275.0 → 100.6 | 63.4% |

- **测量方法**　JDK 25，每个 JVM 使用 192 MiB 固定堆。前后各启动三个独立 JVM，按前、后、后、前、前、后的次序运行。每个 JVM 在预热后测 15 轮，取中位数，再取同版本三个进程的中位数。用 System.nanoTime 计时，ThreadMXBean 读取该线程分配量。字节数是短期对象分配，不能直接视作常驻内存节省。
- **精确配方**　148 条均逆序输入，再为每条替换一个材料为不存在的 ID，组成命中和未命中各 148 个的固定乱序样本。逐条核对返回的配方 ID 或空值。预热 10 轮，每轮遍历 20 遍，按 5,920 次查询平均。索引在加载配方时建立，计时不含重载、物品解析、柔性回退、背包扣料或显示更新。
- **效果计时**　每轮 50,000 步，预热 8 轮。六种效果各两层，每步推进并读有效等级，每 20 步编码并读取剩余时间，每 50 步加一层短效果。两侧输出校验值相同。测试不包含世界查询、附近生物、粒子和网络。
- **复跑**　资料包的 reproduce 目录含基线与本轮相关源码、148 条样本、运行脚本及复跑结果。将 --ce 指向本地 CraftEngine 26.12-SNAPSHOT 与 Adventure API、Key 等依赖 JAR 所在目录。无需启动服务端。脚本会更新 reproduce/results.json，如需保留原始记录请在副本中运行。

~~~powershell
py -X utf8 .\reproduce\run.py --java-home "D:\Java\jdk25" --ce ".\.tmp\ce-api\26.12-SNAPSHOT"
~~~

## 具体改动与验证依据

### 配方和食物效果

- [FoodRecipeRegistry L113](../gameplay/cookery/logic/com/dirges/kaleidoscope/cookery/cooking/FoodRecipeRegistry.java#L113) 在配方快照冻结时建立 [ExactRecipeIndex L10](../gameplay/cookery/logic/com/dirges/kaleidoscope/cookery/cooking/ExactRecipeIndex.java#L10)。先按器具、材料总数和与顺序无关的哈希定位候选，再验证真实材料、重复数量、液体和茶包特例。哈希冲突仍由完整匹配判断。同桶保持登记顺序，避免改变首个命中。见 [ExactFoodRecipeTest L31](../gameplay/cookery/tests/com/dirges/kaleidoscope/cookery/cooking/ExactFoodRecipeTest.java#L31)。
- [FlexRecipeIndex L19](../gameplay/cookery/logic/com/dirges/kaleidoscope/cookery/cooking/FlexRecipeIndex.java#L19) 在加载时展开等价食材，查询时直接遍历候选位集。只有合并多个不同集合时才创建独立副本，不写共享集合。保留原打分、并列选择和份数计算。[FlexRecipeIndexTest L35](../gameplay/cookery/tests/com/dirges/kaleidoscope/cookery/cooking/FlexRecipeIndexTest.java#L35) 用固定种子生成 90 条配方，做 2,400 组随机输入与全表计算的对照。
- [EffectClock L29](../content-runtime/src/main/java/com/dirges/kaleidoscope/runtime/effect/EffectClock.java#L29) 维护效果层数，复用等级未变的只读快照，仍逐刻更新持续时间。延迟创建 [EffectFrame L8](../content-runtime/src/main/java/com/dirges/kaleidoscope/runtime/effect/EffectFrame.java#L8) 的操作队列。已检查叠层恢复、弱层保留、容量边界、移除和清空，见 [EffectClockSnapshotTest L8](../content-runtime/src/test/java/com/dirges/kaleidoscope/runtime/effect/EffectClockSnapshotTest.java#L8)。
- [LivingEffects L80](../content-runtime/src/main/java/com/dirges/kaleidoscope/runtime/effect/LivingEffects.java#L80) 只恢复携带该模块效果数据的非玩家生物。搜索附近实体时在所属区域线程上校验区块和实体加载状态，见 [LivingEffects L341](../content-runtime/src/main/java/com/dirges/kaleidoscope/runtime/effect/LivingEffects.java#L341)。芥末只处理苦力怕，硫磺按水平 8 格、垂直 16 格查幻翼，最多涉及 4 个区块。暖意跳过空气的额外方块数据读取，在区块内首个热源处结束。见 [CookeryEffects L92](../content-runtime/src/main/java/com/dirges/kaleidoscope/runtime/effect/CookeryEffects.java#L92)、[CookeryEffects L243](../content-runtime/src/main/java/com/dirges/kaleidoscope/runtime/effect/CookeryEffects.java#L243)、[CookeryEffectsWarmthTest L13](../content-runtime/src/test/java/com/dirges/kaleidoscope/runtime/effect/CookeryEffectsWarmthTest.java#L13)、[LivingEffectsScanTest L17](../content-runtime/src/test/java/com/dirges/kaleidoscope/runtime/effect/LivingEffectsScanTest.java#L17)。

### 启动、设备和交互

- [LoadedEntityScanner L108](../content-runtime/src/main/java/com/dirges/kaleidoscope/runtime/util/LoadedEntityScanner.java#L108) 合并同一插件首轮扫描前提交的请求。按需选择世界，每个扫描批次每刻最多派发 32 个区块任务，最多 64 个未完成任务。慢区域会让后续任务等待，关闭或取消时清理待处理任务。只用区块信息的访问者不会触发实体读取。已加载区块列表仍需首次枚举一次。见 [LoadedEntityScannerTest L15](../content-runtime/src/test/java/com/dirges/kaleidoscope/runtime/util/LoadedEntityScannerTest.java#L15)、[LoadedEntityScannerTest L96](../content-runtime/src/test/java/com/dirges/kaleidoscope/runtime/util/LoadedEntityScannerTest.java#L96)。
- [KitchenDevice L463](../gameplay/cookery/logic/com/dirges/kaleidoscope/cookery/stations/KitchenDevice.java#L463) 先检查竹匾有没有待处理的茶叶，再读周围环境。[GrillController L140](../gameplay/grilling/logic/com/dirges/kaleidoscope/grilling/grill/GrillController.java#L140) 在火焰、占用等状态变化时更新环境记录，[AdvancedRackController L131](../gameplay/grilling/logic/com/dirges/kaleidoscope/grilling/rack/AdvancedRackController.java#L131) 在内容未改且资源未重载时跳过重新计算。烤制计时与自动化租约仍继续推进。
- [WornStringLights L61](../gameplay/tavern/logic/com/dirges/kaleidoscope/tavern/lighting/WornStringLights.java#L61) 优先用原生装备变化事件，保留旧环境的兼容检查。无人可见时停止展示更新，坐标、物品、姿势、亮度和隐藏状态都相同则跳过重复发布，见 [WornStringLights L143](../gameplay/tavern/logic/com/dirges/kaleidoscope/tavern/lighting/WornStringLights.java#L143)。
- [GrillingListener L44](../gameplay/grilling/logic/com/dirges/kaleidoscope/grilling/consumption/GrillingListener.java#L44) 与 [OilPotListener L49](../gameplay/grilling/logic/com/dirges/kaleidoscope/grilling/pantry/OilPotListener.java#L49) 先排除不相关的手持物和交互，延后复制物品。真正进入扩展回调或库存事务前仍保存快照和检查状态，避免用过时的物品提交结果。

### 油面、粒子和客户端

- [OilViewSync L124](../gameplay/grilling/logic/com/dirges/kaleidoscope/grilling/oil/OilViewSync.java#L124) 按世界、区块列和垂直分区记录变化。玩家首次就绪、增加含油区块列、时间回退或到达 120 刻复核点时检查索引。收到区块发送通知后补发相应内容。稳定期间只检查可见列，保留变化推送、空包清除、120 刻心跳和 64 KiB 软预算。预算用于限制分区数据发送，单包可能越界，清除包另计。
- [OilViewSyncTest L21](../gameplay/grilling/tests/com/dirges/kaleidoscope/grilling/oil/OilViewSyncTest.java#L21) 构造 1,000 个含油区块列，其中只有 1 列可见、该列有两个垂直分区。稳定的第二次同步只执行 **1 次** 可见性查询，发出 **0 个** 重复包。首次同步和周期复核仍需扫描列索引。测试另覆盖重入、负坐标、延迟卸载、清除和心跳。
- [OilCache L40](../client/effect-hud/src/main/java/net/kaleidoscope/client/OilCache.java#L40) 维护分区与列的关联，[OilRenderer L98](../client/effect-hud/src/main/java/net/kaleidoscope/client/OilRenderer.java#L98) 复用网格，在油面、相邻方块、区块或资源变化时失效。已测试边界邻居、过期、断开连接和各类液位，见 [OilCacheTest L9](../client/effect-hud/src/test/java/net/kaleidoscope/client/OilCacheTest.java#L9)。
- [DisplayTickSampling L20](../content-runtime/src/main/java/com/dirges/kaleidoscope/runtime/block/entity/render/DisplayTickSampling.java#L20) 在少量活跃列时直接遍历已有列，数量较多时按玩家附近范围查索引，供烤架、香炉和酒架使用。[NativeOilParticles L78](../gameplay/grilling/logic/com/dirges/kaleidoscope/grilling/oil/NativeOilParticles.java#L78) 同样限制搜索范围，跳过不在视野内或未发送的区块，见 [NativeOilParticlesTest L12](../gameplay/grilling/tests/com/dirges/kaleidoscope/grilling/oil/NativeOilParticlesTest.java#L12)。

### 兼容性

- [WorldDecorationHooks L84](../content-runtime/src/main/java/com/dirges/kaleidoscope/runtime/world/compat/WorldDecorationHooks.java#L84) 与 [NativePepperDecoration L10](../gameplay/grilling/logic/com/dirges/kaleidoscope/grilling/generation/NativePepperDecoration.java#L10) 共用生成入口。区分 CraftEngine 26.9、26.10 的版本专用生成器与 26.11 起的统一入口，让下界、末地、烧烤的生成回调复用同一套挂接逻辑。验证见 [PepperHookCompatibilityTest L16](../gameplay/grilling/tests/com/dirges/kaleidoscope/grilling/generation/PepperHookCompatibilityTest.java#L16)、[FeatureDecorationBridgeTest L37](../content-runtime/src/test/java/com/dirges/kaleidoscope/runtime/world/compat/FeatureDecorationBridgeTest.java#L37)。
- [FreezerNative L18](../gameplay/worldliquor/logic/com/dirges/kaleidoscope/worldliquor/freezer/FreezerNative.java#L18) 复用已有的形状兼容接口，处理旧版重载冰柜时的 AbstractMethodError。

## 构建与验证

| 检查项 | 结果与适用范围 |
| --- | --- |
| 离线 Gradle | test、build、moduleDistribution、releaseBundle 成功。JUnit 合计 326 项，失败、错误、跳过均为 0。Gradle 仍提示部分已弃用的特性不兼容 10 版。 |
| Python 工具测试 | 55 项通过。Windows 沙箱无法访问 Python 3.14 的私有临时目录，测试启动器改用工作区随机目录，未改断言。 |
| 模块分发包 | 校验 39 个 JAR、5,475 个类。四组静态链接检查分别针对 CE 26.9.1、26.10、26.11、26.12-SNAPSHOT，各 9,077 个引用，未解析均为 0。 |
| 七模块安装包 | ZIP 的 6,646 个条目通过 CRC 校验。成功解析 114 个紧凑配置 YML，其中炒锅 85、汤锅 32、条件 31 条，共 148 条精确配方。 |
| 运行环境 | 独立新世界，Minecraft 26.2 区域线程服务端 Mizuki，JDK 25。分别加载 CE 26.9.2 和 26.12-SNAPSHOT，检查七模块启动、新区块生成、内容重载和正常停止。两版实际使用的 8 个服务端 JAR 与安装包逐字节一致。其余 CE 版本未作完整实服验收。 |
| 隔离服探针 | 两版最终复测各通过烧烤 77 项、酒桶 41 项、龙头 120 项。两版按 ID 比较的 148 条配方注册字段一致，登记顺序有差异。26.12 重载后再次核对了配方计划。 |

**保留的失败和不确定性**

- 酒馆历史探针要求空瓶具有直立避雷针的碰撞形状。两版实服得到空碰撞。原断言未通过。用诊断副本记录差异后继续运行，沙发 28 组、挂画 24 组等后续检查通过。不能将酒馆整套探针计为通过。原项目的酒馆断言未放宽。
- 旧版环境曾出现一次酒桶取酒数量断言失败。最终复测通过，另做四轮均从附近 0 份增至 1 份，原因仍未确认。未据此修改取酒规则。
- 实服配方计划仍显示厨房与烧烤同批启用时联动缺失、多选材料被缩为一个 ID 等既有问题。详见[玩法差异](./UPSTREAM_GAMEPLAY_2026-12-21.md)。本轮只优化现有匹配行为。
- 未使用真实玩家存档、未部署到现有服务器，未做多人并发压测、长时间运行或客户端画面验收。建议上线前在副本上对比同等玩家量和场景下的区域 MSPT 分位数、分配速率、GC 暂停与网络流量，特别关注密集油面、换世界、穿戴串灯及配方热重载。

## 交付说明

安装包来自本次工作区生成的 Kaleidoscope-All-7-26.2.zip，含服务端 plugins 内容和可选 client-mods 客户端。升级时停服备份世界、插件和本服配置，将旧版同名模块及七个旧资源目录移出加载路径，再按包内实际层级整体替换，逐项合并自定义配置并重新生成资源包。勿把旧版拆分配方和本包紧凑配置叠放。资料包中的补丁只相对本轮开始时的工作区生成，当前工作区已应用这些改动。
