# 未尽之事

[原作 1.12.2-2.0.3](https://github.com/tantacat/SilverLighting/tree/5516e559442eb2affec6bc2ec80d647b45cc8a37) 的非官方移植，适用于 Minecraft 1.20.1 Forge。模组 ID 为 `silverlighting`。采用 [MIT 许可证](LICENSE)。

## 依赖

使用 JDK 17 和 Forge 47.3.0。客户端与服务端均需安装[拔刀剑重锋](https://modrinth.com/mod/slashblade-resharped/version/kFO0RCtW)（最低 1.9.68，低于 1.10）和[帕秋莉手册](https://modrinth.com/mod/patchouli/version/94dtOLgZ)（推荐 85）。JEI 可选。

要显示刀剑对话，请在客户端安装并启用与 1.12.2 相同的《未尽之事文本资源包》。将原版 ZIP 放入 `resourcepacks`，在资源包界面启用并选择简体中文。原包会提示版本过旧，确认启用即可。也可使用已转换的 1.20.1 版。模组本体不含台词。

## 构建

在仓库根目录运行 `./gradlew clean build`，Windows 使用 `.\gradlew.bat clean build`。正式模组位于 `build/libs/`。

## 集成测试

`src/test` 中的 Forge 测试模组独立打包。运行 `./gradlew qaJar`，将 `build/qa/silverlighting-qa.jar` 与正式模组和前置一起放入一次性测试实例。测试会改动物品栏和世界，请勿用于日常存档。

- 服务端使用 JVM 参数 `-Dsilverlighting.qa=true`，检查日志中 `[SL-QA]` 的 `failures=0`。
- 单人测试使用 `-Dsilverlighting.qa.client=true`，以 `SilverLightingQA` 进入平坦世界。联机时测试服也需启用该参数。客户端完成后自动退出，日志应包含 `[SL-CLIENT] PASS`。安装 JEI 时还应有 `[SL-JEI] PASS`。
