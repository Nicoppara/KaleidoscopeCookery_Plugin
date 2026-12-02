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

有测试权限时执行 `/kcboard` 领取砧板、铁菜刀及当前食材。把砧板放在实心方块上，右键放一份食材，持铁菜刀右键切开。前两刀逐次切出切缝，第三刀清空砧板。完成前可空手取回。普通食材复用原贴图，南瓜保留立体外形。

## 配置

- [砧板食材](src/main/resources/chopping-ingredients.yml) 关联已有贴图。新增食材后重启插件并生成资源包，切片资产随 CraftEngine 工作流合入。
- [工位与语言](src/main/resources/config.yml) 管共享冷却、语言和锅顶展示。
- [食材](src/main/resources/wok-ingredients.yml) 管每份食材需要的翻炒次数。
- [菜谱](src/main/resources/wok-recipes.yml) 管精确数量、成品和盛装容器。
- [炒锅菜单](src/main/resources/wok-menu.yml) 和[汤锅菜单](src/main/resources/stockpot-menu.yml) 可配置物品位置、翻页、文案和命令。
- [汤锅菜谱](src/main/resources/stockpot-recipes.yml) 管所需液体、炖煮时间、精确食材和盛装容器。
- [配置和 API 说明](docs/CONFIGURATION.zh-CN.md) 说明菜单变量、收藏接入和展示范围。

## 重构前后性能

同一台 i9-13900H、Paper 26.3 build 167、CraftEngine 26.10-SNAPSHOT 和 Java 25。比较 [重构前 main 1627532](https://github.com/Nicoppara/KaleidoscopeCookery_Plugin/commit/1627532d4133389aeb10a2656b7492eb90f0b227) 与 v2.0 的 chopping.6（f47d0f8）。两版砧板都切三文鱼，炒锅都用三份生猪肉和三份糖，汤锅都用营火、一桶水和两种蘑菇。

### 各阶段主线程耗时

| 场景 | 重构前 | chopping.6 |
| --- | ---: | ---: |
| 砧板放入三文鱼 | 0.429 ms | 0.186 ms |
| 砧板第一刀 | 0.788 ms | 0.341 ms |
| 砧板第二刀 | 0.826 ms | 0.354 ms |
| 砧板最后一刀 | 1.310 ms | 0.151 ms |
| 砧板从放入到切完 | 4.901 ms | 1.143 ms |
| 炒锅启动一铲动画 | 0.088 ms | 0.091 ms |
| 炒锅后续动画 | 0.325 ms | 0.405 ms |
| 炒锅一铲动画合计 | 0.415 ms | 0.479 ms |
| 炒锅一整锅翻炒动画 | 2.656 ms | 4.436 ms |
| 汤锅合盖炖煮，每 20 tick | 0.501 ms | 0.141 ms |

各项为中位数。每版取 8 次砧板流程和 3 锅炒菜、3 锅汤的预热后样本。砧板耗时包含切片动效推进，炒锅单铲取每锅的中间铲，整锅计算所有铲的动画。汤锅取每锅合盖后四组连续 20 tick 的炖煮执行时间。

### 锅具和砧板的发包量

| 场景 | 重构前 | chopping.6 |
| --- | ---: | ---: |
| 砧板放入三文鱼 | 311 B（6 包） | 127 B（5 包） |
| 砧板第一刀 | 311 B（4 包） | 429 B（12 包） |
| 砧板第二刀 | 311 B（4 包） | 398 B（9 包） |
| 砧板最后一刀 | 150 B（6 包） | 150 B（6 包） |
| 砧板从放入到切完 | 1,705 B（28 包） | 1,104 B（32 包） |
| 炒锅中间一铲 | 2,191 B（66 包） | 2,404 B（68 包） |
| 炒锅一整锅翻炒 | 13,549 B（399 包） | 22,019 B（617 包） |
| 汤锅开盖放置约 4 秒 | 1,949 B（97 包） | 280 B（20 包） |
| 汤锅盖上锅盖后约 1 秒 | 593 B（11 包） | 415 B（14 包） |
| 汤锅合盖炖煮约 4 秒 | 614 B（10 包） | 393 B（12 包） |

统计近处玩家收到的工位、食材展示和对应声画效果，使用实际游戏协议帧的字节数，含包头与压缩。旧版砧板成品掉落的统计范围到生成帧为止。

旧版砧板五刀后产出两份生鱼片。新版前两刀切片、第三刀清空，本轮三文鱼配置的产物为空。旧版炒锅六铲、新版九铲，采用各自的配方和动效。汤锅各取相同长度的阶段窗口。

此前的 main → wok.11 对照记录了炒锅动画启动 56.65 → 50.70 µs、每铲动画合计 342.55 → 295.70 µs。wok.10 → wok.11 另测得单次炒锅音效调用从 26.05 降到 16.15 µs。[此前主分支对照](https://github.com/Nicoppara/KaleidoscopeCookery_Plugin/blob/a9e359ba3bb5030fd5f66473e31fcc821d340f50/README.md) · [此前音效对照](https://github.com/Nicoppara/KaleidoscopeCookery_Plugin/blob/3090eb4a4d700f0f13a407b00e9ac8f560ea2ae7/README.md)

原版玩法与素材来自 Kaleidoscope Cookery 团队。沿用[来源说明](src/main/resources/licenses/KaleidoscopeCookery-NOTICE.txt)、[代码许可](src/main/resources/licenses/KaleidoscopeCookery-LICENSE-CODE.txt)和[素材许可](src/main/resources/licenses/KaleidoscopeCookery-LICENSE-ASSETS.txt)。
