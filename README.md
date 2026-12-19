# NexaView

NexaView 是由 MTGA-Legacy 社区维护的第三方电视视频客户端，支持电视遥控、网页二维码登录、视频播放、弹幕、字幕、搜索和局域网网页遥控。

NexaView 与任何视频平台官方没有隶属、授权或代表关系。项目使用新的应用标识 `com.mtga.legacy.nexaview`；从旧版安装包迁移时需要先卸载旧版，再安装对应架构的新包。

## 功能

- 侧边栏导航、搜索、推荐、分类、动态、直播和个人内容
- 网页二维码登录与 Cookie 会话保存
- 电视方向键、播放、音量和网页文字输入
- 清晰度、编码、倍速、字幕、弹幕和播放器设置
- 局域网网页遥控器与开发者诊断面板
- 正式版和测试版独立更新通道

## 下载与更新

正式版请从 [Releases](https://github.com/MTGA-Legacy/NexaView/releases) 下载带版本号的 Release。正式版按架构使用以下标签和文件名：

- ARM32：标签 `vX.Y.Z-arm32`，文件 `NexaView-arm32-X.Y.Z-release.apk`
- ARM64：标签 `vX.Y.Z-arm64`，文件 `NexaView-arm64-X.Y.Z-release.apk`

测试版位于架构对应的预发布 Release：`arm32-latest` 或 `arm64-latest`。测试版不会被 GitHub 的正式 Latest 取代，应用内的测试通道会读取同架构的测试清单。正式通道只检查正式版；测试通道可以在设置中切换回正式版。

同一架构的后续版本使用相同的应用标识和签名，可以直接覆盖更新。旧版包名不同，首次迁移需要卸载重装。

## 架构与构建

项目提供两条相互独立的构建线：

| 构建 | Android | ABI | Gradle 任务 |
| --- | --- | --- | --- |
| ARM32 | 4.4+（API 19） | `armeabi-v7a` | `./gradlew :app:assembleArm32Release` |
| ARM64 | 7.0+（API 24） | `arm64-v8a` | `./gradlew :app:assembleArm64Release` |

ARM32 使用 OkHttp 3.12、Conscrypt 和兼容播放器；ARM64 使用 OkHttp 4、较新的 Media3 和 ARM64 播放器依赖。每个 APK 只包含对应 ABI 的 native 运行库。正式构建优先使用 GitHub Actions，工作流会检查包名、最低系统版本、ABI、签名和网页遥控资源。

## 网页遥控器和开发者工具

电视主界面的遥控器入口使用固定端口 `18080` 启动局域网网页服务，二维码包含随机令牌。手机扫描后可以发送方向键、播放、音量和文字输入命令；开发者界面可查看页面、焦点、播放器、事件和日志，并配合 `tools/nexaview_cli.py` 执行手动控制、smoke 测试、JSON 回放和诊断快照。仅在可信局域网使用，结束后请停止服务。

## 项目来源与许可证

NexaView 是独立维护的下游项目，保留历史来源说明以便追踪代码和资源的继承关系。早期实现参考了 [cat3399/blbl](https://github.com/cat3399/blbl) 以及其他公开项目；这不表示项目之间存在官方合作、背书或统一授权。具体来源和第三方组件见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。

MTGA-Legacy 明确标注的原创贡献适用 [LICENSE-MTGA-ORIGINAL.md](LICENSE-MTGA-ORIGINAL.md) 中的 MIT 许可。继承代码、图片、播放器和其他依赖仍受各自版权与许可证约束，重新分发时请保留相应许可文本。

应用内“设置 → 关于应用 → 来源与许可证”提供同样的简要说明。

## 免责声明

1. NexaView 是非官方第三方客户端，与相关视频平台、其运营方和账号体系没有隶属关系。
2. 网络接口、登录流程、视频地址和平台规则由第三方服务决定，可能随时变化；项目不保证所有功能持续可用。
3. 用户应遵守所在地法律、平台服务条款、内容版权要求和开源许可证。
4. 不保证所有设备、系统版本、网络环境、视频内容或播放器内核都能正常工作，测试版尤其可能存在问题。
5. 用户应自行保管账号、Cookie、二维码令牌和导出的日志；分享日志前请先删除个人信息。

## 反馈

提交问题时请附上 NexaView 版本、Android 版本、设备型号、网络环境、复现步骤和脱敏后的日志。不要上传 Cookie、登录二维码或完整账号信息。
