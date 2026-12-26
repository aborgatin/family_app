#!/usr/bin/env -S python3 -I
"""Ends (notifying Claude) once a subagent's tool call has had no result for 6 minutes, and names each
such agent and its command. A call can wait for an approval nobody gives, or for a condition that
never comes; the agent then does nothing until somebody looks (416 minutes, once).

    watch-stalls.py [minutes]    # run it in the background; start it again after it fires

Reads this session's subagent transcripts every 30 seconds. An agent that ended or was stopped has a
result for each of its calls, so a call without one is still going.

Self-test: watch-stalls-test.sh
"""
import glob
import json
import os
import sys
import time
from datetime import datetime

limit = float(sys.argv[1]) if len(sys.argv) > 1 else 6
poll = float(os.environ.get("STALL_POLL", 30))
config = os.environ.get("CLAUDE_CONFIG_DIR") or os.path.expanduser("~/.claude")
session = os.environ.get("CLAUDE_CODE_SESSION_ID")
if not session:
    sys.exit("watch-stalls.py: no CLAUDE_CODE_SESSION_ID: run it from Claude Code's Bash tool.")


def open_calls(transcript):
    """The tool calls without a result: (when it was made, the tool, its input) each."""
    calls = {}
    with open(transcript, errors="replace") as lines:
        for line in lines:
            try:
                entry = json.loads(line)
            except ValueError:
                continue  # the last line, half written
            if entry.get("type") not in ("assistant", "user"):
                continue  # such as a copy of what was sent to the API
            content = (entry.get("message") or {}).get("content")
            for block in content if isinstance(content, list) else []:
                if block.get("type") == "tool_use":
                    made = datetime.fromisoformat(entry["timestamp"].replace("Z", "+00:00"))
                    calls[block["id"]] = (made.timestamp(), block["name"], block["input"])
                elif block.get("type") == "tool_result":
                    calls.pop(block["tool_use_id"], None)
    return list(calls.values())


def described(transcript):
    try:
        with open(transcript[: -len(".jsonl")] + ".meta.json") as meta:
            return json.load(meta).get("description", "")
    except (OSError, ValueError):
        return ""


seen = {}  # transcript: (its size, its open calls), so that only what grew is read again
while True:
    stalled = []
    for transcript in glob.glob(f"{config}/projects/*/{session}/subagents/**/agent-*.jsonl", recursive=True):
        size = os.path.getsize(transcript)
        if seen.get(transcript, (None,))[0] != size:
            seen[transcript] = (size, open_calls(transcript))
        for made, tool, given in seen[transcript][1]:
            minutes = (time.time() - made) / 60
            if minutes >= limit:
                agent = os.path.basename(transcript)[len("agent-") : -len(".jsonl")]
                command = " ".join(str(given.get("command") or json.dumps(given, ensure_ascii=False)).split())
                stalled.append(
                    f'STALLED {agent} "{described(transcript)}": {tool}, no result for {minutes:.0f} min: {command[:400]}'
                )
    if stalled:
        print("\n".join(stalled))
        break
    time.sleep(poll)
