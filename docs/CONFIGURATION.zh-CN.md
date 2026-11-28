# 炒锅配置与扩展

插件初次启动后在 `plugins/KaleidoscopeCookeryPlugin/` 生成默认配置。菜单默认中文。`config.yml` 的 `language` 可填 `zh_cn`、`en_us` 或 `auto`。菜谱菜单提示由 `lang/zh_cn.yml` 和 `lang/en_us.yml` 提供。

## 食谱窗口

[完整默认配置](../src/main/resources/wok-menu.yml) 包含五行九列的实际布局。左侧二十格放菜谱，底部两端翻页。中间一列棕色玻璃板分开左右。右侧顶部是成品，下面是九格食材，底行是取消选中、选定菜谱和帮助。

坐标从 `[0, 0]` 开始。用 `slot` 放一格，`slots` 按顺序指定多格，`from/to` 指定矩形。成品在矩形中间取一格。各个区域不能重叠。

| 变量 | 含义 |
| --- | --- |
| `<page>`、`<pages>` | 当前页和总页数 |
| `<name>`、`<amount>`、`<stirs>`、`<recipe>` | 图标名称、份数、翻炒次数和菜谱 ID |
| `<favorite>`、`<favorite_count>` | 外部收藏列表提供的星号和数量 |
| `<button:next:material>`、`<button:next:name>`、`<button:next:lore>` | 指定控制按钮的配置值 |

服主可在 `widgets` 定义固定物品、MiniMessage 的 `name/lore` 和点击命令。命令的 `as` 支持 `player`、`op`、`console`。`op` 使用控制台执行权限，把点击者设为原版执行实体。普通玩家的账户权限不会更改。

升级到新版时，已有 `wok-menu.yml` 会保留自定义设置。想用新版默认分界线和布局，可用 JAR 内的同名文件替换旧版默认文件。

## 目录与收藏 API

`Bukkit.getServicesManager().load(CookeryCatalog.class)` 取得只读的食材、菜谱和成品目录。可以围绕这些数据自行实现窗口。

收藏由扩展插件管理。注册 `WokRecipeFavorites` 服务后，默认窗口每次打开读取一次当前玩家的有序收藏 ID。已知 ID 按扩展返回的顺序排在前面，名字前加星号。默认菜单只提供菜谱预览和选择。扩展可自行实现收藏的点击、存储与取消。

```java
getServer().getServicesManager().register(
        WokRecipeFavorites.class,
        player -> List.of("sweet_and_sour_pork"),
        this,
        ServicePriority.Normal
);
```

## 锅顶提示

图标和数字是虚拟 ItemDisplay 与 TextDisplay。数字用字体，放在图标右下。数量始终显示菜谱所需份数，放齐时两者变暗。选菜和清除菜谱用原版变换插值，`pot.hints.fade-ticks` 调整持续时间。图标高度、间距、大小和数字大小都在工位配置的 `pot.hints`。

提示只在锅所在区块和周围一圈区块中显示。范围内同区块移动不会重发，进入边界补发一次当前状态，离开移除一次。锅体和锅中真实烹饪内容继续跟随 CraftEngine 区块追踪，翻炒动画有自己的观众范围。
