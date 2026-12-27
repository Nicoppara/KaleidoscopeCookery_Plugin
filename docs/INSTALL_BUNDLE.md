# 森罗物语 26.2 全量包

1. 停服，备份原插件、模块、CraftEngine 资源和存档。自行修改的规则应先对照备份合并。
2. 本次玩法内部包名已更新，需整套升级。替换 `plugins/KaleidoscopeLib-<version>.jar` 和 `plugins/KaleidoscopeLib/modules/` 下同名模块的 JAR。移走重复版本，保留模块数据目录和原配置数据。
3. 将 `plugins/CraftEngine/resources/` 下与压缩包同名的七个旧资源目录移到资源目录外，再复制新目录。保留其他插件的资源。新包合并了同类 YAML，直接覆盖会残留旧文件并造成重复注册。不要在精简包上运行旧版分文件补丁。
4. 启动服务器，检查七个模块和 CE 加载日志。CE 自定义方块容量 `block.serverside-blocks` 建议预留至少 `3072` 个槽位，已部署的服务器可根据原缓存和实际占用量判断是否需要增容。增容后重启，保留原方块状态缓存。通过 CraftEngine 的资源包工作流重新生成资源包（DTest 的命令入口是 `/ce workflow`），按服务器原来的分发方式更新并让玩家重新加载。将 `client-mods/KaleidoscopeEffectHud-1.7.3-mc26.2.jar` 放入安装了 Fabric API 的 Fabric 26.2 客户端 `mods/` 目录，同时移出旧版 HUD。
5. 放下雪克杯，检查静置、投料动画和中键取物。生存模式将两桶同种油倒在三格槽两头，中间应保持流动，不能用空桶取走。再向中间倒一桶同种油，应消耗一桶并生成可取的油源。升级不会自动删除已有油源。
