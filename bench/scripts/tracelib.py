"""Shared definitions for the trace analysis scripts: how a tool call and its result are read.

One place for the questions every script asks of a trace event, so that they cannot drift
apart again (an independent check on 2026-12-11 found, among other things, three different
ideas of what a passing test summary looks like):

  test_outcome(text)      'pass' | 'fail' | None   - does the result report a test run?
  is_test_command(cmd)    the project's test command started through the shell
  runs_code(cmd)          a shell command that executes Clojure code (not `java -version`)
  shell_writes(cmd)       a shell command that changes files outside /tmp
  changes_files(event)    edit/write/form tools that applied, or a shell command that writes
  call_kind(event)        look | edit | test | eval | shell
"""
import re
import repo

ROOT = f"{repo.ROOT}/results"

EDIT_TOOLS = {"edit", "write", "clj_replace_form", "clj_insert_form", "file_edit", "file_write",
              "clojure_edit", "clojure_edit_replace_sexp", "replace_sexp"}
TEST_TOOLS = {"clj_test"}
EVAL_TOOLS = {"clj_eval", "clojure_eval"}
LOOK_TOOLS = {"read", "read_file", "clj_outline", "grep", "glob_files", "LS", "list_nrepl_ports",
              "clojure_inspect_project"}

# ---------------------------------------------------------------- test summaries
# raw runner:       "Ran 5 tests containing 12 assertions.\n0 failures, 0 errors."
# clj_test:         "Ran 5 tests containing 12 assertions: all passed."
#                   "Ran 1 tests containing 3 assertions: 2 failures, 0 errors."
# automatic run:    "… after your changes: all 3 pass (12 assertions)."
#                   "… after your changes: 0 failures, 5 errors in 1 of 3 tests."
_ALL_PASS = re.compile(r"assertions: all passed\.|: all \d+ pass \(")
_SUMMARY = re.compile(r"(\d+) failures?, (\d+) errors?")
_FAIL_BLOCK = re.compile(r"(?m)^(?:FAIL|ERROR) in \(")
_NO_FINISH = re.compile(r"TEST STALLED in|TEST TIMED OUT in|did not finish|but the code does not load|does not load:")


def test_outcome(text):
    """'pass' when the text reports a completed test run without failures, 'fail' when it
    reports failing assertions, errors, or a run that did not finish; None when it holds no
    test report at all."""
    text = str(text)
    if _NO_FINISH.search(text) or _FAIL_BLOCK.search(text):
        return "fail"
    sums = _SUMMARY.findall(text)
    if sums:
        return "pass" if all(a == "0" and b == "0" for a, b in sums) else "fail"
    if _ALL_PASS.search(text):
        return "pass"
    return None


# ---------------------------------------------------------------- shell commands
_TEST_CMD = re.compile(r"(?:^|[\s;&|(])(?:clojure|clj)\s+(?:-\S+\s+)*-[MXT]:\S*test|\bbb\s+test\b|\blein\s+test\b")
_RUNS_CODE = re.compile(
    r"(?:^|[\s;&|(])(?:clojure|clj)\s+(?:\S+\s+)*?(?:-e\b|-M\S*|-X\S*|-T\S*|-m\b|-i\b|\S+\.clj\b)"
    r"|(?:^|[\s;&|(])bb\s+(?!--version|--help|-h\b)\S"
    r"|\blein\s+(?:test|run|repl)\b"
    r"|\bjava\s+(?:\S+\s+)*(?:-cp|-classpath|-jar)\s")
_HEREDOC = re.compile(r"<<-?\s*(['\"]?)(\w+)\1[^\n]*\n(.*?)\n[ \t]*\2[ \t]*(?=\n|$)", re.S)
_QUOTED = re.compile(r"'(?:[^'\\]|\\.)*'|\"(?:[^\"\\]|\\.)*\"", re.S)
_REDIRECT = re.compile(r"(?<![0-9&>])>{1,2}(?!&)\s*([^\s;&|()<>]+)")
_INPLACE = re.compile(r"\bsed\s+(?:-\w+\s+)*-\w*i\w*\b|\bperl\s+-\w*i\w*\b")
_FILE_OPS = re.compile(r"(?:^|[\s;&|(])(?:mv|cp|rm|mkdir|touch|tee)\s+((?:[^\s;&|]+\s*)+)|\bgit\s+(?:checkout|restore|stash|apply|mv|reset)\b")
_PY_WRITE = re.compile(r"open\([^)]*,\s*['\"][wax]\+?b?['\"]|\.write\(|write_text\(|\.writelines\(|shutil\.(?:copy|move)|os\.(?:remove|rename|replace)")
_SCRATCH = re.compile(r"^(?:/tmp/|/dev/|/var/tmp/|\$\{?TMPDIR|&|(?:\./)?\.cpcache\b|(?:\./)?target\b)")


def _outside_scratch(target):
    target = target.strip("'\"")
    return bool(target) and not _SCRATCH.match(target)


def shell_writes(cmd):
    """True when a shell command changes files other than scratch files under /tmp.
    Redirections are looked for outside quoted strings and heredoc bodies (`(> a b)` inside
    `clojure -e '…'` is not a redirection); Python and Perl code is searched for writes."""
    cmd = str(cmd)
    bodies = [m.group(3) for m in _HEREDOC.finditer(cmd)]
    shell = _HEREDOC.sub(lambda m: "<<" + m.group(2) + "\n", cmd)
    quoted = _QUOTED.findall(shell)
    bare = _QUOTED.sub("''", shell)
    if any(_outside_scratch(t) for t in _REDIRECT.findall(bare)):
        return True
    if _INPLACE.search(bare):
        return True
    for m in _FILE_OPS.finditer(bare):
        if m.group(1) is None:                       # a git command that rewrites the tree
            return True
        targets = [a for a in m.group(1).split() if not a.startswith("-")]
        if any(_outside_scratch(a) for a in targets):
            return True
    if re.search(r"\bpython3?\b|\bperl\b|\bruby\b|\bnode\b", bare):
        code = "\n".join(bodies + quoted)
        if _PY_WRITE.search(code):
            # a script that only writes scratch files does not change the project
            opened = re.findall(r"open\(\s*['\"]([^'\"]+)['\"]\s*,\s*['\"][wax]", code)
            if not opened or any(_outside_scratch(p) for p in opened):
                return True
    return False


def is_test_command(cmd):
    return bool(_TEST_CMD.search(str(cmd)))


def runs_code(cmd):
    return bool(_RUNS_CODE.search(str(cmd)))


def command(event):
    return str((event.get("args") or {}).get("command") or "")


def changes_files(event):
    """Did this tool call change project files? Edit tools: when they applied. Shell: when the
    harness saw changed Clojure files (configurations with checks record that), else by the
    look of the command."""
    name = event.get("name")
    meta = event.get("meta") or {}
    if name in EDIT_TOOLS:
        return not event.get("error?") and not meta.get("edit-failed")
    if name == "bash":
        if meta.get("check-status") or meta.get("check-detail"):
            return True
        return shell_writes(command(event))
    return False


_LOOK_CMD = re.compile(r"\s*(?:cd\s+\S+\s*(?:&&|;)\s*)?(?:ls|cat|grep|rg|find|head|tail|wc|sed\s+-n|tree|file|stat|pwd|echo|git\s+(?:status|diff|log|show))\b")


def call_kind(event):
    name = event.get("name")
    meta = event.get("meta") or {}
    if name in EDIT_TOOLS: return "edit"
    if name in TEST_TOOLS or meta.get("test-run"): return "test"
    if name in EVAL_TOOLS: return "eval"
    if name in LOOK_TOOLS: return "look"
    if name == "bash":
        cmd = command(event)
        if is_test_command(cmd): return "test"
        if shell_writes(cmd): return "edit"
        if runs_code(cmd): return "eval"
        if _LOOK_CMD.match(cmd): return "look"
    return "shell"
