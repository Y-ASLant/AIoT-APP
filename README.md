# AIoT-APP

基于 Kotlin 和 Jetpack Compose 的智能家居控制面板，支持 Android 8.0 及以上。

## 快速上手

**1. 克隆仓库并进入项目目录**

```sh
git clone https://github.com/Y-ASLant/AIoT-APP.git
cd AIoT-APP
```

**2. 安装 mise**（已有 2026.12.15 或更新版本可跳过）

按系统选择一组 [mise 官方安装命令](https://mise.jdx.dev/installing-mise.html)。第二行让当前终端立即找到 `mise`。

```powershell
# Windows PowerShell
irm https://mise.run/powershell | iex
$env:Path = "$HOME\.local\bin;$env:Path"
```

```sh
# macOS / Linux
curl -fsSL https://mise.run | sh
export PATH="$HOME/.local/bin:$PATH"
```

**3. 构建 APK**

检查 [mise.toml](mise.toml)，确认可信后执行：

```sh
mise trust    # 首次信任项目配置
mise build    # 自动准备环境并构建调试 APK
```

首次构建需要联网，无需预装 Android Studio 或模拟器。

- **手动安装**：将 `app/build/outputs/apk/debug/app-universal-debug.apk` 复制到手机并打开。
- **直接运行**：连接一台已授权 USB 调试的手机，执行 `mise launch`。它会自动构建，无需先运行 `mise build`。
- **查看命令**：`mise t`，或查看[命令与常见问题](docs/mise.md)。

## 功能

- MQTT 消息收发、Home Assistant REST 轮询、WebSocket 视频流。
- 自定义传感器和执行器卡片，支持开关、滑块、按钮和文本输入。长按编辑或删除，点击传感器查看最近 50 条记录。
- Material 3 Expressive 界面，支持系统深色模式、动态取色、圆角调整和通知栏保活。

![AIoT-APP 界面预览](demo.png)

## 发布

`mise release` 在 `app/build/outputs/apk/release/` 生成 `arm64-v8a` 和 `armeabi-v7a` 两个签名包。

> 当前[签名配置](app/build.gradle.kts)引用了仓库中的密钥，不能视为私密。正式分发前请评估签名兼容性，并将签名材料移出版本控制。

[GitHub Actions](.github/workflows/build.yml) 对 `main`、`dev` 的推送和 PR 执行风格检查与 Release 构建，产物保留 14 天。推送 `v*` 标签（如 `v1.6.0`）还会发布 GitHub Release。

[应用源码](app/src/main/java/compose/iot/) · [依赖版本](gradle/libs.versions.toml) · [MIT 许可证](LICENSE)
