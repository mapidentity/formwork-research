#!/usr/bin/env python3
"""What happened inside the runs of an experiment, per configuration.

  python3 scripts/events.py EXP [--config C] [--repairs] [--failures] [--verify-notes]

Default output, per configuration:
  tools     calls per run by tool; how tests and evaluations were started
  checks    automatic repairs, files left unreadable, refused repairs, lint and nesting notes
  verify    automatic test runs by status, their time, and how often the model still ran the
            tests itself
--repairs       every automatic repair with the note the model saw (for review by a human)
--failures      every run that did not pass: outcome, turns, last assistant text
--verify-notes  every distinct verification note status with one example
"""
import collections, glob, json, os, re, sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import repo
import tracelib as TL

args = sys.argv[1:]
flags = {a for a in args if a.startswith("--") and a != "--config"}
config = None
if "--config" in args:
    i = args.index("--config"); config = args[i + 1]; del args[i:i + 2]
exp = [a for a in args if not a.startswith("--")][0]
root = f"{repo.ROOT}/results/{exp}"

runs = {}
for line in open(f"{root}/runs.jsonl"):
    r = json.loads(line)
    runs[(r["config"], r["task"], r["rep"])] = r          # latest record wins


def trace(r):
    f = f"{root}/{r['config']}/{r['task']}/r{r['rep']}/trace.jsonl"
    return [json.loads(l) for l in open(f) if l.strip()] if os.path.exists(f) else []

by_cfg = collections.defaultdict(list)
for r in runs.values():
    if config is None or r["config"] == config:
        by_cfg[r["config"]].append(r)

for cfg in sorted(by_cfg):
    rs = by_cfg[cfg]
    n = len(rs)
    tools = collections.Counter(); runs_with = collections.Counter()
    tests = collections.Counter(); evals = collections.Counter()
    checks = collections.Counter(); verify = collections.Counter(); verify_ms = []
    verify_chars = 0; own_after_verify = 0
    repairs = []; examples = {}
    repl = collections.Counter(); green_in_repl_red_fresh = 0; fresh_kind = collections.Counter()
    for r in rs:
        seen = set()
        for e in trace(r):
            if e.get("type") != "tool":
                continue
            name = e.get("name"); a = e.get("args") or {}; meta = e.get("meta") or {}
            res = str(e.get("result"))
            tools[name] += 1; seen.add(name)
            cmd = str(a.get("command", "")) if name == "bash" else ""
            if name == "bash" and TL.is_test_command(cmd): tests["bash"] += 1
            elif name == "bash" and TL.runs_code(cmd): evals["bash (clojure/bb …)"] += 1
            if name == "clj_test": tests["clj_test"] += 1
            if name in ("clj_eval", "clojure_eval"): evals[name] += 1
            if meta.get("repl"):
                repl["calls"] += 1
                if meta.get("reloaded"): repl["calls that first reloaded changed namespaces"] += 1; repl["namespaces reloaded"] += meta.get("reloaded") or 0
                if meta.get("reload-errors"): repl["reloads that failed (reported to the model)"] += 1
                if meta.get("stopped"): repl[f"stopped: {meta.get('stopped')}"] += 1
                if "REPL was restarted" in res: repl["REPL restarted (state lost, said so)"] += 1
                if meta.get("code-repaired"): repl["code repaired before evaluation"] += 1
            st = meta.get("check-status")
            for s in (st if isinstance(st, list) else [st]):
                if s: checks[f"{name}:{s}"] += 1
            if meta.get("code-repaired") and not meta.get("repl"):
                checks[f"{name}:new code repaired"] += 1       # form tools repair their `code` argument
            if "clj-kondo found" in res: checks["lint note"] += 1
            if "is indented as part of" in res: checks["nesting note"] += 1
            if "fixed automatically" in res:
                repairs.append((r["task"], r["rep"], e.get("turn"), name, res[res.find("Unbalanced delimiters"):][:600] if "Unbalanced delimiters" in res else res[-600:], meta.get("check-detail")))
            v = meta.get("verify")
            if v:
                verify[v.get("status")] += 1; verify_ms.append(v.get("ms") or 0); verify_chars += v.get("note-chars") or 0
                examples.setdefault(v.get("status"), res[res.find("Tests were run automatically"):][:500])
        for t in seen: runs_with[t] += 1
        # false confidence: the agent's last clj_test run was green, the hidden tests are not
        last_repl_test = None
        for e in trace(r):
            if e.get("type") == "tool" and e.get("name") == "clj_test":
                last_repl_test = e
        if last_repl_test is not None and not r.get("pass"):
            if TL.test_outcome(last_repl_test.get("result")) == "pass":
                green_in_repl_red_fresh += 1
                # what did the fresh JVM say? Code that no longer loads there is the signature of
                # state that only existed in the REPL; failing assertions are a gap in the visible tests
                ev = r.get("eval") or {}
                ef = f"{root}/{r['config']}/{r['task']}/r{r['rep']}/eval.txt"
                etext = open(ef, errors="replace").read() if os.path.exists(ef) else ""
                if ev.get("timed-out") or (not etext.strip() and not ev.get("summary")):
                    fresh_kind["hidden tests did not finish"] += 1
                elif re.search(r"Syntax error|Could not locate|Unable to resolve|No such var|No such namespace|CompilerException", etext) and not ev.get("summary"):
                    fresh_kind["does not load in a fresh JVM (state that only the REPL had)"] += 1
                else:
                    fresh_kind["loads, hidden assertions fail (not covered by the visible tests)"] += 1
    print(f"\n== {cfg}: {n} runs, {sum(1 for r in rs if r.get('pass'))} passed")
    print("  tools per run: " + ", ".join(f"{t} {c / n:.1f} ({runs_with[t]}/{n} runs)" for t, c in tools.most_common()))
    print("  tests started through: " + (", ".join(f"{k} {v / n:.2f}/run" for k, v in tests.most_common()) or "-"))
    print("  code run through: " + (", ".join(f"{k} {v / n:.2f}/run" for k, v in evals.most_common()) or "-"))
    if checks:
        print("  checks: " + ", ".join(f"{k} {v}" for k, v in sorted(checks.items())))
    if repl:
        print("  REPL: " + ", ".join(f"{k} {v}" for k, v in repl.most_common()) +
              f"; runs whose last clj_test run was green but whose hidden tests failed: {green_in_repl_red_fresh}"
              + (" (" + ", ".join(f"{k}: {v}" for k, v in fresh_kind.items()) + ")" if fresh_kind else ""))
    if verify:
        print(f"  verify: {sum(verify.values()) / n:.1f} automatic test runs per run ({dict(verify)}), mean {sum(verify_ms) / max(1, len(verify_ms)) / 1000:.1f} s, {verify_chars / n:.0f} note characters per run")
    if "--verify-notes" in flags:
        for k, ex in examples.items():
            print(f"  --- verify {k}:\n      " + ex.replace("\n", "\n      "))
    if "--repairs" in flags:
        for task, rep, turn, name, note, detail in repairs:
            print(f"  --- repair {task} r{rep} turn {turn} ({name}):\n      " + note.replace("\n", "\n      "))
            if detail: print("      detail: " + json.dumps(detail)[:900])
    if "--failures" in flags:
        for r in sorted(rs, key=lambda r: (r["task"], r["rep"])):
            if r.get("pass"): continue
            ev = trace(r)
            last = next((e for e in reversed(ev) if e.get("type") == "response" and e.get("content")), None)
            print(f"  --- FAIL {r['task']} r{r['rep']}: outcome {r.get('outcome')}, turns {r['totals'].get('turns')}, eval {json.dumps((r.get('eval') or {}).get('summary'))}")
            if last: print("      last text: " + str(last.get("content"))[:400].replace("\n", " "))
