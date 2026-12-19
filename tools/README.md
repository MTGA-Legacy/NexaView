# NexaView 开发者 CLI

先在电视端打开网页遥控器并扫描二维码，再把二维码里的完整 URL 传给 CLI：

    python3 tools/nexaview_cli.py --url 'http://电视地址:18080/remote?token=二维码令牌' smoke
    python3 tools/nexaview_cli.py --url 'http://电视地址:18080/remote?token=二维码令牌' overview
    python3 tools/nexaview_cli.py --url 'http://电视地址:18080/remote?token=二维码令牌' page

开启设置中的“局域网开发者调试”后，可直接使用 `http://电视地址:18080`，无需二维码令牌。关闭该设置时仍必须使用二维码 URL。

常用诊断命令：

- status：检查服务是否仍在运行。
- overview、focus、player：读取概览、焦点和播放器状态。
- page：读取当前 Activity 的语义 View 树（控件类型、资源 id、文本、焦点、可见性、尺寸和子节点），用于节点式自动化。
- events --after 0：读取事件流。
- logs --limit 120：读取最近日志。
- snapshot /tmp/nexaview.json：保存页面树、播放器、焦点、事件和日志。

## 自动测试与回放

smoke 只执行诊断动作，不改变当前页面。回放 JSON 步骤文件：

    {"name":"search-navigation","steps":[{"action":"debug_action","value":"diagnostic_ping"},{"action":"key","value":"home"},{"sleep":0.5},{"action":"key","value":"down"}]}

所有命令都可以追加 --json，便于脚本或 Codex 读取。CLI 只允许固定按键、文字输入、提交和诊断动作，不提供任意代码执行。
