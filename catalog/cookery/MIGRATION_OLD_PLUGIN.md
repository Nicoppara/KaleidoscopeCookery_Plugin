# 厨房旧包迁移

在解压目录用 Python 3.10 以上版本和 PyYAML 6 运行以下命令，两个参数分别为完整旧包目录和全新的输出目录。输出应在 CraftEngine 资源目录之外。

    python -m pip install PyYAML
    python tools/migrate_cookery_pack.py "D:/旧包/kaleidoscopecookery" "D:/迁移/kaleidoscopecookery"

工具只操作副本，校验命名空间、关键厨具和重复 ID。分类追加串，草帽追加茶籽，替换旧火腿片配方和五种原料直泡配方。旧串按新版物品定义更新。自定义键会保留，重写的 YAML 文件可能丢失注释和格式。遇到冲突请查看报错，原包不变。

停服后备份世界、CraftEngine 及旧插件数据，将旧包和独立厨房插件移到服务器外，再安装 Lib 和厨房模块，将输出目录放在 plugins/CraftEngine/resources 下，保持目录名和命名空间 kaleidoscopecookery。不要同时保留两份同名包。启动后重新生成资源包并检查既有厨具、配方、掉落。

仅处理 CE 内容包。世界存档、独立插件数据、数据库和自定义物品 NBT 不转换。GitHub 公开的四个文件不足以作为完整旧包。
