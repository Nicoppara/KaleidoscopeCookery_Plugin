# 模块如何接入配方管理

模块通过 `ModuleContext.recipeMenus()` 注册分类。Lib 负责菜单导航、分页、权限检查和模块卸载清理。模块负责配方匹配、制作结果和数据保存。注册菜单不会自动向 CraftEngine 写入配方。

[烤箱示例模块](../KaleidoscopeLib-Bukkit/src/test/java/net/kaleidoscope/lib/bukkit/example/OvenModule.java) 展示了一条可以在面包和曲奇之间切换成品的配方。示例只在内存中保存，重启后回到默认成品。

## 选择接入方式

| 场景 | 接口 | 项目中的示例 |
| --- | --- | --- |
| 浏览配方列表 | `RecipeMenuService.Category` 与 `Entry` | 国味 |
| 用统一界面切换成品和恢复默认值 | `RecipeResultEditor` | 酒馆雪克杯、烟火烧烤架 |
| 自定义原料、步骤、配方新增或删除 | `Entry.edit` 回调或 `Category.direct` | 厨房 |

## 注册与更新

1. 在模块启用阶段声明浏览权限和编辑权限。分类 ID 必须以当前模块 ID 加冒号开头，如 `oven:recipes`。同一分类只注册一次。
2. 调用 `context.recipeMenus().register(category)`。分类自带标题、图标、权限和一个返回条目列表的函数。每次打开时从模块当前的配方快照生成条目，重载配方后无需重复注册。
3. 为每条配方提供稳定的 ID、图标和浏览回调。提供 `Preview` 时，列表会在右侧显示原料、容器和成品。没有编辑器的条目将 `edit` 设为 `null`。只读分类将编辑权限设为空字符串。
4. 玩家从 `/ksrecipes` 或 `/ksrecipes edit` 进入。模块快捷命令可以直接调用 `context.recipeMenus().open(player, categoryId, false)`。自定义编辑页面每次保存前都应复查 `context.recipeMenus().canEdit(player, categoryId)` 和配方版本。
5. 注册返回的 `AutoCloseable` 由模块上下文管理。提前关闭时该分类退出目录，已打开的分类视图也会关闭。

## 共用成品编辑器

每个模块创建一个 `RecipeResultEditor(context)`，可在多个分类中复用。调用 `open` 时传入玩家、分类 ID、配方 ID、当前成品 ID、允许的成品列表、物品解析函数、快照有效性检查和保存回调。切换选项仅改变预览。保存时回调收到选中的 ID，恢复默认时收到 `Optional.empty()`。

菜单和物品解析在玩家所属区域线程执行。保存回调在模块异步调度器上执行，避免在回调内操作 Bukkit 世界、物品或玩家。保存时再次核对版本与允许值，遇到过期快照抛出 `IllegalStateException`。持久化成功后再发布新快照，制作逻辑和菜单应读取同一份数据。

使用项目内 `AddonPlugin` 的模块可覆写 `recipeCategoryTitle()`、`recipeIconMaterial()` 和 `editableStations()`。后者默认返回空集，允许编辑的工作站必须显式声明。现有实现只允许单件产出且工作站、容器和剩余物一致的成品互换。覆盖记录保存在模块目录的 `recipe-results.properties`，原始 CE 配方保持不变。
