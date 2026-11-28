# v2.0版本重构施工中

当前分支从炒锅开始重做。炒锅支持精确菜谱、选菜投料、锅顶食材提示、自由翻炒和盛菜。测试环境为 Paper 26.3、Java 25、CraftEngine 26.10-SNAPSHOT。

## 构建和安装

1. 使用 Java 25 运行 `gradlew.bat shadowJar`。
2. 将 `build/libs/` 中的插件 JAR 安装到 Paper 的 `plugins/`。
3. 将 [炒锅 CE 包](Kaleidoscope/kaleidoscopecookery) 放进 `plugins/CraftEngine/resources/`。使用与当前分支匹配的一份炒锅定义。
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

## 重构前后炒锅性能

两版依次在同一台 i9-13900H 上运行，使用 Paper 26.3 build 167、CraftEngine 26.10-SNAPSHOT 和 Java 25。每锅用岩浆块加热并加入一份油、三份猪肉和三份糖。两名协议客户端分别在锅旁和约 38 格外，使用同一世界种子与视距。[重构前 `main`（`1627532`）](https://github.com/Nicoppara/KaleidoscopeCookery_Plugin/commit/1627532d4133389aeb10a2656b7492eb90f0b227) · [重构版 `v2.0` / `wok.11`（`3090eb4`）](https://github.com/Nicoppara/KaleidoscopeCookery_Plugin/commit/3090eb4a4d700f0f13a407b00e9ac8f560ea2ae7)

| 指标 | 重构前 `main` | `v2.0` / `wok.11` |
| --- | ---: | ---: |
| 实测锅数 | 8 | 6 |
| 默认设置下每锅翻炒次数 | 6 | 9 |
| 每铲动画新增的延迟调度任务 | 8 | 0 |
| 每铲锅旁客户端收到的动画关键帧 | 8 | 8 |
| 每铲锅旁客户端收到的食材位置元数据 | 48 个 | 48 个 |
| 每铲远处客户端收到的动画帧 | 0 | 0 |
| 纳入统计的中间铲 | 24 | 28 |
| 每铲动画启动耗时中位数 | 56.65 µs | 50.70 µs |
| 每铲动画合计耗时中位数 | 342.55 µs | 295.70 µs |
| 每铲动画主线程分配量中位数 | 16,840 B | 15,440 B |
| 每锅的中间铲动画耗时中位数范围 | 276.70–582.75 µs | 240.60–512.70 µs |

每版先用两锅预热，后续每锅排除首铲和出锅铲。动画耗时逐铲累加启动和后续推进在服务器主线程上的代码执行时间，统计范围到发包调用为止。音效、完整右键交互、Netty 编码、客户端渲染与全服 TPS 未纳入这张表。`main` 从该提交源码编译，使用 1.3.0 资源包与 CraftEngine 自带默认模板。表中数据取自两版测试 JAR 的动画采样点。

实测 `main` 采用模糊菜谱，把糖视为调味品，六铲后空手取出三份熟猪排。`v2.0` 按这组精确配方翻炒九铲，用碗盛出糖醋里脊。每铲数据比较的是相同六件食材的动画，整锅的玩法和工作量随配方改变。新版由已唤醒的 CE ticker 推进关键帧，并在空锅或等候下一铲时休眠。旧版在区块激活期间继续调用炒锅 ticker。

原版玩法与素材来自 Kaleidoscope Cookery 团队。沿用[来源说明](src/main/resources/licenses/KaleidoscopeCookery-NOTICE.txt)、[代码许可](src/main/resources/licenses/KaleidoscopeCookery-LICENSE-CODE.txt)和[素材许可](src/main/resources/licenses/KaleidoscopeCookery-LICENSE-ASSETS.txt)。
