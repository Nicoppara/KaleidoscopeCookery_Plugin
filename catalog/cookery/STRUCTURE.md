# cookery CraftEngine 内容包结构

- configuration/item 保存可获得的物品和使用行为。
- configuration/display 集中存放仅用于渲染的物品模型和界面图标。
- configuration/appliance 保存厨具或设备行为配置。
- configuration/furniture 保存家具、座椅和实体显示配置。
- configuration/recipe 保存配方。
- configuration/crop、configuration/loot、configuration/effect 保存玩法扩展。
- resourcepack 保存本模块模型、贴图和字体。
- 文件由 CraftEngine 递归加载，目录整理不会改变命名空间 ID。
