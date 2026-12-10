#!/usr/bin/env python3
"""A stand-in for the phone's Remote server, for looking at the browser page on a PC (screenshots, layout).
Serves a web folder and fakes /auth/*, /status, /camera/list and the control routes. Pairing code 123456, password
'hunter22'. No video stream (the picture area stays empty). Usage: mock_server.py <web-folder> [port] [--signed-in]
"""
import json
import sys
from http.server import BaseHTTPRequestHandler, HTTPServer
from pathlib import Path

ROOT = Path(sys.argv[1]).resolve()
PORT = int(sys.argv[2]) if len(sys.argv) > 2 and sys.argv[2].isdigit() else 8099
SIGNED_IN = "--signed-in" in sys.argv
STATE = {"rec": "--recording" in sys.argv, "paused": False, "torch": False, "zoom": 1.0}
MIME = {".html": "text/html", ".js": "application/javascript", ".css": "text/css", ".png": "image/png",
        ".jpg": "image/jpeg", ".webp": "image/webp", ".ttf": "font/ttf"}


class H(BaseHTTPRequestHandler):
    def log_message(self, *a):
        pass

    def send(self, code, body, ctype="application/json", headers=None):
        data = body if isinstance(body, bytes) else json.dumps(body).encode()
        self.send_response(code)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(len(data)))
        for k, v in (headers or {}).items():
            self.send_header(k, v)
        self.end_headers()
        self.wfile.write(data)

    def authed(self):
        return SIGNED_IN or "jc_remote=ok" in (self.headers.get("Cookie") or "")

    def do_GET(self):
        p = self.path.split("?")[0]
        if p == "/auth/check":
            return self.send(200, {"authEnabled": True, "authenticated": self.authed(), "tokenValid": self.authed(),
                                   "trusted": False, "hasPassword": True})
        if p == "/status":
            if not self.authed():
                return self.send(401, {"error": "locked"})
            return self.send(200, {
                "isRecording": STATE["rec"], "isPaused": STATE["paused"], "torchState": STATE["torch"],
                "batteryDetails": {"percent": 74, "status": "Discharging"}, "storage": "61% (78.0/128.0 GB)",
                "memoryUsage": "58% (3.4/5.8 GB)", "activeConnections": 1, "uptimeSeconds": 4032,
                "uptimeDetails": {"formatted": "1h 7m"}, "networkType": "Wi-Fi", "totalDataTransferredMb": 212,
                "zoomRatio": STATE["zoom"], "zoomRatioMax": 8})
        if p == "/camera/list":
            if not self.authed():
                return self.send(401, {"error": "locked"})
            return self.send(200, {"lenses": [
                {"id": "0", "facing": "back", "kind": "wide", "switchable": True, "active": True},
                {"id": "2", "facing": "back", "kind": "ultra", "switchable": False, "active": False},
                {"id": "3", "facing": "back", "kind": "tele", "switchable": False, "active": False},
                {"id": "1", "facing": "front", "kind": "front", "switchable": True, "active": False}]})
        f = ROOT / ("index.html" if p == "/" else p.lstrip("/"))
        if f.is_file() and ROOT in f.resolve().parents or f == ROOT / "index.html":
            return self.send(200, f.read_bytes(), MIME.get(f.suffix, "application/octet-stream"))
        self.send(404, b"404", "text/plain")

    def do_POST(self):
        n = int(self.headers.get("Content-Length") or 0)
        body = json.loads(self.rfile.read(n) or b"{}")
        p = self.path
        if p == "/auth/login":
            ok = body.get("password") == ("hunter22" if body.get("mode") == "password" else "123456")
            if ok:
                return self.send(200, {"success": True}, headers={"Set-Cookie": "jc_remote=ok; Path=/; Max-Age=2592000"})
            return self.send(401, {"success": False})
        if p == "/recording/toggle":
            STATE["rec"] = not STATE["rec"]
            STATE["paused"] = False
        elif p == "/recording/pause":
            STATE["paused"] = True
        elif p == "/recording/resume":
            STATE["paused"] = False
        elif p == "/torch/toggle":
            STATE["torch"] = not STATE["torch"]
        elif p == "/config/zoom":
            STATE["zoom"] = body.get("ratio", 1.0)
        self.send(200, {"status": "success"})


HTTPServer(("127.0.0.1", PORT), H).serve_forever()
