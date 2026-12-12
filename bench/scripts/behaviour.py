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
  changes       how many file changes, and how many of them went through the shell instead of the
                edit tools; thinking tokens per response (how rare is runaway reasoning)
  context       largest prompt, characters of tool results by kind
  refused calls calls rejected by the harness, by reason (malformed or unknown call; a path
                outside the project, typically a scratch file under /tmp), failed edits

"File change" = an edit/write/form tool that applied, or a shell command that changes files
outside /tmp (tracelib.shell_writes: redirections outside quoted code, sed -i, mv/cp/rm, scripts
that write; configurations with checks record changed Clojure files exactly).
"""
import collections, json, os, re, sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import repo
import tracelib as TL

EDIT_TOOLS = TL.EDIT_TOOLS
TEST_TOOLS = TL.TEST_TOOLS
READ_TOOLS = {"read", "read_file", "clj_outline"}

def load(spec):
    exp, cfg = spec.split(":")
    root = f"{repo.ROOT}/results/{exp}"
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
    return TL.changes_files(e)

def kind(e):
    name = e.get("name"); cmd = str((e.get("args") or {}).get("command", ""))
    if name in TEST_TOOLS or (name == "bash" and TL.is_test_command(cmd)): return "test run"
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
        last_written = {}; shell_change = False
        for e in ev:
            if e.get("type") == "response":
                S["think"].append((e.get("usage") or {}).get("reasoning") or 0)
                S["out"].append((e.get("usage") or {}).get("completion") or 0)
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
                outcome = TL.test_outcome(res)
                if outcome == "pass":
                    last_pass_i = i; last_pass_turn = e.get("turn"); last_visible = True
                elif outcome == "fail":
                    last_visible = False
            v = (e.get("meta") or {}).get("verify")
            if v:
                # the automatic run happens after the change it is attached to: i + 0.5
                if v.get("status") == "pass": last_pass_i = i + 0.5; last_pass_turn = e.get("turn"); last_visible = True
                elif v.get("status") in ("fail", "load-error", "timeout", "stopped"): last_visible = False
            if e.get("error?") and (e.get("meta") or {}).get("failure"):
                why = ("path outside the project (scratch file under /tmp)" if "outside the project directory" in res
                       else "malformed or unknown call" if re.search(r"(?i)missing required|unknown tool|invalid (?:argument|json)|not valid json", res)
                       else "other")
                C["refused: " + why] += 1
            if is_change(e):
                version += 1; last_change_i = i
                C["changes"] += 1
                if e.get("name") == "bash": C["changes through the shell"] += 1; shell_change = True
                if e.get("name") == "write": last_written[a.get("path")] = version
                if first_change_turn is None: first_change_turn = e.get("turn")
            elif first_change_turn is None:
                calls_before[k] += 1
        S["turns"].append(turns)
        if shell_change: C["runs with a change through the shell"] += 1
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
    th = sorted(S["think"]); q = lambda f: th[min(len(th) - 1, int(f * len(th)))] if th else 0
    big = [x for x in th if x >= 4000]
    print(f"  changes: {C['changes'] / n:.1f} per run; through the shell (redirection, sed -i, scripts) {100 * C['changes through the shell'] / max(1, C['changes']):.0f}%, in {C['runs with a change through the shell']} of {n} runs")
    print(f"  thinking per response: median {q(0.5)}, 90th percentile {q(0.9)}, 99th {q(0.99)}, largest {th[-1] if th else 0} tokens; responses with 4,000 or more: {len(big)} of {len(th)}, holding {100 * sum(big) / max(1, sum(S['out'])):.0f}% of all output tokens")
    tot = sum(chars.values())
    print(f"  context: largest prompt mean {mean(S['max_prompt']):.0f} tokens (max {max(S['max_prompt'])}); tool-result characters per run {tot / n:.0f}: " + ", ".join(f"{k} {100 * v / max(1, tot):.0f}%" for k, v in chars.most_common()))
    refused = ", ".join(f"{k[9:]} {v}" for k, v in sorted(C.items()) if k.startswith("refused: ")) or "none"
    print(f"  calls refused by the harness: {sum(S['invalid'])} in {sum(1 for x in S['invalid'] if x)} runs ({refused}); failed edits {mean(S['failed_edits']):.2f} per run")
