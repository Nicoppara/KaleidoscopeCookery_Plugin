# v2.0版本重构施工中

当前分支从炒锅开始重做。炒锅支持精确菜谱、选菜投料、锅顶食材提示、自由翻炒和盛菜。测试环境为 Paper 26.3、Java 25、CraftEngine 26.10-SNAPSHOT。

## 构建和安装

1. 使用 Java 25 运行 `gradlew.bat shadowJar`。
2. 将 `build/libs/` 中的插件 JAR 安装到 Paper 的 `plugins/`。
3. 将 [炒锅 CE 包](Kaleidoscope/kaleidoscopecookery) 放进 `plugins/CraftEngine/resources/`。使用与当前分支匹配的一份炒锅定义。
4. 启动服务端，用 CraftEngine 生成和发送客户端资源包。

有测试权限时执行 `/kcwok` 领取炒锅、锅铲和食材。在岩浆块上放锅，倒油，再 Shift＋右键打开食谱。

## 配置

- [工位与语言](src/main/resources/config.yml) 管共享冷却、语言和锅顶展示。
- [食材](src/main/resources/wok-ingredients.yml) 管每份食材需要的翻炒次数。
- [菜谱](src/main/resources/wok-recipes.yml) 管精确数量、成品和盛装容器。
- [默认食谱菜单](src/main/resources/wok-menu.yml) 包含位置、分界线、翻页、文案和命令示例。
- [配置和 API 说明](docs/CONFIGURATION.zh-CN.md) 说明菜单变量、收藏接入和展示范围。

原版玩法与素材来自 Kaleidoscope Cookery 团队。沿用[来源说明](src/main/resources/licenses/KaleidoscopeCookery-NOTICE.txt)、[代码许可](src/main/resources/licenses/KaleidoscopeCookery-LICENSE-CODE.txt)和[素材许可](src/main/resources/licenses/KaleidoscopeCookery-LICENSE-ASSETS.txt)。
