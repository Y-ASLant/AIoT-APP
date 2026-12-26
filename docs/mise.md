# mise 命令指南

[返回项目首页](../README.md) · [查看配置](../mise.toml)

首次使用请按[快速上手](../README.md#快速上手)克隆仓库、安装 mise 并信任项目配置。之后在项目根目录按需执行：

| 命令 | 用途 |
| --- | --- |
| `mise build` | 生成 `app/build/outputs/apk/debug/app-universal-debug.apk` |
| `mise launch` | 自动构建、安装并启动应用，需连接一台已授权 USB 调试的手机 |
| `mise compile` | 仅检查 Kotlin 编译，不生成 APK |
| `mise clean` | 清理构建产物，包括已生成的 APK |
| `mise release` | 使用本机配置或环境变量自动签名，生成两个 ARM 安装包 |

`mise t` 列出任务和说明，`t` 是 `tasks` 的官方简写。

## 自动配置

首次构建会联网准备 JDK 21、Android CLI、SDK Platform 37.2、Build Tools 36.0.0、ADB 和 Gradle。请先阅读 [Android SDK 许可条款](https://developer.android.com/studio/terms)。

SDK 优先复用 `ANDROID_HOME`，其次使用 `ANDROID_SDK_ROOT`，否则安装到用户数据目录下的 `android-sdk`。看到 `skip_if condition met, skipping` 表示组件已就绪。

## 发布签名

本机只需配置一次。将密钥库和 `signing.properties` 放在用户目录下的 `.android/aiot-legacy/`，仅允许当前用户访问。Windows 路径为 `%USERPROFILE%\.android\aiot-legacy\`。在 UTF-8 配置文件中填写四项：

| 属性 | 值 |
| --- | --- |
| `AIOT_KEYSTORE` | 密钥库文件名（相对于配置文件目录）或绝对路径 |
| `AIOT_KEY_ALIAS` | 密钥别名 |
| `AIOT_STORE_PASSWORD` | 密钥库密码 |
| `AIOT_KEY_PASSWORD` | 私钥密码 |

运行 `mise release` 自动签名。缺少配置会报错，不影响 `mise build`。配置文件含明文口令，不要提交、分享或放进 `mise.toml`。

也可用同名环境变量指定签名，`AIOT_KEYSTORE` 使用绝对路径。只要设置了其中一项，或在 GitHub Actions 中运行，就必须提供整组环境变量，不会混用本机配置。

发布标签前，在 GitHub 的 `release` 环境设置审批与标签保护，并添加密钥库内容对应的 `AIOT_KEYSTORE_B64` 及上述别名和两个密码。仅 `v*` 标签工作流可用这些凭据生成和验证签名包。版本名去掉标签的 `v`，版本号使用构建日期，同一天不会自动递增。

**旧密钥曾随源码分发，移出当前目录不能消除历史泄露。** 发布者应核对已分发 APK 的签名证书并停用泄露的密钥。使用 Play App Signing 时区分上传密钥与应用签名密钥，按平台流程重置或升级；自分发时按支持的 Android 版本验证签名轮换与更新兼容性。不能安全轮换时改用新应用 ID 并规划数据迁移，不要直接覆盖或要求用户先卸载旧版。

## 常见问题

- **找不到 `android-cli`**：更新 mise，执行 `mise i` 后重试。
- **SDK 版本过低**：检查 `local.properties` 中的 `sdk.dir` 是否指向旧 SDK。项目使用 37.2，只有 37.0 不够。
- **找不到手机**：执行 `mise x -- adb devices`，确保只有一台设备且状态为 `device`。若显示 `unauthorized`，解锁手机并确认授权。
- **无法覆盖安装**：Debug 和 Release 包名相同，签名通常不同。请使用与已安装版本签名一致的 APK。卸载会清除本地配置和历史记录。
