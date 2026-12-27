# 上游玩法同步复核（2026-12-23）

本次复核使用工作区保存的上游快照，并对 GitHub 远端 HEAD 做了提交检查。Cookery、Tavern、ChineseFood、WorldLiquor 在 12 月 23 日有新提交，主要是新事件 API、客户端模型/手册、CraftEngine 兼容和版本元数据。它们没有新增需要迁移到当前 Bukkit/Folia 运行时的配方或核心工作站规则。

## 已纳入本地玩法

- 厨房配方、砧板、快刀、炒锅、汤锅、竹匾、蒸笼、石磨、腌制和品质逻辑已对齐。
- 酒馆酒桶、龙头、雪克杯、压榨、酒柜、家具、酒瓶、年份和品质逻辑已对齐。
- 国味冰箱、碗架、玩偶、孔明灯、八仙桌、长凳、稻草床、鱼桶和节日内容已接入。
- 下界和末地配方、装备、虚空战斗、龙牙刀、考古和回响逻辑已接入。
- 烧烤保留了烤串顺序、调味、油锅、刀具击杀和本地烤架自动化接口。

## 上游新提交的处理结论

- Cookery 新增的 Forge `ChoppingBoardCutEvent`、`PotShovelHitEvent` 以及 Patchouli 手册属于 Forge/客户端 API。本项目没有伪造 Forge 事件，实际 Bukkit/Folia 交互仍由对应工作站控制器处理。
- Tavern 新提交强化了雪克杯、家具和 NPC 饮用保护。本地已有批次保留、空瓶碰撞、家具兼容和掉落保护实现，因此没有重复引入 Fabric/CE 专有类。
- ChineseFood 和 WorldLiquor 新提交主要更新 Fabric API、前置版本与许可证元数据，未发现新的 26.2 配方或核心玩法规则。
- Nether、End、Grilling 当前复核提交与已记录快照一致。

## 仍保留的差异

- 村庄厨师职业、厨房建筑结构池、村庄藏箱和厨师礼物没有安全等价的 Bukkit/Folia 事件接口，未伪造迁移。
- 本项目未接入 Create（机械动力）、KubeJS 或女仆模组。安装这些模组也不会自动开启联动。烧烤语言文件保留了女仆相关文本。
- 熔岩游泳的客户端移动和视野效果没有真人客户端观察。
- 末地龙牙刀完成服务端伤害对照，未做真实多人对打。

## 旧版 Nicoppara 厨房插件迁移

- 独立插件 JAR 不能与厨房模块同时加载。模块会检测 `KaleidoscopeCookeryPlugin` 并拒绝重复注册。
- `ModulePlugin.importLegacyData()` 已验证会把旧插件数据目录中缺失的文件复制到 `plugins/KaleidoscopeLib/modules/cookery/`，不会覆盖已有文件。隔离服验证了旧 `config.yml`、嵌套文件和已有新文件保留。
- `tools/migrate_cookery_pack.py` 只处理完整的 CraftEngine 厨房内容包，不处理世界存档、方块实体 NBT、数据库或自定义物品 NBT。GitHub 仓库里的四个增补文件不能作为完整旧包。
- 对保存的完整旧包直接试跑时发现模型和家具定义存在冲突，脚本会安全停止并保持源包不变。需要先备份，再按报错逐项确认旧家具/模型是否保留，不能直接覆盖正式资源目录。
