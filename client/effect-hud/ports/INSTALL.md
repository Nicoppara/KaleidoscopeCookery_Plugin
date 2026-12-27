# 森罗物语客户端 @VERSION@

@VERSION@ 使用单频道协议，需同步更新 KaleidoscopeLib 和已安装的模块。旧版客户端与新版服务端不能同步增强功能。

解压后按启动器选 fabric、forge 或 neoforge，在对应文件夹中取与 Minecraft 版本完全一致的一个 JAR，放入该实例的 mods 文件夹。先移出旧版 KaleidoscopeEffectHud，避免重复加载。服务端不用装这个包。

例如 Minecraft 1.21.4 配 NeoForge，使用 neoforge/KaleidoscopeEffectHud-@VERSION@-neoforge-mc1.21.4.jar。

- Minecraft 1.21.2 至 1.21.11 使用 Java 21。26.1、26.1.1、26.1.2、26.2、26.3、26.4 和 26.4.1 使用 Java 25。
- Fabric Loader 至少 0.19。26.2 Fabric 沿用原版模组，需要安装对应版本 Fabric API。
- Forge 从 1.21.3 起，建议使用对应游戏版本最新构建。Forge 官方未发布 1.21.2。
- NeoForge 从 1.21.2 起。早期版本可能需要对应的 beta 加载器。

新移植版包含效果计时、背包图标、镜头效果、工作站预览、菜谱夹和动作显示。26.2 Fabric 的油面网格和展示实体批处理优化暂未移植，新版不向服务器声明这些能力。
所有版本均为客户端模组，需要配合支持相应功能的服务器和服务器资源包。类加载检查不能替代进服测试，Forge 和 NeoForge 暂未在各自加载器中实测。
