#!/usr/bin/env python3
"""Bridge Claude Code hooks to HANTER's Android agent-alert channel.

Configure this script for Claude Code's PermissionRequest, Notification, PreCompact,
and Stop events in ~/.claude/settings.json or .claude/settings.json. It reads the
hook JSON from stdin and answers with a terminalSequence, so Claude Code itself
writes the OSC notification through its terminal (including tmux passthrough).
No shell stdout from a hook is written to the terminal.
"""

import json
import sys
import unicodedata


def clean(value, limit):
    if not isinstance(value, str):
        return ""
    out = []
    pending_space = False
    for ch in value:
        if ch.isspace():
            if out:
                pending_space = True
            continue
        if unicodedata.category(ch) in {"Cc", "Cf", "Cs", "Co", "Cn"}:
            continue
        if pending_space:
            out.append(" ")
            pending_space = False
        out.append(ch)
        if len(out) >= limit:
            break
    return "".join(out).strip()


def first(data, *keys):
    for key in keys:
        value = data.get(key)
        if isinstance(value, str) and value.strip():
            return value
    return ""


def reason_for(event, data):
    if event == "PermissionRequest":
        tool = clean(data.get("tool_name"), 40) or "Tool"
        args = data.get("tool_input")
        detail = ""
        if isinstance(args, dict):
            detail = first(args, "description", "command", "file_path", "path", "url", "prompt", "query")
        return clean(f"{tool}: {detail}" if detail else tool, 260)
    if event == "Notification":
        return clean(first(data, "message", "title") or "Claude Code needs your attention.", 260)
    if event == "PreCompact":
        trigger = clean(data.get("trigger"), 20) or "automatic"
        instructions = clean(data.get("custom_instructions"), 180)
        return clean(f"{trigger} context compaction" + (f": {instructions}" if instructions else ""), 260)
    if event == "Stop":
        message = first(data, "last_assistant_message", "stop_reason")
        return clean(message, 260) or "Claude finished responding."
    return ""


def main():
    try:
        data = json.loads(sys.stdin.buffer.read().decode("utf-8"))
    except Exception:
        return 0
    event = data.get("hook_event_name")
    if event not in {"PermissionRequest", "Notification", "PreCompact", "Stop"}:
        return 0
    # Avoid reporting a completed turn while Claude is already continuing to handle a Stop hook.
    if event == "Stop" and data.get("stop_hook_active") is True:
        return 0
    title = "Claude Code · " + event
    reason = reason_for(event, data).replace(";", ",")
    sequence = "\x1b]777;notify;" + title + ";" + reason + "\x07"
    sys.stdout.buffer.write(json.dumps({"terminalSequence": sequence}, ensure_ascii=False).encode("utf-8"))
    sys.stdout.buffer.write(b"\n")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
