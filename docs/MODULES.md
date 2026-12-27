# 开发模块

## 重载模块配置

管理员使用 `/kaleidoscope reload` 或 `/kaleidoscope reload all` 重载所有已加载模块。
使用 `/kaleidoscope reload tavern` 可以只重载酒馆。按 Tab 查看已加载的模块 ID。
权限为 `kaleidoscope.admin`，默认授予 OP。

命令读取各模块的 `config.yml`（如有）和 `effects.yml`。效果触发概率和等级在下次施加时采用新值。
重载失败的模块会单独列出，其他模块继续处理。CE 资源、配方与食用时长仍通过 `/ce reload all` 更新。
更新模块 JAR 需要重启服务端。

## 项目结构

```text
KaleidoscopeLib-Bukkit/
  src/             Bukkit 插件、命令、模块上下文、CraftEngine 桥
  api/             公共接口；不依赖 CraftEngine 和 NMS
  core/            元数据、依赖排序、加载事务
  nms/v26_2/       伤害类型和客户端同步实现
examples/
  hello/           普通模块
  damage/          原生注册样例
```

模块 `compileOnly` 依赖公共 API 和对应 Paper API，不打包 Lib API，不继承 JavaPlugin，不包含 `plugin.yml`。一个 JAR 中只有一个 `KaleidoscopeModule` 提供者，使用 public 无参数构造器。

有 CE 编译依赖的玩法可使用 `context.owner()` 获取 Lib 的实际 Bukkit 身份，`context.resource()` 读取自己的 JAR 资源。监听器和普通任务仍通过 context 注册，避免用宿主身份绕开模块生命周期。

JAR 根目录 `kaleidoscope-module.properties`：

```properties
id=my_module
version=1.0.0
api=1
java=21
minecraft.min=1.21.2
minecraft.max=26.4.1
depends=cookery
capabilities=
```

`id` 由 1–64 个小写字母、数字、下划线或短横线组成，开头为字母或数字。依赖和能力用逗号分隔。`depends` 是必需模块的 ID，不含版本范围。基础模块和示例不必依赖厨房；烧烤、酒馆声明 `depends=cookery`。`api` 首版只能为 `1`。可用 `namespace` 保留旧原生资源命名空间，默认等于模块 ID。

元数据在实例化前检查。最大版本 `26.4.1` 明确包含 26.4 和 26.4.1。需要伤害注册的模块声明 `damage_types,client_registry_sync`，运行时由对应原生桥决定能力；公共模块使用 Java 21 字节码，26.x 原生实现隔离在 Java 25 适配器内。示例模块可按实际需求声明更窄范围。

`META-INF/services/net.kaleidoscope.lib.api.KaleidoscopeModule`：

```text
your.package.MyModule
```

## 生命周期

```java
public final class MyModule implements KaleidoscopeModule {
    public void declare(ModuleRegistrar registrar) {
        // 只声明数据；不得访问或修改世界、注册事件、启动线程。
    }
    public void onEnable(ModuleContext context) {
        context.scheduler().global(() -> context.logger().info("模块已启用"));
    }
    public void onDisable() {
        // 失败回收或关服时调用；应可处理只完成了一部分初始化的情况。
    }
}
```

需要不可撤销 CE 类型注册的模块在 `onActivate()` 完成最终注册，并将 `activationRequiresRestartOnFailure()` 返回 true。Lib 在全部候选准备成功后调用该阶段，随后才开放监听器和任务。激活失败时清理可撤销资源，并禁止重试直至重启，不伪装为已完整回滚。

构造器也必须无副作用。`declare` 只允许在回调所在的线程、回调结束前使用 registrar。`onEnable` 可以创建候选监听器、命令和任务，但全部应通过 `ModuleContext` 注册；提交前事件、命令和任务不能执行玩法。自行注册 Bukkit 监听器、线程或静态回调会绕过事务管理，不受自动清理保证。

关闭顺序为依赖逆序：先关闭依赖者，再关闭基础模块。上下文先失活，再执行 `onDisable`，随后按逆序释放 `own()` 资源。原生事务提交后，任务启动失败会记录错误，不逆转已经发布的原生状态。

模块服务的接口应放在公共 API，由基础模块 `publishService`，依赖者 `service` 获取。只允许访问自己及显式声明依赖的服务；不通过其他模块类加载器直接引用其实现，也不通过插件名或反射查找玩法实例。

迁移现有模块使用 `ModulePlugin` 内部兼容门面，保留原有对象引用，不向 Bukkit 安装额外插件。其类加载器只允许查找显式依赖。新模块应优先通过公共服务通信。

原生内容在 `onPrepare()` 通过 `context.nativeContent()` 注册，宿主准备完成后才调用 `onActivate()`。标签走逐版本 NMS 桥，保留其他插件和原版的成员；伤害类型、油类型和植被类型也由对应原生接口追加。模块不安装内置数据包，不调用 `MinecraftServer.reloadResources()`。成就统一通过 Lib 的 UltimateAdvancementAPI 接口注册，玩法模块提交定义、条件和奖励；CE 继续管理玩法配方。

共享保护通过 `context.protection()`；可选成就后端通过 `context.advancements()`。模块调用 `registerPermission` 声明自己的权限默认值，关闭时回收本次创建的权限。不要在 Lib 的 plugin.yml 声明玩法模块权限。

## Folia 调度

### 玩家与实体生命周期

`context.entities()` 提供复活观察、旁观传送锁和普通实体传送。复活观察不会主动复活玩家；Paper 事件与 Folia 包触发由 Lib 处理，回调只在玩家实体线程运行。

```java
context.entities().onRespawn(player -> restoreGameplayState(player));
AutoCloseable lock = context.entities().blockSpectatorTeleport(player);
// 在玩家实体线程取得锁；占用结束时 lock.close()，模块关闭也会自动回收。
context.entities().teleportThen(player, destination, () -> restoreGameplayState(player));
```

传送失败、实体退役或模块关闭返回 `false`，不会执行成功回调；异常通过 CompletionStage 传回。每个版本的包识别独立编译到 Lib 的 `adapters/player/`，不再放在厨房 NMS 中。

### 任务类型

`context.scheduler()` 提供：

- `global/globalLater/globalRepeating`：服务器级逻辑。
- `region/regionLater/regionRepeating`：指定世界、区块所属区域的逻辑。
- `entity/entityLater/entityRepeating`：跟随实体调度，实体退役时执行可选 `retired` 回调。
- `async/asyncLater/asyncRepeating`：异步计算和 I/O，不得直接访问世界。

tick 延迟和周期最小为 1；异步延迟和周期为 `Duration`，最小 1 毫秒。所有方法返回 `TaskHandle`，可 `cancel()`。提交前只保存任务请求，提交成功后才安排执行，避免提前消耗一次性任务。关服、失败或上下文关闭后全部取消；异步任务也检查上下文是否仍然有效。

## 物品交付与返还

`context.inventories()` 接收 Bukkit `ItemStack`，不要求模块依赖 CE。`claim` 添加物品，`exchange` 用手持的一件物品换取产物，`consume` 支持多个产物和是否消耗创造模式手持物品；`replaceHand`、`replaceHands`、`exchangeInventory` 用明确的预期快照替换输入。

```java
boolean delivered = context.inventories().exchange(player, EquipmentSlot.HAND, output,
    () -> recipeStillValid(),
    () -> consumeRecipeSource());
```

必须在玩家所属线程调用。Lib 检查在线玩家实例、位置、模式、选中槽、背包快照和溢出掉落；输入列表在回调前复制，同一玩家不能跨模块重入事务。合并顺序是选中槽、已有副手堆叠、其他主背包堆叠，再使用空主背包槽；不自动填充空副手或盔甲。提交失败会撤销自己写入且仍匹配的槽位并清理未提交掉落，不覆盖第三方已改动的槽位。

来源回调必须返回 `false` 且无副作用，或者完整消耗来源并返回 `true`。Lib 无法撤销模块已经部分修改的方块、数据库或其他外部状态。消息、成就等后续通知应在返回成功后执行；CE 内容代次检查由模块提供。

`drop(List<WorldOutput>, valid, commit)` 在指定位置准备世界掉落，支持自然偏移和实体初始化回调。所有位置须在已加载的当前区域；掉落被取消、修改或来源失效时不提交。此接口也供返还队列使用。

```java
DeliveryQueue returns = context.inventories().deliveryQueue(
    "pending-containers-v1.tsv", InventoryService.DeliveryMode.BATCH);
returns.defer(player, container); // 记录后安排下一次玩家 tick 交付
```

队列文件只位于本模块目录。同一文件只能选一种模式：`BATCH` 批量进背包、`ONE_AT_A_TIME` 每次重试交付一件、`DROP_AT_PLAYER` 批量自然掉落在玩家脚边。`remember(ticket, playerId, item)` 可记录稳定票据，再用 `retry(player)` 安排交付；同一票据不能改变内容。旧 v1 记录原样兼容。登录、交互和切换手持槽会重试，模块关闭停止交付并保留未确认记录。磁盘异常会记录日志；正常失败可重试，但队列文件与 Minecraft 世界保存不是跨文件的崩溃原子事务。

## 临时客户端显示

`context.clientViews().open(player, key, restore)` 为当前模块和玩家创建连接租约。须在玩家线程创建；同一键再次打开先关闭旧视图。连接断开、玩家退出和模块关闭均自动清理，关闭可重复调用。

```java
var view = context.clientViews().open(player, "preview", connection -> connection.send(resetPacket));
view.intercept("packet_handler", ClientViewService.Position.BEFORE, handler);
view.execute(() -> view.send(displayPacket));
```

`ready()` 和 `intercept()` 返回安装结果；安装失败关闭对应视图。`execute`、拦截器和 `restore` 在 Netty event loop 运行，不能读取方块、背包或修改世界。需要的数据应先在实体/区域线程拍快照。`send` 只能在 `execute` 或 `restore` 中调用；关闭后的旧视图不能继续发送。`active()` 表示可安排新工作，`connected()` 只表示连接仍存在。恢复回调在自己的拦截器移除后执行，断线后跳过发送。Lib 只管理传输生命周期，数据包编码、假显示内容和恢复策略属于模块。

## CraftEngine 版本桥

`context.craftEngine()` 返回稳定接口：

```java
var ce = context.craftEngine();
if (ce.capabilities().contains(CraftEngineBridge.Capability.ITEMS)) {
    var stack = ce.createItem("kaleidoscopecookery:baozi");
}
```

七条版本路线为 CE 26.5–26.11；每条使用对应发布包独立编译，宿主通过 ServiceLoader 加载匹配适配器。业务方法直接调用 CE 的公开 API，不使用反射，也不支持 0.0.x 旧版。

- `createItem` 返回独立物品副本；不存在时 `Optional.empty()`。
- `itemId` 返回 CE 自定义 ID，原版物品返回 `minecraft:*`；空气返回空。
- `onReload` 的监听器归模块所有，提交前不触发回调。
- `ready()` 区分插件启用与内容就绪；初次加载和重载期间不允许构造物品或读取目录。
- `itemIds()` 返回自定义物品 ID 的不可变快照；CE 26.5–26.7 缺少公开初始加载标志，所以空目录时保守地保持未就绪。
- CE 未安装、不支持或调用内部抛错时明确报错；不会将接口故障吞成“物品不存在”。

重载回调保留原事件线程语义，后续世界操作必须转入相应区域或实体调度器。首版不公开 CE 的 NMS、方块实现、配方注册器或任意反射入口。

## 共享领地保护与配方 GUI

`context.protection().allowed(player, action, location)` 统一检查 `PLACE`、`BREAK`、`INTERACT`、`OPEN_CONTAINER`。使用一份重定位后的 AntiGriefLib；保护插件报错时拒绝操作，空玩家、空世界也拒绝。OP 不自动绕过保护；需要明确授权 `kaleidoscope.protection.bypass`。必须在目标区域线程调用，范围操作逐个位置检查。

`context.recipeMenus()` 提供公共配方分页界面。模块注册 `RecipeMenuService.Category`，分类 ID 用模块命名空间，例如 `cookery:pot` 或 `grilling:grill`；配方条目提供图标、浏览和编辑回调。界面沿用厨房六行边框、每页 28 项的布局，按页构造图标，保留原生物品 Lore；权限在打开和点击时都检查，拖拽和跨背包移动被阻止。分类注册归模块所有，候选模块启用前不可使用。

浏览和编辑权限必须明确填写；空权限不会自动公开页面。打开界面及回调在玩家实体线程执行。厨房模块已经保留原配方数据模型和详情/加工参数编辑表单，并将首页及列表接到通用 GUI；其他模块后续使用同一公共入口。

## 模块消息与通用 GUI

`context.messages()` 自动读取模块 JAR 的 `messages.yml`，也可调用 `defaults(Map)` 补充默认键。服务端文件放在该模块目录。`send(player, "key", arguments)` 自动调度到玩家线程；动态字符串参数按字面量插入，不把玩家输入解析为 MiniMessage。支持文本或 chat/actionbar/title/sound 动作列表。`reload()` 完整校验后发布，失败继续使用上一份快照。

`context.gui().register(new MenuSchema("cookery:home", "标题", 3, roles))` 注册语义角色和默认槽位；对应布局写入 `ui/menus/home.yml`。`create(id, player, values)` 构造窗口，用 `item(role, index, icon, click)` 绑定图标和点击，调用 `open()` 显示。只加载自己命名空间的菜单，重载拒绝重叠/越界槽位；窗口取消物品移动并将点击回调送回玩家线程。它是展示菜单接口，不支持真实输入槽，涉及物品消耗的编辑仍由玩法代码负责。
