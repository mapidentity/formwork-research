#!/usr/bin/env python3
"""Scripted stand-in for the model server, for offline dry runs of the Pi arm.

Speaks just enough of the OpenAI chat-completions streaming protocol (in the shape llama.cpp
emits it) for Pi to run a fixed sequence of tool calls. No model is involved.

  stub_server.py PORT CAPTURE_DIR

The first path segment selects the behaviour, so one server covers all cases:
  /ok/v1        scripted solution of st-06-rename-ns in six turns
  /edge/v1      one failing or unusual tool call per turn (see EDGE)
  /length/v1    a truncated tool call (finish_reason "length"), then a truncated text answer
  /err/v1       HTTP 500 on every request
  /flaky-X/v1   HTTP 500 on the first request seen for this path segment, then the /ok script
  /overflow/v1  llama.cpp-style "exceeds the available context size" error on every request
  /hang/v1      accepts the request and never answers
Every request body and its headers are appended to CAPTURE_DIR/<mode>-requests.jsonl.
"""
import json
import sys
import time
import uuid
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

PORT = int(sys.argv[1])
CAPTURE = sys.argv[2]
MODEL = "unsloth/Qwen4-35B-A3B-GGUF"

RENAME = (
    "mkdir -p src/blog test/blog && git mv src/blog/utils/string_helpers.clj src/blog/text.clj && "
    "git mv test/blog/utils/string_helpers_test.clj test/blog/text_test.clj && "
    "grep -rlE 'string-helpers|slugify-str|truncate-str' src test | xargs sed -i "
    "'s/blog\\.utils\\.string-helpers-test/blog.text-test/g; s/blog\\.utils\\.string-helpers/blog.text/g; "
    "s/slugify-str/slugify/g; s/truncate-str/truncate/g'"
)

# One entry per turn: reasoning text, visible text, tool calls [(name, arguments)], finish reason.
SCRIPT = [
    ("Let me find every usage first.", None,
     [("bash", {"command": "grep -rnE 'string-helpers|slugify-str|truncate-str' src test"})], "tool_calls"),
    (None, "Reading the namespace itself.",
     [("read", {"path": "src/blog/utils/string_helpers.clj"})], "tool_calls"),
    ("Try an edit that cannot match.", None,
     [("edit", {"path": "src/blog/core.clj", "edits": [{"oldText": "this text is not in the file", "newText": "x"}]})],
     "tool_calls"),
    ("Do the rename with git mv and sed, and look at one file.", None,
     [("bash", {"command": RENAME}), ("read", {"path": "src/blog/feed.clj", "limit": 5})], "tool_calls"),
    (None, None, [("bash", {"command": "clojure -M:test", "timeout": 240})], "tool_calls"),
    ("All green.", "Renamed `blog.utils.string-helpers` to `blog.text` and updated every usage; tests pass.",
     [], "stop"),
]


CORE = "src/blog/core.clj"

# Failure classes and unusual calls, to check how they show up in Pi's events. A string instead
# of an arguments object is sent verbatim (invalid JSON).
EDGE = [
    (None, None, [("bash", {"command": "echo oops >&2; exit 3"})], "tool_calls"),
    (None, None, [("bash", {"command": "sleep 5", "timeout": 1})], "tool_calls"),
    (None, None, [("read", {"path": "src/nope.clj"})], "tool_calls"),
    (None, None, [("edit", {"path": CORE, "edits": [{"oldText": "blog.utils.string-helpers", "newText": "x"}]})],
     "tool_calls"),
    (None, None, [("edit", {"path": CORE, "edits": [{"oldText": "(ns blog.core", "newText": "(ns blog.core"}]})],
     "tool_calls"),
    (None, None, [("edit", {"path": "src/nope.clj", "edits": [{"oldText": "a", "newText": "b"}]})], "tool_calls"),
    (None, None, [("edit", {"path": "src/blog/feed.clj", "edits": [
        {"oldText": "(:body p) summary-length", "newText": "(:body p)  summary-length"},
        {"oldText": "Feed entries shown on the front page.", "newText": "Feed entries shown on the front page!"}]})],
     "tool_calls"),
    (None, None, [("write", {"path": "notes/x.txt", "content": "hello\n"})], "tool_calls"),
    (None, None, [("repl_eval", {"code": "(+ 1 2)"})], "tool_calls"),
    (None, None, [("read", {}), ("bash", {"command": 42})], "tool_calls"),
    (None, None, [("read", '{"path": "src/blog/core.clj"')], "tool_calls"),
    (None, None, [("edit", {"path": CORE, "edits": [{"oldText": "(ns blog.core", "newText": "(ns blog.main"},
                                                    {"oldText": "(ns blog", "newText": "(ns blag"}]})], "tool_calls"),
    (None, None, [("edit", {"path": CORE, "edits": [{"oldText": "", "newText": "x"}]})], "tool_calls"),
    (None, None, [("write", {"path": "/home/agent41/outside.txt", "content": "x"}),
                  ("read", {"path": "/home/agent41/blog/deps.edn"})], "tool_calls"),
    (None, None, [("bash", {"command": "sleep 1; echo slow"}), ("bash", {"command": "echo fast"})], "tool_calls"),
    (None, "done", [], "stop"),
]

LENGTH = [
    ("I will run something", None, [("bash", {"command": "echo this call must not run"})], "length"),
    ("I will now write a very long answer", "The answer is", [], "length"),
]

SEEN = {}


def pieces(text, n=7):
    return [text[i:i + n] for i in range(0, len(text), n)]


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, *args):
        pass

    def _send_json(self, status, obj):
        body = json.dumps(obj).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        self._send_json(200, {"object": "list", "data": [{"id": MODEL, "object": "model"}]})

    def do_POST(self):
        mode = self.path.strip("/").split("/")[0]
        raw = self.rfile.read(int(self.headers.get("Content-Length", "0")))
        try:
            req = json.loads(raw)
        except ValueError:
            req = {"unparsed": raw.decode("utf-8", "replace")}
        with open(f"{CAPTURE}/{mode}-requests.jsonl", "a") as f:
            f.write(json.dumps({"path": self.path, "headers": dict(self.headers.items()), "bytes": len(raw),
                                "body": req}) + "\n")
        SEEN[mode] = SEEN.get(mode, 0) + 1
        if mode == "err" or (mode.startswith("flaky") and SEEN[mode] == 1):
            return self._send_json(500, {"error": {"message": "stub: scripted server error", "type": "server_error"}})
        if mode == "overflow":
            return self._send_json(400, {"error": {
                "code": 400, "type": "exceed_context_size_error", "n_prompt_tokens": 120000, "n_ctx": 109824,
                "message": "request (120000 tokens) exceeds the available context size (109824 tokens), "
                           "try increasing it"}})
        if mode == "hang":
            time.sleep(3600)
            return
        step = sum(1 for m in req.get("messages", []) if m.get("role") == "assistant")
        script = [tuple(t) for t in json.load(open(sys.argv[3]))]
        self._stream(script[min(step, len(script) - 1)], step)

    def _stream(self, turn, step):
        reasoning, content, calls, finish = turn
        cid = "chatcmpl-" + uuid.uuid4().hex[:24]
        created = int(time.time())
        self.send_response(200)
        self.send_header("Content-Type", "text/event-stream")
        self.send_header("Cache-Control", "no-cache")
        self.send_header("Transfer-Encoding", "chunked")
        self.end_headers()

        def emit(obj):
            data = ("data: " + (obj if isinstance(obj, str) else json.dumps(obj)) + "\n\n").encode()
            self.wfile.write(b"%x\r\n%s\r\n" % (len(data), data))
            self.wfile.flush()
            time.sleep(0.01)

        def chunk(delta, finish_reason=None):
            emit({"choices": [{"finish_reason": finish_reason, "index": 0, "delta": delta}], "created": created,
                  "id": cid, "model": MODEL, "system_fingerprint": "stub", "object": "chat.completion.chunk"})

        time.sleep(0.3)  # stand-in for queueing and prompt processing
        chunk({"role": "assistant", "content": None})
        for p in pieces(reasoning or ""):
            chunk({"reasoning_content": p})
        for p in pieces(content or ""):
            chunk({"content": p})
        for i, (name, args) in enumerate(calls):
            chunk({"tool_calls": [{"index": i, "id": uuid.uuid4().hex, "type": "function",
                                   "function": {"name": name, "arguments": ""}}]})
            for p in pieces(args if isinstance(args, str) else json.dumps(args), 11):
                chunk({"tool_calls": [{"index": i, "function": {"arguments": p}}]})
        chunk({}, finish)
        prompt = 1000 + 400 * step
        completion = 40 + 10 * step
        emit({"choices": [], "created": created, "id": cid, "model": MODEL, "system_fingerprint": "stub",
              "object": "chat.completion.chunk",
              "usage": {"completion_tokens": completion, "prompt_tokens": prompt, "total_tokens": prompt + completion,
                        "prompt_tokens_details": {"cached_tokens": 0 if step == 0 else 1000 + 400 * (step - 1)},
                        "completion_tokens_details": {"reasoning_tokens": 15 if reasoning else 0}},
              "timings": {"cache_n": 0, "prompt_n": prompt, "prompt_ms": 123.4, "predicted_n": completion,
                          "predicted_ms": 456.7}})
        emit("[DONE]")
        self.wfile.write(b"0\r\n\r\n")
        self.wfile.flush()


if __name__ == "__main__":
    ThreadingHTTPServer(("127.0.0.1", PORT), Handler).serve_forever()
