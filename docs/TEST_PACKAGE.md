# 模块测试包安装

目标范围：Paper/Folia Minecraft 1.21.2–26.3，七个玩法模块使用 CE 26.9–26.12。1.21.x 运行 Java 21，26.x 运行 Java 25。九套 NMS 玩法桥和八套 CE 基础桥已包含在 Lib。尚未完成逐版本实服玩法验收。

1. 停服并备份旧模块设置和 `plugins/CraftEngine/resources/`。移走旧厨房、烧烤、酒馆三个独立插件 JAR。
2. 将 ZIP 的 `plugins/` 复制到服务端根目录。唯一 Bukkit 入口是 `plugins/KaleidoscopeLib-<version>.jar`，七个模块 JAR 在 `plugins/KaleidoscopeLib/modules/`。
3. 酒馆和烟火使用 content-packs 下的完整目录，放入 plugins/CraftEngine/resources。已有厨房包请按 content-pack-patches/kaleidoscopecookery/MIGRATION_OLD_PLUGIN.md 使用 tools/migrate_cookery_pack.py 生成独立副本，避免直接覆盖旧配置。
4. 启动后检查 `/kaleidoscope modules`、`/kaleidoscope status`、`/ksc status`、`/ksg status`、`/kst status`。配方入口为 `/ksrecipes`、`/ksg recipes`、`/kst recipes`。
5. Minecraft 26.2 玩家可将 `client-mods/` 里的 HUD 模组和同版本 Fabric API 放进客户端的 `mods/`。酒馆和烟火的特殊效果会显示在原版 HUD 和背包的药水效果列表里。资源包提供图标和译名。未安装 HUD 模组的玩家继续通过 BossBar 查看效果。

配套模组从 1.1.0 起在客户端逐 tick 倒计时。服务端每 100 tick 校准一次，续时、扣时、等级变化和移除会立即同步。微醺时，模组按原版酒馆的三段波形让镜头左右侧倾。未安装模组时，服务端通过原版旋转包让视角左右摇晃，并伴随轻微的上下起伏。原版协议不支持镜头侧倾。升级时请移走旧版客户端模组。

在 `plugins/KaleidoscopeLib/modules/tavern/config.yml` 中设置 `tipsy-sway-strength: 1.0`，保存后执行 `/kst reload`。允许 0 至 5 倍，0 仅关闭摇晃，1 为原模组强度。设置会同步给配套模组 1.2.0 及以上版本，也控制无模组时的左右和上下摇晃。1.1.0 客户端仍使用原模组强度。

Lib 和模块不会自动解压、下载或补齐 CE 包。缺包会报需要复制的完整路径，复制后重启。烧烤的三个厨房兼容 YAML 已放在发布包的 `configuration/compat/`。

家具更新需要同时替换烧烤、酒馆模块 JAR 和对应 CE 配置。停服后手动运行 `python tools/install_furniture_update.py --server "服务器目录"`，会备份并复制 33 个文件（2 个模块、11 个配置、20 个模型），不修改 CE 状态缓存。沙发、高脚凳、香薰、花卉展板改用潜影盒硬碰撞；旧定义 `legacy_decorations.yml` 必须一起保留，用于尚未加载区块的迁移。烧烤架改用炒锅相同的 3/16 碰撞，酒馆发酵桶修正开盖转轴、侧面 UV 和整桶坐标，并补上不透明的内壁与桶底。16 色高脚凳椅身修正分片原点、侧面 UV 和乘坐转向，椅座对齐固定底座。油缸、榨油机以及含水压榨桶改用不遮地面的客户端载体，服务端保留碰撞。藤架使用对应连接形状的栅栏或横向避雷针，葡萄果实和野生垂藤使用苍白垂须载体（1.21.4 前回退洞穴藤蔓），保留原葡萄模型及玩法。资源包生成后客户端需要重新加载才能看到新模型。

这轮优化了茶杯垫、三种吊灯、龙头和烧烤炉的朝向外观。如果旧服绊线槽已满，在解压目录运行 `python tools/install_directional_pack_update.py "服务器目录" --apply`，手动完成 6 个配置文件的复制及旧外观缓存的定向迁移。必须先停服；工具会备份，只调整对应外观条目，不修改服务端方块 ID 或其他作物的外观。新服没有旧缓存时直接复制即可。游戏内还需要检查模型、放置、旋转及交互。

写 Lib 之前已正常运行的包可以沿用，物品 ID、namespace 和已保存物品保持原值。若从旧工程的原始 `pack/` 安装烧烤，再将 `compat/` 下三个 YAML 手动复制到该包的 `configuration/compat/`；旧服务器已有这些文件则无需重复。自定义包对照新包合并，避免覆盖自定义改动。

旧 MC 不认识的组件字段由兼容处理器转换，仅处理本模块已经存在的 YAML，原文件留下 `.pre-portable-components-*.bak` 备份；不会补发素材、配方或配置。升级 MC 时恢复原组件。模块自身设置、消息位于 `plugins/KaleidoscopeLib/modules/<模块ID>/`，可从旧独立插件目录导入缺失设置。

AntiGriefLib 和 UltimateAdvancementAPI 由 Lib 接入。三个模块的成就统一使用 UAA，未安装时成就不可用，不回退到原版数据包成就。26.2/26.3 使用包含对应 NMS 适配器的 Folia 版 UAA。标签通过 Lib 的逐版本 NMS 桥注册，模块不写入或重载世界数据包。FluidCore 未接入。

新增模块可用 `/kaleidoscope load 文件.jar` 加载；目前不支持运行中替换或卸载原生玩法模块。原生或 CE 注册后失败要求重启。包内 `VALIDATION.md` 和 `COMPATIBILITY_PROGRESS.md` 区分自动化验证与待实服验收项目。
