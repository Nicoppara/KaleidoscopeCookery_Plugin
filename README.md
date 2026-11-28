# v2.0版本重构施工中

当前分支从炒锅开始重做。炒锅支持精确菜谱、选菜投料、锅顶食材提示、自由翻炒和盛菜。测试环境为 Paper 26.3、Java 25、CraftEngine 26.10-SNAPSHOT。

## 构建和安装

1. 使用 Java 25 运行 `gradlew.bat shadowJar`。
2. 将 `build/libs/` 中的插件 JAR 安装到 Paper 的 `plugins/`。
3. 将 [炒锅 CE 包](Kaleidoscope/kaleidoscopecookery) 放进 `plugins/CraftEngine/resources/`。使用与当前分支匹配的一份炒锅定义。
4. 启动服务端，用 CraftEngine 生成和发送客户端资源包。

有测试权限时执行 `/kcwok` 领取炒锅、锅铲和食材。在岩浆块上放锅，倒油，再 Shift＋右键打开食谱。

## 配置

- [工位与语言](src/main/resources/config.yml) 管共享冷却、语言和锅顶展示。
- [食材](src/main/resources/wok-ingredients.yml) 管每份食材需要的翻炒次数。
- [菜谱](src/main/resources/wok-recipes.yml) 管精确数量、成品和盛装容器。
- [默认食谱菜单](src/main/resources/wok-menu.yml) 包含位置、分界线、翻页、文案和命令示例。
- [配置和 API 说明](docs/CONFIGURATION.zh-CN.md) 说明菜单变量、收藏接入和展示范围。

## 炒锅性能对照

旧版为 [wok.10](https://github.com/Nicoppara/KaleidoscopeCookery_Plugin/commit/5f36fda)，新版为 `wok.11`。两版依次在同一台 i9-13900H 本地服运行，使用 Paper 26.3 build 167、CraftEngine 26.10-SNAPSHOT 和 Java 25。用九份食材烹调土豆版兔肉煲，每版实炒 40 铲。首批 10 铲用于预热，其余 30 铲用于统计。两名协议客户端分别位于锅旁和约 38 格外。

| 每铲统计 | wok.10 | wok.11 |
| --- | ---: | ---: |
| 翻炒动画新增的 Bukkit 调度任务 | 8 | 0 |
| 锅旁客户端收到的动画关键帧 | 8 | 8 |
| 九份食材的位置元数据 | 72 个 | 72 个 |
| 远处客户端收到的动画帧 | 0 | 0 |
| 动画启动耗时中位数 | 100.25 µs | 65.80 µs |
| 动画合计耗时中位数 | 496.50 µs | 403.40 µs |
| 音效耗时中位数 | 26.05 µs | 16.15 µs |
| 动画与音效合计耗时中位数 | 529.35 µs | 419.30 µs |
| 动画主线程分配量中位数 | 23,704 B | 22,688 B |
| 音效主线程分配量中位数 | 432 B | 96 B |

发包数量按未出锅的翻炒统计，出锅时另有成品展示更新。动画合计包含第一帧、旧版的任务入队和后续动画代码。逐铲累加主线程代码区段，再取中位数。三批动画耗时中位数的单位为 µs，旧版为 585.85、508.50、305.95，新版为 540.95、422.95、252.60。测量范围到主线程发包调用为止。Netty 编码、客户端渲染和全服 TPS 另计。

新版由炒锅的 CE ticker 推进后续关键帧，并复用预解析的 NMS 音效。双客户端确认音效 ID、方块类别、坐标、音量和音高一致，两处测试点的接收结果一致。两版本均完成四锅并正常用碗盛出。

原版玩法与素材来自 Kaleidoscope Cookery 团队。沿用[来源说明](src/main/resources/licenses/KaleidoscopeCookery-NOTICE.txt)、[代码许可](src/main/resources/licenses/KaleidoscopeCookery-LICENSE-CODE.txt)和[素材许可](src/main/resources/licenses/KaleidoscopeCookery-LICENSE-ASSETS.txt)。
