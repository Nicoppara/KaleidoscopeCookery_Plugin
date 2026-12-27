# 参考来源

新版 KaleidoscopeLib 在旧版单一厨房基础上更新重构，更新时参考了 `ydxc2009` 和 `Nicoppara` 在旧版中的实现。感谢两位的贡献。

KaleidoscopeLib 的项目结构、模块加载机制和客户端注册表同步方案均基于 `33444_dirge` 的设计思路。

发布前应按原项目的实际授权保留适用的许可与署名；此说明不改变参考源文件的授权条款。Minecraft/Paper/CraftEngine 为编译或运行时依赖，不包含于发布 JAR。

宿主注册表挂钩使用 Byte Buddy 1.18.14（Apache License 2.0），以 `net.kaleidoscope.lib.internal.bytebuddy` 私有命名空间随 Lib 打包。来源为开发依赖目录中的重定位库；不调用 CraftEngine API，也不要求服务器安装 CraftEngine。其适用许可和 NOTICE 随库资源保留。
