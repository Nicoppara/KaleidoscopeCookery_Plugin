# 26.2 部署说明

1. 备份当前服务器、CraftEngine 配置和模块数据。
2. 停服后替换 `plugins/KaleidoscopeLib.jar` 和 `plugins/KaleidoscopeLib/modules/` 中的本交付内容。
3. 合并现有 CraftEngine 配置。不要直接覆盖 `config.yml`。新增冰箱后，确认 `block.serverside-blocks` 不低于 3072，然后重启。
4. 首次启动检查日志中的模块数量、CraftEngine 内容加载结果和状态容量。若已有大量内容包，按实际状态数提高上限。
5. 进入测试世界验证石磨四个朝向、冰箱双层拆除、酒桶和龙头，再开放正式存档。

本次没有自动部署、没有提交 Git，也没有改动用户真实服务器。