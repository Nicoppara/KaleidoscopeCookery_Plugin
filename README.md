# v2.0版本重构施工中

## 重构前后性能

同一台 i9-13900H、Paper 26.3 build 167、CraftEngine 26.10-SNAPSHOT 和 Java 25。对照 [重构前 main 1627532](https://github.com/Nicoppara/KaleidoscopeCookery_Plugin/commit/1627532d4133389aeb10a2656b7492eb90f0b227) 和 [chopping.7 2744569](https://github.com/Nicoppara/KaleidoscopeCookery_Plugin/commit/2744569)。

- 砧板两版都放入一份三文鱼并切两刀。新版这两刀都有切片抬起和回落。
- 炒锅两版都放三份生猪肉、三份糖并翻五铲，取两版出锅前的共同动作。新版每铲含锅身颠动、烟雾和落锅声。
- 汤锅两版都用营火、一桶水和两种蘑菇。取相同长度的开盖、合盖和炖煮窗口。

### 各阶段主线程耗时

| 场景 | 重构前 | chopping.7 |
| --- | ---: | ---: |
| 砧板放入三文鱼 | 0.355 ms | 0.233 ms |
| 砧板第一刀 | 0.509 ms | 0.337 ms |
| 砧板第二刀 | 0.416 ms | 0.367 ms |
| 砧板放料加两刀 | 1.264 ms | 0.964 ms |
| 炒锅右键与动画首帧 | 0.317 ms | 0.169 ms |
| 炒锅后续动画 | 0.334 ms | 0.439 ms |
| 炒锅单铲合计 | 0.652 ms | 0.605 ms |
| 炒锅连续五铲 | 4.022 ms | 3.149 ms |
| 汤锅合盖炖煮，每 20 tick | 0.360 ms | 0.247 ms |

各项为中位数。预热后每版统计 8 组砧板、8 组炒锅和 3 锅汤。炒锅两次运行交换两版的启动顺序，汇总两次有效样本。砧板计入切片动画推进。炒锅单铲取第二至第五铲，连续五铲包含第一铲。炒锅合计计入右键处理、首帧和后续动画，汤锅炖煮按每 20 tick 统计。

两次运行的五铲耗时中位数分别为 **4.121 ms → 5.758 ms** 和 **3.922 ms → 2.972 ms**，顺序均为重构前到 chopping.7。

### 发包量

| 场景 | 重构前 | chopping.7 |
| --- | ---: | ---: |
| 砧板放入三文鱼 | 313 B（6 包） | 129 B（5 包） |
| 砧板第一刀 | 312 B（4 包） | 434 B（12 包） |
| 砧板第二刀 | 312 B（4 包） | 402 B（9 包） |
| 砧板放料加两刀 | 937 B（14 包） | 965 B（26 包） |
| 炒锅中间一铲 | 2,239 B（66 包） | 2,453 B（68 包） |
| 炒锅连续五铲 | 11,195 B（330 包） | 12,265 B（340 包） |
| 汤锅开盖放置约 4 秒 | 2,056 B（98 包） | 290 B（20 包） |
| 汤锅盖上锅盖后约 1 秒 | 607 B（11 包） | 425 B（14 包） |
| 汤锅合盖炖煮约 4 秒 | 549 B（9 包） | 393 B（12 包） |

统计近处一位客户端收到的工位、食材展示和声画效果，字节数含游戏协议帧头和压缩。

此前的 main → wok.11 对照记录了炒锅动画启动 56.65 → 50.70 µs、每铲动画合计 342.55 → 295.70 µs。wok.10 → wok.11 另测得单次炒锅音效调用从 26.05 降到 16.15 µs。[此前主分支对照](https://github.com/Nicoppara/KaleidoscopeCookery_Plugin/blob/a9e359ba3bb5030fd5f66473e31fcc821d340f50/README.md) · [此前音效对照](https://github.com/Nicoppara/KaleidoscopeCookery_Plugin/blob/3090eb4a4d700f0f13a407b00e9ac8f560ea2ae7/README.md)

原版玩法与素材来自 Kaleidoscope Cookery 团队。沿用[来源说明](src/main/resources/licenses/KaleidoscopeCookery-NOTICE.txt)、[代码许可](src/main/resources/licenses/KaleidoscopeCookery-LICENSE-CODE.txt)和[素材许可](src/main/resources/licenses/KaleidoscopeCookery-LICENSE-ASSETS.txt)。
