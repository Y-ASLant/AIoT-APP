# AIoT-APP 2.0

基于 Kotlin 和 Jetpack Compose 的智能家居控制面板，支持 Android 8.0 及以上。可在「设置 → 主题设置」切换 [MIUIX](https://github.com/compose-miuix-ui/miuix) 和 Material 3 Expressive。

## 快速上手

**1. 克隆仓库并进入项目目录**

```sh
git clone --branch master https://github.com/Y-ASLant/AIoT-APP.git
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

## 第一次使用

在「仪表盘」点「接入设备」，选择 MQTT 或 Home Assistant。已有配置可直接点「导入配置」。点左上角的面板名切换面板，点右上角的「+」添加控件。

- **仪表盘**：多个面板共享数据点，拖动排列、调整宽度，查看历史曲线和告警。
- **设备**：独立连接多个 MQTT 和 Home Assistant 实例，按设备分组，从样本或实体批量建点。
- **工具**：监视和发布 MQTT 消息，浏览主题树、排查连接问题，播放 WebSocket 视频。
- **设置**：配置通知、屏幕常亮、面板分享和 JSON 备份。支持系统桌面小组件。

[接入示例、升级与使用说明](docs/usage.md) · [开发路线图](docs/roadmap.md)

## 发布

首次配置[本机签名](docs/mise.md#发布签名)后，运行 `mise release` 即可在 `app/build/outputs/apk/release/` 生成两个已签名的 ARM 安装包。缺少签名配置会停止发布构建，手机试用可直接用 `mise build`。

[GitHub Actions](.github/workflows/build.yml) 对 `master`、`main`、`dev` 的推送和 PR 检查代码风格、测试并构建 Debug。推送 `v*` 标签才执行受保护的签名发布。见[签名与旧版升级](docs/mise.md#发布签名)。

[应用源码](app/src/main/java/compose/iot/) · [依赖版本](gradle/libs.versions.toml)

## 来源与许可

原 AIoT-APP 代码保留 [MIT 许可](LICENSE)。主题、配色、悬浮导航和页面动效移植自 [Asphyxia-QAQ/Eclipse-Thermal-Android · 20797e5](https://github.com/Asphyxia-QAQ/Eclipse-Thermal-Android/tree/20797e5ecde7caa5855eb9870600f16f74ce112e)，已适配物联网界面和本地设置。含这些代码的整合版本按 [GPLv3](app/src/main/assets/licenses/Eclipse-Thermal-Android.txt) 分发；对外分发 APK 时请一并提供该版本的完整对应源码与构建说明。
