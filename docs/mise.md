# mise 命令指南

[返回项目首页](../README.md) · [查看配置](../mise.toml)

首次使用请按[快速上手](../README.md#快速上手)克隆仓库、安装 mise 并信任项目配置。之后在项目根目录按需执行：

| 命令 | 用途 |
| --- | --- |
| `mise build` | 生成 `app/build/outputs/apk/debug/app-universal-debug.apk` |
| `mise launch` | 自动构建、安装并启动应用，需连接一台已授权 USB 调试的手机 |
| `mise compile` | 仅检查 Kotlin 编译，不生成 APK |
| `mise clean` | 清理构建产物，包括已生成的 APK |
| `mise release` | 构建正式签名包，见[发布说明](../README.md#发布) |

`mise t` 列出任务和说明，`t` 是 `tasks` 的官方简写。

## 自动配置

首次构建会联网准备 JDK 21、Android CLI、SDK Platform 37.2、Build Tools 36.0.0、ADB 和 Gradle。请先阅读 [Android SDK 许可条款](https://developer.android.com/studio/terms)。

SDK 优先复用 `ANDROID_HOME`，其次使用 `ANDROID_SDK_ROOT`，否则安装到用户数据目录下的 `android-sdk`。看到 `skip_if condition met, skipping` 表示组件已就绪。

## 常见问题

- **找不到 `android-cli`**：更新 mise，执行 `mise i` 后重试。
- **SDK 版本过低**：检查 `local.properties` 中的 `sdk.dir` 是否指向旧 SDK。项目使用 37.2，只有 37.0 不够。
- **找不到手机**：执行 `mise x -- adb devices`，确保只有一台设备且状态为 `device`。若显示 `unauthorized`，解锁手机并确认授权。
- **无法覆盖安装**：Debug 和 Release 包名相同，签名通常不同。请使用与已安装版本签名一致的 APK。卸载会清除本地配置和历史记录。
