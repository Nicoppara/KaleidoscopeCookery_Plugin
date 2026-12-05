# 森罗厨房玩法对照与更新规划

2026 年 12 月 6 日，对照插件 1.3.0 的 Java 行为、配方和发给服主的完整 CraftEngine 内容包。模组 1.7.0 于 11 月 24 日正式发布。12 月 5 日的主分支快照还有单独的玩法变更。下表的插件列以更新前的 1.3.0 为准。[模组 1.7.0 更新日志](https://modrinth.com/mod/kaleidoscope-cookery/version/Jtm73Mqn) · [模组主分支快照](https://github.com/KaleidoscopeMods/KaleidoscopeCookery/tree/a86030b374aae3cece9496204c3e1b6273285ccf) · [插件及完整内容包 1.3.0](https://github.com/Nicoppara/KaleidoscopeCookery_Plugin/releases/tag/1.3.0)

| 玩家能做什么 | 模组来源 | 插件 1.3.0 的实际情况 |
| --- | --- | --- |
| 串五种果串，用水和糖熬糖浆，同一锅蘸取不同口味，吃完收回木棍 | 1.7.0 | 高汤锅、水、糖、猪儿虫都可用。五种生串、五种裹糖串和蘸糖交互均缺失。 |
| 手持裹糖串吸引指定生物，潜行时把多根果串竖插或侧挂 | 1.7.0 | 没有对应的引诱行为或果串摆件。现有挂肉串是独立物品。 |
| 用厨架叠存 256 个同类物品，拼接相邻厨架，用红石或食谱取料 | 1.7.0，12 月快照修复多架出料 | 已有的 `kitchenware_racks` 是挂厨具的架子。内容包没有储物厨架 `kitchen_shelf`，也没有跨架拣料。 |
| 放下即燃的炉灶，蒸熟后蒸汽加倍，指向蒸笼看内容 | 1.7.0 | 炉灶包默认熄火。蒸笼有分槽、叠放、成品粒子和模型，熟成粒子与普通粒子数量相同。缺少模组的悬停预览。 |
| 用标签扩展可以取油、放油的厨具 | 1.7.0 | 内容包已有厨具标签，锅铲转移油的代码仍按指定物品和旧版沾油锅铲识别。 |
| 用发射器、漏斗操作锅具或果篮 | 12 月快照 | 炒锅与高汤锅已有手工操作，果篮已有收纳、放置和猫互动。缺少上游的炒锅、高汤锅定向投料与取出、果篮自动打包流程。沙威玛烤架已有红石旋转。 |
| 好手艺产出更多份，保持每份料理自身的食物属性 | 11 月 30 日快照 | 插件已根据配比算份数和品质，但品质还会改变营养和效果。上游改为最高三倍产量。涉及现有服经济与自定义配方。 |
| 饭袋依序用食物和普通药水，吃饱后停止，饱食时只喝一瓶 | 12 月快照 | 已有饭袋动画、收纳和进食中断恢复。现版仅允许熟牛肉，每次吃一份，未实现混装与药水返瓶。 |
| 将灯笼串固定在两端，沿绳悬挂灯笼 | 12 月 5 日快照 | 内容包没有绳结、两点连接和对应的渲染与拆除。 |

炒锅、高汤锅、石磨、砧板、蒸笼、沙威玛烤架和茶壶的手工加工，以及食谱、配方编辑、农作物和摆盘都已有实现。普通菜品可以通过 `carrier` 和 `dish_carrier` 返还餐具。法语资源已随完整包发布。Forge 的模组物品传输接口和客户端悬浮窗需要分别按 Paper 的库存事件和原版客户端可见的反馈设计。较早版本的欠项还有胀气飞行和对应四项成就。[插件玩法](../README.zh-CN.md) · [成就现状](ADVANCEMENTS.zh-CN.md)

较早版本还留下三组独立玩法。模组会在五种村庄生成厨房，并给厨师村民配置从新手到大师的交易。插件当前没有对应结构或职业注册。模组菜刀的“快刀手”和镰刀的“清扫”有专门的附魔，插件只有普通切配与范围收割行为。料理效果中的饱腹代偿、弹射闪避等也没有专用触发器，原版药水效果只覆盖部分菜品反馈。[村庄厨房结构](https://github.com/KaleidoscopeMods/KaleidoscopeCookery/tree/a86030b374aae3cece9496204c3e1b6273285ccf/src/main/resources/data/kaleidoscope_cookery/structures/village/houses) · [厨师交易](https://github.com/KaleidoscopeMods/KaleidoscopeCookery/blob/a86030b374aae3cece9496204c3e1b6273285ccf/src/main/java/com/github/ysbbbbbb/kaleidoscopecookery/event/ModTradesEvent.java) · [附魔](https://github.com/KaleidoscopeMods/KaleidoscopeCookery/blob/a86030b374aae3cece9496204c3e1b6273285ccf/src/main/java/com/github/ysbbbbbb/kaleidoscopecookery/init/ModEnchantments.java) · [料理效果](https://github.com/KaleidoscopeMods/KaleidoscopeCookery/blob/a86030b374aae3cece9496204c3e1b6273285ccf/src/main/java/com/github/ysbbbbbb/kaleidoscopecookery/init/ModEffects.java)

## 1.4.0 果串玩法

1. 在工作台同一列从上往下放两份苹果、甜浆果、发光浆果或紫颂果，最下方放一根木棍。猪儿虫串用一只猪儿虫和下方的一根木棍。
2. 在热源上的高汤锅加一桶水，放入 1 至 9 份糖后盖盖。默认加热 300 tick，每份糖可以蘸一串。锅内混入其他食材时会按其他汤品的规则匹配。
3. 用空手揭盖，再手持生串右键。每次消耗一串和一份糖浆，不同口味可以共用一锅。食用生串或裹糖串后，玩家脚边会掉落一根木棍。
4. 蜜蜂跟随裹糖苹果串与裹糖发光浆果串，狐狸跟随裹糖甜浆果串，鸡跟随裹糖猪儿虫串，末影人跟随裹糖紫颂果串。主副手均可引诱。吃裹糖发光浆果串有 20 秒夜视，吃未裹糖的猪儿虫串有 15 秒反胃。

自定义包可在 `stock_flex_foods` 设置 `allow_extra_ingredients: false`，让配方拒绝理想配比之外的食材种类。等效食物、调味品仍按该配方的开关处理。糖浆将这两项关闭，因此只接受糖。炉灶行为可设 `lit_on_placement: false` 以延续新炉灶需要手动点火的玩法。该设置只在玩家放置炉灶时读取。

在 Paper 1.21.11 上分别加载 CraftEngine 26.9 和 26.11，用生存玩家验证五种工作台合成、七份糖浆混蘸、拿错容器、取消出锅、重载后继续蘸糖、夜视和食用返棍。另实测用碗盛普通米饭，以及五种裹糖串对四类生物的引诱。Paper 26.3 搭配 CE 26.11 验证了十种物品、糖浆份数、蒸笼下落和压缩包模板读取。[果串内容配置](../Kaleidoscope/kaleidoscopecookery/configuration/fruit_skewers.yml) · [上游引诱目标](https://github.com/KaleidoscopeMods/KaleidoscopeCookery/blob/a86030b374aae3cece9496204c3e1b6273285ccf/src/main/java/com/github/ysbbbbbb/kaleidoscopecookery/event/EntityJoinWorldEvent.java)

## 更新顺序与验收

| 阶段 | 交付给玩家的内容 | 发布前验收 |
| --- | --- | --- |
| 第一阶段，果串厨房 | 五种合成、按糖数分份的糖浆、逐串蘸糖、进食和返棍、手持裹糖串引诱生物。新放炉灶默认点燃，蒸笼熟成提示加倍。 | 用生存玩家实际合成、混蘸并吃掉果串。碗和错误物品不消耗糖浆，普通汤沿用原容器。重载前后剩余份数一致。 |
| 第二阶段，储物与展示 | 256 容量厨架、单架存取、相邻连接和潜行隔离，再接入食谱跨架取料。补上果串多件摆放、击退与命中特效、蒸笼内容预览。 | 满架、缺料、多架同料、跨区块和重启时核对物品总数。摆件能从地面和墙面逐串回收。 |
| 第三阶段，红石厨房 | 红石驱动厨架与果篮，依次接入炒锅和高汤锅的自动操作，再开放油料工具标签。 | 给定输入后逐拍记录原料、容器、成品和机器槽位。满箱、熄火、关服重开后数量守恒。 |
| 第四阶段，快照规则 | 可配置的品质产量与旧服迁移、饭袋混装与按序进食、双端灯笼串。 | 对照已有配方和存档验证份数。满饱食度连续两次使用应每次只少一瓶。拆除任一灯笼端点后不遗留显示实体。 |
| 后续，旧版本缺项 | 厨师交易与村庄厨房、专用刀镰附魔、料理状态效果及关联成就分开交付。 | 村庄生成只影响新区域；用旧村民和自定义交易表做升级验证。效果按触发、叠加、消退、重登逐项验收。 |

第一阶段使用现有高汤锅的受热、锅盖、批次持久化及可取消出锅事件。跨架库存和红石还需要验证区块所有权与输入输出的一致性。[上游糖浆配方](https://github.com/KaleidoscopeMods/KaleidoscopeCookery/blob/4ea0dea201001d7afb2741a92d3f057a3383cd0f/src/generated/resources/data/kaleidoscope_cookery/recipes/stockpot/sugar_syrup_apple_3.json) · [上游厨架](https://github.com/KaleidoscopeMods/KaleidoscopeCookery/blob/a86030b374aae3cece9496204c3e1b6273285ccf/src/main/java/com/github/ysbbbbbb/kaleidoscopecookery/blockentity/kitchen/KitchenShelfBlockEntity.java) · [正式版之后的变更](https://github.com/KaleidoscopeMods/KaleidoscopeCookery/compare/4ea0dea201001d7afb2741a92d3f057a3383cd0f...a86030b374aae3cece9496204c3e1b6273285ccf)
