# v2.0版本重构施工中

当前分支已重做炒锅和汤锅。两口锅都支持精确菜谱、选菜投料、锅顶余量和容器盛装。测试环境为 Paper 26.3、Java 25、CraftEngine 26.10-SNAPSHOT。

## 构建和安装

1. 使用 Java 25 运行 `gradlew.bat shadowJar`。
2. 将 `build/libs/` 中的插件 JAR 安装到 Paper 的 `plugins/`。
3. 将 [锅具 CE 包](Kaleidoscope/kaleidoscopecookery) 放进 `plugins/CraftEngine/resources/`。使用与当前分支匹配的一份锅具定义。
4. 启动服务端，用 CraftEngine 生成和发送客户端资源包。

有测试权限时执行 `/kcwok` 领取炒锅、锅铲和食材。在岩浆块上放锅，倒油，再 Shift＋右键打开食谱。

用 `/ce item give <玩家名> kaleidoscopecookery:stockpot` 领取汤锅，放在点燃的营火上。Shift＋右键打开食谱。右键锅身开盖，倒入食谱要求的液体并加齐食材，再右键盖板合盖炖煮。开盖后用食谱标注的容器盛出成品。用镐瞄准锅身可拆锅。开盖会显示锅里的食材，合盖落稳后收起。炖熟后显示成熟汤底。

炒锅每铲会后撤蓄力，前甩时食材飞起，再随落回声归位。支架保持固定。

## 配置

- [工位与语言](src/main/resources/config.yml) 管共享冷却、语言和锅顶展示。
- [食材](src/main/resources/wok-ingredients.yml) 管每份食材需要的翻炒次数。
- [菜谱](src/main/resources/wok-recipes.yml) 管精确数量、成品和盛装容器。
- [炒锅菜单](src/main/resources/wok-menu.yml) 和[汤锅菜单](src/main/resources/stockpot-menu.yml) 可配置物品位置、翻页、文案和命令。
- [汤锅菜谱](src/main/resources/stockpot-recipes.yml) 管所需液体、炖煮时间、精确食材和盛装容器。
- [配置和 API 说明](docs/CONFIGURATION.zh-CN.md) 说明菜单变量、收藏接入和展示范围。

## 重构前后性能

同一台 i9-13900H 依次运行重构前 main 1627532 和本分支 stockpot.10。环境为 Paper 26.3 build 167、CraftEngine 26.10-SNAPSHOT、Java 25，两版使用各自的默认配方和对应资源包。两个协议客户端分别在锅旁和 36–38 格外，视距 5 区块，模拟距离 4 区块。[main 1627532](https://github.com/Nicoppara/KaleidoscopeCookery_Plugin/commit/1627532d4133389aeb10a2656b7492eb90f0b227)

### 炒锅

岩浆块加热，加入一份油、三份生猪肉和三份糖。各跑四锅，前两锅预热，后两锅排除首铲和出锅铲。旧版默认六铲后空手取出熟猪排，新版九铲后用碗盛出糖醋里脊。每铲比较投入数量相同的动画。

| 指标 | main | stockpot.10 |
| --- | ---: | ---: |
| 纳入统计的中间铲 | 8 | 14 |
| 每铲新增的延迟调度任务 | 8 | 0 |
| 每铲近处收到的动画关键帧 | 8 | 7 |
| 每铲近处收到的食材位置元数据 | 48 | 42 |
| 每铲远处收到的食材位置元数据 | 0 | 0 |
| 每铲动画启动时间中位数 | 335.10 µs | 65.65 µs |
| 每铲动画总耗时中位数 | 1167.70 µs | 480.25 µs |
| 每铲动画主线程分配量中位数 | 16,840 B | 12,576 B |
| 单锅每铲耗时中位数范围 | 1167.70–1352.90 µs | 472.30–606.50 µs |

耗时逐铲累加动画启动和推进在主线程的执行时间，到发包调用为止。旧版计入动画任务入队，新版计入同帧锅身变换与甩锅反馈包。表内食材位置元数据只统计食材实体。

### 汤锅

点燃营火，用一桶水和一份棕色蘑菇、一份红色蘑菇。各跑四锅，第一锅预热。旧版模糊匹配到用花盆盛装的瓦罐汤，新版精确匹配到用碗盛装的蘑菇煲。开盖窗口约四秒，统计两份食材的位移元数据。炖煮比较每锅合盖后前四组完整的 20 tick 主线程采样，包含该时段的热源检查、进度维护、声音和粒子触发。

| 指标 | main | stockpot.10 |
| --- | ---: | ---: |
| 每口空锅约 5 秒内的 tick 回调样本数中位数 | 100 | 0 |
| 开盖时近处每秒收到的食材位移元数据 | 10.03 | 2.00 |
| 开盖时远处每秒收到的食材位移元数据 | 0.00 | 0.00 |
| 合盖炖煮纳入统计的 20-tick 采样组 | 12 | 12 |
| 每 20 tick 合盖炖煮耗时中位数 | 648.10 µs | 142.95 µs |
| 每 20 tick 合盖炖煮主线程分配量中位数 | 1,440 B | 496 B |
| 单锅每 20 tick 耗时中位数范围 | 544.10–903.30 µs | 126.10–170.75 µs |

新版空锅休眠，开盖浮动按 20 tick 更新位移，复用客户端的插值。旧版每 4 tick 推进一次开盖浮动。新版还按需在锅实例上缓存炒锅食材旋转和汤锅盖板数据，供反复翻炒和开合复用。

两版的配方和展示不同，表中是这两组实际玩法场景的数据。测量覆盖插件主线程和客户端收到的指定元数据，Netty 编码、压缩字节、客户端渲染和全服 TPS 在测量范围之外。

原版玩法与素材来自 Kaleidoscope Cookery 团队。沿用[来源说明](src/main/resources/licenses/KaleidoscopeCookery-NOTICE.txt)、[代码许可](src/main/resources/licenses/KaleidoscopeCookery-LICENSE-CODE.txt)和[素材许可](src/main/resources/licenses/KaleidoscopeCookery-LICENSE-ASSETS.txt)。
