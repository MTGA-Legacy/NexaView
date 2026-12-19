# NexaView

NexaView 是一个面向电视、平板、车机和触摸设备的第三方视频客户端。项目由 MTGA-Legacy 社区维护，提供遥控导航、扫码登录、视频播放、弹幕、字幕、搜索和多种播放设置。

NexaView 与任何视频平台官方没有隶属、授权或代表关系。项目名称、应用包名和部分网络接口仍保留历史兼容标识，以保证已有安装包可以升级。

## 功能概览

- 侧边栏导航：搜索、推荐、分类、动态、直播和个人内容
- 网页二维码登录
- 电视遥控器：方向、返回、主页、播放、音量和文字输入
- 视频播放：清晰度、编码、倍速、字幕、弹幕和播放器内核设置
- API19 兼容版本：Android 4.4、`minSdk=19`、`armeabi-v7a` 和兼容 TLS 网络栈
- 正式版与测试版更新通道
- 开发者遥控与 CLI 自动测试工具（见 `tools/README.md`）

## 下载与更新

正式版请从 [Releases](https://github.com/MTGA-Legacy/NexaView/releases) 下载带版本号的 APK。API19 正式版使用 `vX.Y.Z-api19` 标签；固定文件名的 `blbl-latest-api19-release.apk` 仅用于兼容旧下载地址。

测试版位于 `api19-latest` 预发布 Release，不属于 GitHub 的 Latest 正式版。API19 测试包默认使用测试更新通道，正式包默认使用正式更新通道；安装后可以在设置中切换。测试包只用于验证新改动，可能存在未修复的问题。

## API19 版本

- API19 构建目标为 Android 4.4（KitKat），使用 `minSdk=19` 和 `armeabi-v7a`。
- 正式版本示例：`v0.1.29-api19`。
- 正式 APK：`blbl-android-0.1.29-api19-release.apk`。
- 测试滚动 APK：`api19-latest` Release 中的 `blbl-api19-kitkat-latest.apk`。
- API19 正式 APK 和测试 APK 都必须使用仓库配置的正式签名证书；未签名 APK 不适合安装到 Android 4.4 设备。

## 构建

环境要求：JDK 17、Android SDK、Android Build Tools。项目优先使用 GitHub Actions 构建；API19 版本不要在本地使用旧版或非项目配置的 Gradle 环境强行构建。

常用任务：

```bash
./gradlew :app:test
./gradlew :app:assembleKitkatRelease
```

正式 API19 发布由 `.github/workflows/android-api19-release.yml` 手动触发，并执行签名、包名、`minSdk`、ABI 和遥控网页资源检查。

## 网页遥控器

电视主界面顶部的遥控器入口会在局域网启动固定端口 `18080` 的网页服务。扫描二维码后，手机浏览器可以发送方向键、播放、音量和文字输入命令。二维码 URL 带有随机令牌；只应在可信的家庭或测试网络中使用，并在使用结束后停止服务。

## 开发者工具

开发者遥控器和配套 CLI 用于读取当前页面、焦点、播放器状态、事件和日志，并执行可控的自动化回归步骤。手机网页遥控器中点击“开发者界面”即可进入诊断面板；电脑端可运行 `python3 tools/nexaview_cli.py smoke`、`snapshot` 和 `replay`。它们只允许固定的诊断动作，不提供任意代码执行或 Shell 访问。

调试输出可能包含页面状态、网络错误和视频标识。分享日志前请检查并删除账号信息、Cookie、二维码令牌和私人内容。

## 技术栈

- Kotlin、AndroidX、ViewBinding
- Media3、IjkPlayer、OkHttp
- Protobuf-lite、Material Components、RecyclerView、ViewPager2
- Conscrypt（API19 TLS 兼容）

## 项目来源与第三方组件

本项目是在既有开源代码和第三方组件基础上维护的独立分支。来源、致谢和授权边界见 [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md)。

仓库当前没有发现上游项目对整仓库作出的统一许可证声明。因此，仓库根目录的 [`LICENSE-MTGA-ORIGINAL.md`](LICENSE-MTGA-ORIGINAL.md) 只授予 MTGA-Legacy 明确标注的原创贡献，不把上游代码或第三方组件自动重新授权为 MIT。

## 免责声明

1. NexaView 是非官方第三方客户端，与相关视频平台、其运营方和账号体系没有隶属关系。
2. 网络接口、登录流程、视频地址和平台规则由第三方服务决定，可能随时变化；项目不保证所有功能持续可用。
3. 用户应遵守所在地法律、平台服务条款和内容版权要求，不得利用本项目进行违法活动、攻击服务或传播恶意软件。
4. 不保证所有设备、Android 版本、网络环境、视频内容或播放器内核都能正常工作；API19 版本尤其依赖设备厂商的旧系统和硬件能力。
5. 测试版只用于测试和问题复现，不代表稳定性，也不应作为生产环境的唯一软件。
6. 用户应自行保管账号、Cookie、二维码登录信息和遥控器令牌，不要在公开网络或不可信设备上分享。
7. 使用本项目产生的任何账号、数据、网络流量、设备损坏或其他后果由使用者自行承担。

## 反馈问题

提交问题时，请尽量附上：NexaView 版本、Android 版本、设备型号、网络环境、复现步骤和脱敏后的日志。不要上传 Cookie、登录二维码或完整的个人账号信息。
