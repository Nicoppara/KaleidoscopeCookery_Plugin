# 原生油流体的寻路空缓存修复

DTest 的 shiroha/mizuki 26.2 会延迟分配 `PathTypeCache.pathTypes`，`clear()` 也会释放数组。旧版油流体桥在 `PathfindingContext` 构造完成后直接 `Arrays.fill(null, null)`，导致牛、苦力怕等生物寻路抛出空指针。

九套 1.21–26.2 原生桥统一从模板修复：读取一次数组，未分配时跳过清空；仍记录本次缓存代次，避免后续每次寻路反复清缓存。26.3 的运行桥及停用清理路径也处理未分配数组。没有提前分配数组，没有更改流体标签、路径类型或 CE 状态配置。

验证：九套原生桥的空数组、已分配数组、缓存代次测试；26.3 桥的空数组与区域跟踪测试；十版本寻路注入兼容测试。DTest 同款 26.2 内核隔离服在启动和 `/ce reload all` 后分别对牛和苦力怕执行 16 轮真实缓存释放、寻路查询和清理，共 32 轮，无异常，正常关服。

替换 `KaleidoscopeLib.jar` 和 `KaleidoscopeGrillingModule-0.1.0-SNAPSHOT.jar` 后需要完整重启，因为旧代码已经注入服务器类加载器。`python tools/install_oil_cache_fix.py --server "服务器目录"` 仅在端口停止监听后安装这两个文件，备份旧 JAR 并核对 CE 状态缓存未修改。省略 `--server` 只生成 `build/oil-cache-fix/` 待安装目录。
