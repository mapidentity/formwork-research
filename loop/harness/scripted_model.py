#!/usr/bin/python3 -I
"""A scripted stand-in for the model, for targeted tests of the apparatus (not trials).

    scripted_model.py --port 8089 --script FILE --log FILE

Serves the OpenAI chat-completions API that Pi's provider uses, streaming. Each response is the
next step of the script in FILE (JSON: {"name": ..., "steps": [...]}), chosen by how many
assistant messages the request already holds, so a run replays the same way every time. A step
is {"say": TEXT} (the turn ends), {"tool": NAME, "args": {...}} (one tool call), or both
({"say": ..., "tool": ...}: text, then the call). After the last step every response ends the
turn with "Done.". The script is read again on every request, so a new script needs no restart.

GET /scripted answers {"scripted": true}: the harness refuses to start a trial while it does,
and refuses a scripted run while it does not. Nothing here contacts any other service."""
import json, sys, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

ARGS = dict(zip(sys.argv[1::2], sys.argv[2::2]))
PORT, SCRIPT, LOG = int(ARGS.get("--port", "8089")), ARGS["--script"], ARGS["--log"]


def log(entry):
    with open(LOG, "a") as f:
        f.write(json.dumps(dict(entry, t=time.time())) + "\n")


def chunk(delta=None, finish=None, usage=None):
    c = {"id": "scripted", "object": "chat.completion.chunk", "created": int(time.time()),
         "model": "scripted", "choices": [] if usage else [{"index": 0, "delta": delta or {}, "finish_reason": finish}]}
    if usage:
        c["usage"] = usage
    return "data: " + json.dumps(c) + "\n\n"


class Handler(BaseHTTPRequestHandler):
    def log_message(self, *a):
        pass

    def do_GET(self):
        body = json.dumps({"scripted": True, "script": json.load(open(SCRIPT)).get("name")}).encode()
        self.send_response(200 if self.path.startswith("/scripted") else 404)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_POST(self):
        req = json.loads(self.rfile.read(int(self.headers.get("Content-Length", 0))) or b"{}")
        script = json.load(open(SCRIPT))
        steps = script.get("steps", [])
        k = sum(1 for m in req.get("messages", []) if m.get("role") == "assistant")
        step = steps[k] if k < len(steps) else {"say": "Done."}
        log({"script": script.get("name"), "step": k, "of": len(steps), "tool": step.get("tool"),
             "messages": len(req.get("messages", []))})
        if step.get("delay"):
            time.sleep(float(step["delay"]))
        out = [chunk({"role": "assistant", "content": ""})]
        if step.get("say"):
            out.append(chunk({"content": step["say"]}))
        if step.get("tool"):
            out.append(chunk({"tool_calls": [{"index": 0, "id": "call_%d" % k, "type": "function",
                                              "function": {"name": step["tool"], "arguments": json.dumps(step.get("args", {}))}}]}))
            out.append(chunk(finish="tool_calls"))
        else:
            out.append(chunk(finish="stop"))
        out.append(chunk(usage={"prompt_tokens": 100, "completion_tokens": 10, "total_tokens": 110}))
        out.append("data: [DONE]\n\n")
        body = "".join(out).encode()
        self.send_response(200)
        self.send_header("Content-Type", "text/event-stream")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)


if __name__ == "__main__":
    ThreadingHTTPServer(("127.0.0.1", PORT), Handler).serve_forever()
