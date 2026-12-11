#!/usr/bin/env python3
"""Behavioural measurements from traces, per configuration (pooled over the given experiments).

  python3 scripts/behaviour.py EXP:CONFIG[,EXP:CONFIG…] [more groups…]

Each argument is one group (a comma-separated list is pooled). Output per group:
  exploration   turns and calls before the first change to a file
  redundancy    calls repeated with identical arguments while no file had changed in between;
                reads of a file the agent itself had just written in full
  test runs     how they were started; how many were piped through head/tail; re-runs without a change
  verification  runs that ended without a passing test run after their last change; turns after
                the last passing run; visible tests green but hidden tests failing
  context       largest prompt, characters of tool results by kind
  invalid calls calls rejected by the harness (unknown tool, malformed arguments), failed edits

"File change" = successful edit/write/form tool, or a shell command that looks like it writes
(redirection, sed -i, tee, heredoc into a file, mv/cp/rm, python/perl one-liners, git checkout/stash/apply).
"""
import collections, json, os, re, sys

TEST_CMD = re.compile(r"(?:^|[\s;&|(])(?:clojure|clj)\s+-[MX]:\S*test|bb\s+test\b")
PASS = re.compile(r"0 failures, 0 errors|assertions: all passed\.|: all \d+ pass \(")
FAILS = re.compile(r"[1-9]\d* failures|[1-9]\d* errors|FAIL in|ERROR in")
WRITES = re.compile(r"(?<![0-9&])>{1,2}\s*[^&\s]|\bsed\s+(?:-[a-zA-Z]*\s+)*-i|\btee\b|\b(?:mv|cp|rm|patch|touch|mkdir)\s|\bgit\s+(?:checkout|stash|apply|restore|reset)\b|\b(?:python3?|perl)\b.*(?:open\(|-i\b|-pi\b|write)", re.S)
DEVNULL = re.compile(r"[0-9]?>{1,2}\s*/dev/null|2>&1")
EDIT_TOOLS = {"edit", "write", "clj_replace_form", "clj_insert_form", "file_edit", "file_write", "clojure_edit", "clojure_edit_replace_sexp"}
TEST_TOOLS = {"clj_test"}
READ_TOOLS = {"read", "read_file", "clj_outline"}

def load(spec):
    exp, cfg = spec.split(":")
    root = f"/workspace/results/{exp}"
    runs = {}
    for line in open(f"{root}/runs.jsonl"):
        r = json.loads(line)
        if r["config"] == cfg:
            runs[(r["task"], r["rep"])] = r
    out = []
    for (task, rep), r in sorted(runs.items()):
        f = f"{root}/{cfg}/{task}/r{rep}/trace.jsonl"
        if os.path.exists(f):
            out.append((r, [json.loads(l) for l in open(f) if l.strip()]))
    return out

def is_change(e):
    name = e.get("name"); meta = e.get("meta") or {}
    if name in EDIT_TOOLS:
        return not e.get("error?")
    if name == "bash":
        cmd = DEVNULL.sub("", str((e.get("args") or {}).get("command", "")))
        st = meta.get("check-status")
        if st:                       # configurations with checks know exactly
            return True
        return bool(WRITES.search(cmd))
    return False

def kind(e):
    name = e.get("name"); cmd = str((e.get("args") or {}).get("command", ""))
    if name in TEST_TOOLS or (name == "bash" and TEST_CMD.search(cmd)): return "test run"
    if name in READ_TOOLS: return "read"
    if name in EDIT_TOOLS: return "edit/write"
    if name == "bash" and re.match(r"\s*(?:cat|sed -n|head|tail|grep|rg|ls|find|wc|tree|awk)\b", cmd): return "shell look"
    if name in ("clj_eval", "clojure_eval"): return "eval"
    if name == "bash": return "shell other"
    return name or "?"

def mean(xs): return sum(xs) / len(xs) if xs else 0.0
def med(xs):
    xs = sorted(xs)
    return xs[len(xs) // 2] if xs else 0

for group in sys.argv[1:]:
    data = []
    for spec in group.split(","):
        data += load(spec)
    n = len(data)
    if not n:
        print(f"\n== {group}: no runs"); continue
    S = collections.defaultdict(list); C = collections.Counter(); chars = collections.Counter()
    for r, ev in data:
        tools = [e for e in ev if e.get("type") == "tool"]
        turns = r["totals"].get("turns") or 0
        version = 0; seen = {}; first_change_turn = None; calls_before = collections.Counter()
        last_change_i = -1; last_pass_i = -1; last_pass_turn = None; last_visible = None
        rep_calls = 0; rep_reads = 0; rep_tests = 0; read_after_write = 0; piped = 0; tests = 0
        last_written = {}
        for i, e in enumerate(tools):
            k = kind(e); a = e.get("args") or {}
            res = str(e.get("result"))
            chars[k] += len(res)
            key = (e.get("name"), json.dumps(a, sort_keys=True))
            if k != "edit/write":
                if seen.get(key) == version:
                    rep_calls += 1
                    if k == "read": rep_reads += 1
                    if k == "test run": rep_tests += 1
                seen[key] = version
            if k == "read":
                p = a.get("path")
                if last_written.get(p) == version and not a.get("offset") and not a.get("limit"):
                    read_after_write += 1
            if k == "test run":
                tests += 1
                cmd = str(a.get("command", ""))
                if re.search(r"\|\s*(?:tail|head)\b", cmd): piped += 1
                if PASS.search(res) and not FAILS.search(res):
                    last_pass_i = i; last_pass_turn = e.get("turn"); last_visible = True
                elif FAILS.search(res):
                    last_visible = False
            v = (e.get("meta") or {}).get("verify")
            if v:
                if v.get("status") == "pass": last_pass_i = i; last_pass_turn = e.get("turn"); last_visible = True
                elif v.get("status") in ("fail", "load-error", "timeout"): last_visible = False
            if is_change(e):
                version += 1; last_change_i = i
                if e.get("name") == "write": last_written[a.get("path")] = version
                if first_change_turn is None: first_change_turn = e.get("turn")
            elif first_change_turn is None:
                calls_before[k] += 1
        S["turns"].append(turns)
        S["explore_turns"].append((first_change_turn or turns) - 1 if first_change_turn else turns)
        S["explore_calls"].append(sum(calls_before.values()))
        S["rep_calls"].append(rep_calls); S["rep_reads"].append(rep_reads); S["rep_tests"].append(rep_tests)
        S["read_after_write"].append(read_after_write)
        S["tests"].append(tests); S["piped"].append(piped)
        S["max_prompt"].append(r["totals"].get("max-prompt-tokens") or 0)
        S["result_chars"].append(r["totals"].get("tool-result-chars") or 0)
        S["invalid"].append(sum((r["totals"].get("tool-failures") or {}).values()))
        S["failed_edits"].append(r["totals"].get("failed-edits") or 0)
        finished = r.get("outcome") == "finished"
        if finished:
            C["finished"] += 1
            if last_change_i >= 0 and last_pass_i < last_change_i:
                C["finished without a passing test run after the last change"] += 1
                if not r.get("pass"): C["… of which failed the hidden tests"] += 1
            if last_pass_turn is not None and last_pass_i > last_change_i:
                S["turns_after_green"].append(turns - last_pass_turn)
            if last_visible and last_pass_i > last_change_i and not r.get("pass"):
                C["visible tests green at the end, hidden tests fail"] += 1
        if not r.get("pass"): C["failed"] += 1
    T = sum(S["turns"])
    print(f"\n== {group}: {n} runs, {T} turns, {n - C['failed']} passed")
    print(f"  exploration: {mean(S['explore_turns']):.1f} turns before the first change (median {med(S['explore_turns'])}; {100 * sum(S['explore_turns']) / max(1, T):.0f}% of all turns), {mean(S['explore_calls']):.1f} calls")
    print(f"  redundancy: {mean(S['rep_calls']):.2f} identical repeated calls per run without a change in between ({100 * sum(S['rep_calls']) / max(1, sum(len([e for e in ev if e.get('type') == 'tool']) for _, ev in data)):.1f}% of calls): reads {mean(S['rep_reads']):.2f}, test runs {mean(S['rep_tests']):.2f}; reads of a file just written in full {mean(S['read_after_write']):.2f}")
    print(f"  test runs: {mean(S['tests']):.1f} per run; piped through head/tail {100 * sum(S['piped']) / max(1, sum(S['tests'])):.0f}%")
    print(f"  verification: finished {C['finished']}/{n}; without a passing test run after the last change {C['finished without a passing test run after the last change']} (of which failed hidden tests: {C['… of which failed the hidden tests']}); visible green but hidden fail {C['visible tests green at the end, hidden tests fail']}; turns after the last passing run: mean {mean(S['turns_after_green']):.1f}, median {med(S['turns_after_green'])}, >3 in {sum(1 for x in S['turns_after_green'] if x > 3)} runs")
    tot = sum(chars.values())
    print(f"  context: largest prompt mean {mean(S['max_prompt']):.0f} tokens (max {max(S['max_prompt'])}); tool-result characters per run {tot / n:.0f}: " + ", ".join(f"{k} {100 * v / max(1, tot):.0f}%" for k, v in chars.most_common()))
    print(f"  invalid calls: {sum(S['invalid'])} rejected by the harness in {sum(1 for x in S['invalid'] if x)} runs; failed edits {mean(S['failed_edits']):.2f} per run")
