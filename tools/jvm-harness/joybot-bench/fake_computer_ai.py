#!/usr/bin/env python3
"""A pretend "AI on the computer" for checking BOT-6's talk half on a real phone, no AI login needed.

It answers like `opencode serve` (the older /session routes; HTTP Basic, user "opencode", any password
unless --password is given). For each message from Joybot's chat it, like a real agent, uses Joy
Creator's tools through the phone's door (MCP over HTTP) when --door and --code are given, then answers
with what it saw. Every message it hears is printed, so the check can confirm the words arrived.

Over a USB cable:
    adb reverse tcp:4096 tcp:4096          # the phone reaches this script at localhost:4096
    adb forward tcp:7314 tcp:7314          # this script reaches the phone's door (Connect my computer)
    python -B tools/jvm-harness/joybot-bench/fake_computer_ai.py --door http://127.0.0.1:7314/mcp --code 123456

Then in Joybot's chat: "talk to OpenCode" > USB cable > send a message.
"""
import argparse
import base64
import json
import sys
import urllib.request
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

ARGS = None
SESSIONS = []
RPC = [0]


def mcp(method, params):
    RPC[0] += 1
    body = json.dumps({"jsonrpc": "2.0", "id": RPC[0], "method": method, "params": params}).encode()
    req = urllib.request.Request(ARGS.door, data=body, method="POST", headers={
        "Content-Type": "application/json", "Accept": "application/json, text/event-stream",
        "Authorization": "Bearer " + ARGS.code})
    with urllib.request.urlopen(req, timeout=20) as r:
        return json.loads(r.read().decode())


def work(text):
    """What the pretend agent does with a message: look through the door, then answer."""
    if not ARGS.door:
        return "Pretend OpenCode heard: " + text.splitlines()[-1]
    try:
        mcp("initialize", {"protocolVersion": "2025-06-18", "capabilities": {},
                           "clientInfo": {"name": "opencode", "version": "fake"}})
        res = mcp("tools/call", {"name": "where_am_i", "arguments": {}})
        seen = res.get("result", {}).get("content", [{}])[0].get("text", "")
        first = seen.strip().splitlines()[0] if seen.strip() else "(nothing)"
        return "Pretend OpenCode used Joybot's where_am_i and saw: " + first[:160]
    except Exception as e:  # the check reads this in the chat bubble
        return "Pretend OpenCode couldn't reach the door: " + type(e).__name__


class H(BaseHTTPRequestHandler):
    def log_message(self, *a):
        pass

    def send(self, code, obj=None):
        b = b"" if obj is None else json.dumps(obj).encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(b)))
        self.end_headers()
        self.wfile.write(b)

    def authed(self):
        a = self.headers.get("Authorization", "")
        if not a.startswith("Basic "):
            return ARGS.password is None
        user, _, pw = base64.b64decode(a[6:]).decode().partition(":")
        return user == "opencode" and (ARGS.password is None or pw == ARGS.password)

    def body(self):
        n = int(self.headers.get("Content-Length", "0") or 0)
        return json.loads(self.rfile.read(n).decode() or "{}")

    def do_GET(self):
        if not self.authed():
            return self.send(401)
        if self.path == "/global/health":
            print("[fake] check from", self.client_address[0], flush=True)
            return self.send(200, {"healthy": True, "version": "fake"})
        self.send(404)

    def do_POST(self):
        if not self.authed():
            return self.send(401)
        if self.path == "/session":
            SESSIONS.append("ses_%d" % len(SESSIONS))
            return self.send(200, {"id": SESSIONS[-1], "title": "Joybot"})
        if self.path.startswith("/session/") and self.path.endswith("/message"):
            text = self.body()["parts"][0]["text"]
            print("[fake] heard:", text.replace("\n", " | ")[:400], flush=True)
            said = work(text)
            print("[fake] said:", said, flush=True)
            return self.send(200, {"info": {"role": "assistant"},
                                   "parts": [{"type": "text", "text": said}]})
        if self.path.endswith("/abort"):
            print("[fake] asked to stop", flush=True)
            return self.send(200, True)
        self.send(404)


def main():
    global ARGS
    p = argparse.ArgumentParser()
    p.add_argument("--port", type=int, default=4096)
    p.add_argument("--password")
    p.add_argument("--door")
    p.add_argument("--code", default="")
    ARGS = p.parse_args()
    print("[fake] pretend OpenCode on 127.0.0.1:%d" % ARGS.port, flush=True)
    ThreadingHTTPServer(("127.0.0.1", ARGS.port), H).serve_forever()


if __name__ == "__main__":
    sys.exit(main())
