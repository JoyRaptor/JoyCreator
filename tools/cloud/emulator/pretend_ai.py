"""A pretend AI service for emulator checks: no key, no real model. It speaks the OpenAI-style streaming chat API that
Joybot uses, on 127.0.0.1 (the app reaches it through `adb reverse`), and answers from a script.

pretend_ai.py <port> <turns.json> <work dir>
A turn: {"text": "..."} and/or {"calls": [{"name": ..., "args": {...}}]}; "holdFor": "<flag>" makes it write
<flag>.waiting in the work dir and wait (sending a word now and then, up to 3 minutes) until the file <flag> appears.
Misbehaving on purpose: "body": "<html>" with "status": 502 (and "type") answers with that code and text; "delay": n waits
n seconds in silence first; "drop": true sends the text and hangs up without ending the reply; "text": "" is an empty answer;
"pieces": [...] sends the text in these pieces, one a second.
Every chat request is saved as req_<n>.json; "finished" is written when the last turn has been sent."""
import json, os, sys, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

port, turns, work = int(sys.argv[1]), json.load(open(sys.argv[2])), sys.argv[3]
seen = [0]


class H(BaseHTTPRequestHandler):
    def log_message(self, *a):
        pass

    def refuse(self):
        body = b'{"error":{"message":"not served by the pretend service"}}'
        self.send_response(404)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    do_GET = refuse

    def do_POST(self):
        raw = self.rfile.read(int(self.headers.get("Content-Length") or 0))
        try:
            body = json.loads(raw)
        except ValueError:
            body = None
        if not isinstance(body, dict) or "messages" not in body:
            return self.refuse()
        seen[0] += 1
        n = seen[0]
        with open(os.path.join(work, "req_%02d.json" % n), "wb") as f:
            f.write(raw)
        turn = turns[n - 1] if n <= len(turns) else {"text": "(no more turns)"}
        calls = turn.get("calls", [])
        if turn.get("delay"):
            time.sleep(turn["delay"])
        if "body" in turn:
            b = turn["body"].encode()
            self.send_response(turn.get("status", 200))
            self.send_header("Content-Type", turn.get("type", "text/html"))
            self.send_header("Content-Length", str(len(b)))
            self.end_headers()
            self.wfile.write(b)
            self.wfile.flush()
            return self.last(n)
        stream = bool(body.get("stream"))
        self.send_response(200)
        self.send_header("Content-Type", "text/event-stream" if stream else "application/json")
        self.end_headers()

        def chunk(delta, finish=None):
            if stream:
                self.wfile.write(("data: " + json.dumps({"model": "pretend", "choices": [
                    {"index": 0, "delta": delta, "finish_reason": finish}]}) + "\n\n").encode())
                self.wfile.flush()

        flag = turn.get("holdFor")
        if flag:
            open(os.path.join(work, flag + ".waiting"), "w").close()
            for i in range(180):
                if os.path.exists(os.path.join(work, flag)):
                    break
                if i % 15 == 0:
                    chunk({"content": "One moment. "})
                time.sleep(1)
        finish = "tool_calls" if calls else "stop"
        tool_calls = [{"index": i, "id": "call_%d_%d" % (n, i), "type": "function",
                       "function": {"name": c["name"], "arguments": json.dumps(c.get("args", {}))}}
                      for i, c in enumerate(calls)]
        if stream:
            for piece in turn.get("pieces", []):
                chunk({"content": piece})
                time.sleep(1)
            if turn.get("text"):
                chunk({"content": turn["text"]})
            if turn.get("drop"):
                return self.last(n)
            for t in tool_calls:
                chunk({"tool_calls": [t]})
            chunk({}, finish)
            self.wfile.write(b"data: [DONE]\n\n")
        else:
            m = {"role": "assistant", "content": turn.get("text", "")}
            if tool_calls:
                m["tool_calls"] = tool_calls
            self.wfile.write(json.dumps({"model": "pretend", "choices": [
                {"index": 0, "message": m, "finish_reason": finish}]}).encode())
        self.wfile.flush()
        self.last(n)

    def last(self, n):
        if n >= len(turns):
            open(os.path.join(work, "finished"), "w").close()


ThreadingHTTPServer(("127.0.0.1", port), H).serve_forever()
