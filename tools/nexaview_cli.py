#!/usr/bin/env python3
"""NexaView 局域网开发者 CLI。只调用电视端固定调试接口。"""
from __future__ import annotations
import argparse
import json
import os
import sys
import time
from pathlib import Path
from typing import Any
from urllib.error import HTTPError, URLError
from urllib.parse import parse_qs, urlencode, urlsplit, urlunsplit
from urllib.request import Request, urlopen
class RemoteError(RuntimeError):
    """电视端返回错误或网络不可达。"""
class RemoteClient:
    def __init__(self, remote_url: str, timeout: float = 8.0) -> None:
        parsed = urlsplit(remote_url)
        if parsed.scheme not in {"http", "https"} or not parsed.netloc: raise RemoteError("--url 必须是二维码中的 http(s) 地址")
        query = parse_qs(parsed.query); self.base = urlunsplit((parsed.scheme, parsed.netloc, "", "", "")); self.token = query.get("token", [""])[0]
        self.timeout = timeout
    def request(self, path: str, method: str = "GET", **params: Any) -> dict[str, Any]:
        query = ({"token": self.token} if self.token else {}); query.update({key: str(value) for key, value in params.items() if value is not None})
        request = Request(f"{self.base}{path}?{urlencode(query)}", method=method, headers={"Accept": "application/json"})
        try:
            with urlopen(request, timeout=self.timeout) as response: raw = response.read().decode("utf-8")
        except HTTPError as error:
            raise RemoteError(f"HTTP {error.code}: {error.read().decode('utf-8', errors='replace')}") from error
        except URLError as error: raise RemoteError(f"无法连接电视端：{error.reason}") from error
        except OSError as error: raise RemoteError(f"无法连接电视端：{error}") from error
        if not raw: return {}
        try: value = json.loads(raw)
        except json.JSONDecodeError as error: raise RemoteError(f"电视端返回了无效 JSON：{raw[:160]}") from error
        if not isinstance(value, dict): raise RemoteError("电视端返回的 JSON 不是对象")
        return value
    def status(self) -> dict[str, Any]: return self.request("/api/status")
    def overview(self) -> dict[str, Any]: return self.request("/api/debug/overview")
    def focus(self) -> dict[str, Any]: return self.request("/api/debug/focus")
    def player(self) -> dict[str, Any]: return self.request("/api/debug/player")
    def page(self) -> dict[str, Any]: return self.request("/api/debug/page")
    def node(self, node_id: str) -> dict[str, Any]: return self.request("/api/debug/node", id=node_id)
    def node_action(self, node_id: str, action: str, value: str | None = None) -> dict[str, Any]:
        return self.request("/api/debug/node/action", "POST", id=node_id, action=action, value=value)
    def events(self, after: int = 0, limit: int = 100) -> dict[str, Any]: return self.request("/api/debug/events", after=after, limit=limit)
    def logs(self, limit: int = 120) -> dict[str, Any]: return self.request("/api/debug/logs", limit=limit)
    def key(self, key: str) -> dict[str, Any]: return self.request("/api/command", "POST", key=key)
    def text(self, value: str) -> dict[str, Any]: return self.request("/api/text", "POST", text=value)
    def submit(self) -> dict[str, Any]: return self.request("/api/submit", "POST")
    def debug_action(self, action: str) -> dict[str, Any]: return self.request("/api/debug/action", "POST", action=action)
def smoke(client: RemoteClient) -> dict[str, Any]:
    """执行不改变页面的基础诊断测试。"""
    started = time.monotonic(); status = client.status(); ping = client.debug_action("diagnostic_ping"); overview = client.overview(); focus = client.focus(); player = client.player()
    checks = {"server_running": status.get("running") is True, "diagnostic_ping": ping.get("ok") is True, "overview": overview.get("ok") is True, "focus": focus.get("ok") is True, "player": player.get("ok") is True}
    return {"ok": all(checks.values()), "elapsed_ms": round((time.monotonic() - started) * 1000), "checks": checks, "status": status, "overview": overview, "focus": focus, "player": player}
def run_step(client: RemoteClient, step: dict[str, Any]) -> dict[str, Any]:
    if "sleep" in step:
        seconds = max(0.0, float(step["sleep"])); time.sleep(seconds); return {"ok": True, "sleep": seconds}
    kind = str(step.get("action", step.get("command", ""))).strip().lower(); value = step.get("value", step.get("key", ""))
    if kind in {"key", "command"}: return client.key(str(value))
    if kind == "text": return client.text(str(value))
    if kind == "submit": return client.submit()
    if kind in {"debug_action", "debug"}: return client.debug_action(str(value))
    raise RemoteError(f"未知回放动作：{kind}")
def replay(client: RemoteClient, scenario_path: Path, wait: float) -> dict[str, Any]:
    raw = json.loads(scenario_path.read_text(encoding="utf-8")); steps = raw.get("steps") if isinstance(raw, dict) else raw
    if not isinstance(steps, list): raise RemoteError("回放文件必须是步骤数组，或包含 steps 数组的对象")
    results: list[dict[str, Any]] = []
    for index, step in enumerate(steps, start=1):
        if not isinstance(step, dict): raise RemoteError(f"第 {index} 步不是 JSON 对象")
        result = run_step(client, step); results.append({"index": index, "step": step, "result": result})
        if result.get("ok") is False: return {"ok": False, "failed_step": index, "results": results}
        if wait > 0: time.sleep(wait)
    return {"ok": True, "steps": len(results), "results": results}
def snapshot(client: RemoteClient, output: Path) -> dict[str, Any]:
    data = {"captured_at_ms": round(time.time() * 1000), "status": client.status(), "overview": client.overview(), "focus": client.focus(), "page": client.page(), "player": client.player(), "events": client.events().get("events", []), "logs": client.logs().get("lines", [])}
    output.parent.mkdir(parents=True, exist_ok=True); output.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    return {"ok": True, "output": str(output), "event_count": len(data["events"]), "log_count": len(data["logs"])}
def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(description="NexaView 局域网开发者与自动测试 CLI"); parser.add_argument("--url", default=os.environ.get("NEXAVIEW_REMOTE_URL"), help="二维码中的 /remote?token=... 地址"); parser.add_argument("--timeout", type=float, default=8.0); parser.add_argument("--json", action="store_true", help="输出机器可读 JSON")
    sub = parser.add_subparsers(dest="command", required=True)
    for name in ("status", "overview", "focus", "player", "page", "smoke"): sub.add_parser(name)
    node = sub.add_parser("node", help="读取一个节点，例如 0/2/1"); node.add_argument("node_id")
    node_action = sub.add_parser("node-action", help="对节点执行固定动作"); node_action.add_argument("node_id"); node_action.add_argument("action", choices=("focus", "click", "long_click", "toggle", "set_text", "clear_text", "scroll_forward", "scroll_backward")); node_action.add_argument("value", nargs="?")
    events = sub.add_parser("events"); events.add_argument("--after", type=int, default=0); events.add_argument("--limit", type=int, default=100)
    logs = sub.add_parser("logs"); logs.add_argument("--limit", type=int, default=120)
    key = sub.add_parser("key"); key.add_argument("key", choices=("up", "down", "left", "right", "ok", "back", "home", "play", "enter", "volume_up", "volume_down", "mute"))
    text_cmd = sub.add_parser("text"); text_cmd.add_argument("value"); sub.add_parser("submit")
    action = sub.add_parser("action"); action.add_argument("value", choices=("home", "back", "refresh", "up", "down", "left", "right", "ok", "enter", "diagnostic_ping"))
    replay_cmd = sub.add_parser("replay"); replay_cmd.add_argument("file", type=Path); replay_cmd.add_argument("--wait", type=float, default=0.15)
    snap = sub.add_parser("snapshot"); snap.add_argument("output", type=Path); return parser
def execute(args: argparse.Namespace) -> dict[str, Any]:
    if not args.url: raise RemoteError("请提供 --url，或设置 NEXAVIEW_REMOTE_URL")
    client = RemoteClient(args.url, args.timeout)
    if args.command == "status": return client.status()
    if args.command == "overview": return client.overview()
    if args.command == "focus": return client.focus()
    if args.command == "player": return client.player()
    if args.command == "page": return client.page()
    if args.command == "node": return client.node(args.node_id)
    if args.command == "node-action": return client.node_action(args.node_id, args.action, args.value)
    if args.command == "events": return client.events(args.after, args.limit)
    if args.command == "logs": return client.logs(args.limit)
    if args.command == "key": return client.key(args.key)
    if args.command == "text": return client.text(args.value)
    if args.command == "submit": return client.submit()
    if args.command == "action": return client.debug_action(args.value)
    if args.command == "smoke": return smoke(client)
    if args.command == "replay": return replay(client, args.file, args.wait)
    if args.command == "snapshot": return snapshot(client, args.output)
    raise RemoteError(f"未知命令：{args.command}")
def main(argv: list[str] | None = None) -> int:
    raw_args = list(sys.argv[1:] if argv is None else argv)
    json_requested = "--json" in raw_args
    args = build_parser().parse_args([value for value in raw_args if value != "--json"])
    args.json = args.json or json_requested
    try: result = execute(args)
    except (RemoteError, OSError, ValueError, json.JSONDecodeError) as error:
        result = {"ok": False, "error": str(error)}
        if args.json: print(json.dumps(result, ensure_ascii=False))
        else: print(f"错误：{error}", file=sys.stderr)
        return 1
    print(json.dumps(result, ensure_ascii=False, indent=2)); return 0 if result.get("ok", True) else 1
if __name__ == "__main__": raise SystemExit(main())
