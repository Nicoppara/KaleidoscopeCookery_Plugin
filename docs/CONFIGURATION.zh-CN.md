# 炒锅与汤锅配置

插件初次启动后在 `plugins/KaleidoscopeCookeryPlugin/` 生成默认配置。菜单默认中文。`config.yml` 的 `language` 可填 `zh_cn`、`en_us` 或 `auto`。炒锅交互和菜谱菜单提示由 `lang/zh_cn.yml` 和 `lang/en_us.yml` 提供。旧版 `messages.yml` 的中文自定义提示仍可读取，`lang/zh_cn.yml` 中显式配置的同名项优先。

## 食谱窗口

[炒锅菜单](../src/main/resources/wok-menu.yml) 和[汤锅菜单](../src/main/resources/stockpot-menu.yml) 使用五行九列。左侧二十格放菜谱，底部两端翻页。中间用棕色玻璃板分隔。右列顶部中间为成品，左侧为出锅容器，汤锅成品右侧为所需液体。顶部下方是九格食材，底行为取消选中、选定菜谱和帮助。标注为空手盛出的配方会显示灰色染料图标。

手持炒锅时，物品说明会提示 Shift + 右键打开已放置炒锅的食谱。手持油脂右键给锅加油。空手潜行右键已开盖且装有油的猪油瓷盆可以取油。初始油脂可由服主通过 CraftEngine 配发，或加入服务器自己的获取途径。

坐标从 `[0, 0]` 开始。用 `slot` 放一格，`slots` 按顺序指定多格，`from/to` 指定矩形。成品在矩形中间取一格。`carrier` 和 `liquid` 各用一格，可配置 `name`、`lore` 和可选的 `item` 覆盖图标。各区不能重叠。升级时如未指定容器位置，优先使用成品左侧的空格。若旧布局占用该格，则将容器名称附在成品说明里。

| 变量 | 含义 |
| --- | --- |
| `<page>`、`<pages>` | 当前页和总页数 |
| `<name>`、`<amount>`、`<stirs>`、`<recipe>` | 图标名称、份数、翻炒次数或范围、菜谱 ID |
| `<seconds>` | 汤锅菜谱的炖煮秒数 |
| `<favorite>`、`<favorite_count>` | 默认菜单中当前玩家的收藏星号和数量 |
| `<button:next:material>`、`<button:next:name>`、`<button:next:lore>` | 指定控制按钮的配置值 |

服主可在 `widgets` 定义固定物品、MiniMessage 的 `name/lore` 和点击命令。分界线的 `hide-tooltip: true` 隐藏完整悬浮提示。命令的 `as` 支持 `player`、`op`、`console`。`op` 使用控制台执行权限，把点击者设为原版执行实体。普通玩家的账户权限不会更改。

升级时保留已有的 `wok-menu.yml`。沿用旧版默认文件时，可以单独更新 `widgets.help.lore` 的油脂说明。需要恢复默认布局时，可使用 JAR 内的同名文件。

## 默认收藏和自建界面

默认菜单左键预览，右键收藏或取消收藏。收藏按添加顺序排在列表前面，名字前加星号，重连后保留。

`Bukkit.getServicesManager().load(CookeryCatalog.class)` 取得只读的食材、菜谱和成品目录。自建窗口可用菜谱 ID 自行实现收藏的交互、排序和存储。

## 可替换食材

`wok-recipes.yml` 支持原来的「物品 ID → 份数」映射，也可以给每个食材位配置 `amount` 和 `accepts`。

```yaml
ingredients:
  - {amount: 1, accepts: [minecraft:rabbit]}
  - {amount: 1, accepts: [minecraft:carrot, minecraft:potato]}
```

同一食材位的替换项合计须达到指定份数，同一物品 ID 在一道菜里只能出现在一个食材位。九味兔肉煲用八种固定食材和一份胡萝卜或土豆。放土豆需翻炒 10 次，放胡萝卜需 11 次。自由烹饪时先匹配固定配方，再按总份数查询有替换项的菜谱。同份数的可替换配方若能接受同一批食材，启动时会列出冲突的配方 ID。

自建 UI 可以用 `CookeryCatalog.Ingredient.acceptedItemIds()` 读取替换项。用途是显示可替换物品和共用份数。菜谱的 `stirs()` 与 `maxStirs()` 提供翻炒次数范围。

## 汤锅菜谱

`stockpot-recipes.yml` 与炒锅共用固定食材和可替换食材的写法，另填 `liquid` 和 `cook-ticks`。默认液体 ID 为 `minecraft:water_bucket` 或 `minecraft:lava_bucket`。同液体、同份数并可接受同一批食材的配方会在加载时报告冲突。选定菜谱后，液体类型和食材份数都满足才可炖煮。自由烹饪时，匹配不到精确菜谱会使用 `failed` 的成品。配方可设 `result.carrier: minecraft:air` 空手盛出。

汤锅合盖后在热源上炖煮。未熟开盖时暂停，食材和菜谱有改动会重新计时。改变液体也会重新计时。

## 锅顶提示

锅顶每排最多三个图标。数字在右下，使用原版 TextDisplay 的透视标记，可越过图标模型渲染。数字显示尚缺的份数，放齐时图标降到固定光照 7、数字显示灰色的 0。替换项在食谱和锅顶每秒轮播一次。放齐后，两处都定格在该食材位最后放入的物品，菜单中的对应名称变灰。取出材料未达份数时恢复轮播。

炒锅从第一铲开始收起提示。两铲之间不显示，取出或加入食材、换成另一份菜谱时重新显示，并重置这一锅的翻炒次数。汤锅合盖时收起提示，未熟时开盖恢复。自由烹饪没有菜谱提示。

选菜和清除菜谱用原版变换插值，`hints.fade-ticks` 调整持续时间。`hints.height` 从锅所在方块底部量起，默认为 `0.6` 格。提示贴近锅后沿，间距和大小也在 `hints` 配置。旧文件里 `pot.hints` 的值仍可读取，顶层 `hints` 的同名值优先。

`hints.visibility` 可选 `ce` 或 `ray`。默认 `ce` 通过 CraftEngine 剔除控制锅所在区块和周围一圈区块的预览。`ray` 模式在三格内瞄准锅时显示，移开后停留 1.5 秒，缩小后保留两秒用于回看。锅体和锅中真实烹饪内容继续跟随 CraftEngine 区块追踪，翻炒动画有自己的观众范围。

## 原版拴绳与石磨动物

`config.yml` 的 `vanilla-leash.override` 默认为 `false`。开启后，`blacklist` 禁止对指定生物使用玩家拴绳，`whitelist` 可放行具有原版拴绳能力、平时却拒绝被拴的生物。名单外的类型沿用原版逻辑，冲突时优先黑名单。白名单扩展的是玩家用拴绳右键生物的入口。

`millstone-animals` 单独控制虚拟拉磨动物。默认 `mode: mod` 参考森罗厨房 1.7.0 的绑定条件，按 Minecraft 26.3 对应生物的默认身高判定，达到 1 格的受支持生物可拉磨。白名单可放行小型生物，黑名单优先。`mode: whitelist` 仅允许白名单，`mode: blacklist` 放行黑名单外的受支持生物。由于插件使用虚拟生物，玩家、盔甲架、人体模型和多段实体末影龙不可选。模组的专属速度表只配置研磨参数。

`allow-lead` 控制拴绳右键石磨。石磨在磨心 6 格内选择玩家正在牵引且距离最近的生物，按它的类型套上虚拟动物。真实生物继续由玩家牵着，成功套磨时消耗手持的一根拴绳。`allow-spawn-egg` 控制原版刷怪蛋右键石磨。关闭两个玩家入口后，可以通过 API 采用其他上磨方式。改动配置后重启服务端。配置末尾的注释是目标版本的成年体对照表。`allow-babies` 控制白名单与黑名单模式的幼体资格，默认关闭。模组模式按幼体身高判断。成年体拉磨速度减半，幼体拉磨用原有速度。升级保留已配置的名单模式和条目。

### 第三方上磨 API

插件声明依赖 `KaleidoscopeCookeryPlugin`，在服务端主线程通过 Bukkit `ServicesManager` 取得服务。`furnitureEntity` 可传 CraftEngine 家具的存档实体或服务端碰撞实体。

```java
var millstone = Bukkit.getServicesManager().load(MillstoneAccess.class);
if (millstone != null && millstone.canPull(EntityType.SHEEP)) {
    var result = millstone.attach(furnitureEntity, EntityType.SHEEP);
    // ATTACHED 时再扣除自定义道具
}
```

接口位于 `net.kaleidoscope.cookery.api.MillstoneAccess`。用 `new MillstoneAccess.Worker(EntityType.SHEEP, true)` 可以指定幼体。默认牵引识别使用 Bukkit 年龄接口，刷怪蛋选择成年体。组合生物可通过 Bukkit `ServicesManager` 注册 `MillstoneMobResolver`，返回外观类型和年龄，或者在自定义入口直接传 `Worker`。解析器在上磨时调用一次，年龄写入存档。`attach` 使用配置的石磨名单，返回已绑定、不允许的类型、磨道受阻等状态。调用方负责自定义入口的权限、道具和费用。配置改为禁止已绑定的动物时，重新加载区块或重启后动物停工，可以用剪刀解绑。

## 石磨

物品 ID 为 `kaleidoscopecookery:new_millstone`。放入原料后，贴着磨杆顺着转动方向走可以手推。牵着生物靠近石磨，再拿拴绳右键，可套上同种虚拟动物。允许的原版刷怪蛋可选择对应外观，按石磨名单筛选。动物出现在磨杆当前的位置。空手右键动物可查看拉磨状态，手持剪刀右键动物或石磨可解除挽具，生存模式取回投入的道具。

磨盘有八个位置，每个位置最多放八份同种原料。起磨前，连续投入的同种同组件原料会合并。起磨后追加的原料排到当前批之后，按放入顺序研磨。潜行空手右键可收回磨盘上的剩余原料。磨完的成品从底座的槽口弹出。 如果服务器取消掉落物生成，成品会留在石磨内，空手右键可取到背包。剩余产物取完后才能拆除石磨。

用箱子右键装到驴或骡上，空手右键打开供料箱。关箱后箱子会在磨盘空闲时自动供料。脱下挽具时会取回箱子和剩余材料。

配方放在插件的 `millstone-recipes.yml`。`input` 和 `result` 使用完整物品 ID，`count` 是单份产量，`turns` 是每批所需圈数。原料入磨时锁定产物和圈数，进行中的一批可以跨重启恢复。
