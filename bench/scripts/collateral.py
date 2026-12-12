#!/usr/bin/env python3
"""What does a full-file rewrite do to the text the change does not concern?

  python3 scripts/collateral.py EXP [--examples N]

For every `write` trial of an edit-benchmark experiment that stored its tool calls (E09b, E09c),
the file the model wrote is compared with the original file. The item's reference change tells
which top-level forms the change concerns; every original line *outside* those forms that the
rewrite changed or dropped is collateral:

  whitespace   the line is the same apart from indentation / trailing blanks
  comment      a comment line, or a line whose trailing comment changed or disappeared
  docstring    a line inside a string that directly follows a def's name (heuristic)
  code         anything else

New forms the model added outside the reference's forms (a helper function) are not collateral
and are counted separately. No model calls; the reference change is used only here, by the
evaluator, to mark the region of the intended change.
"""
import collections, difflib, json, os, re, sys
import repo

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

BASE = f"{repo.ROOT}/bench/tasks/_bases/storefront"
ITEMS = f"{repo.ROOT}/bench/edit-items"
RESULTS = f"{repo.ROOT}/results"


def edn_strings(text, key):
    """All string values that follow `key` in an EDN text (enough for :old / :new / :file)."""
    out = []
    for m in re.finditer(re.escape(key) + r'\s+"', text):
        i = m.end(); buf = []
        while i < len(text):
            c = text[i]
            if c == "\\":
                n = text[i + 1]
                buf.append({"n": "\n", "t": "\t", '"': '"', "\\": "\\"}.get(n, n)); i += 2; continue
            if c == '"': break
            buf.append(c); i += 1
        out.append("".join(buf))
    return out


def load_item(item_id):
    text = open(f"{ITEMS}/{item_id}.edn").read()
    sol = text[text.index(":solution"):] if ":solution" in text else ""
    olds, news = edn_strings(sol, ":old"), edn_strings(sol, ":new")
    return {"file": edn_strings(text, ":file")[0], "steps": list(zip(olds, news))}


def form_spans(lines):
    """[(first, last)] line-index spans of top-level forms: a form starts at a line that begins
    with an opening delimiter in column 0 and runs to the line before the next such start."""
    starts = [i for i, l in enumerate(lines) if l[:1] in "([{" or l.startswith("#")]
    return [(s, (starts[k + 1] - 1 if k + 1 < len(starts) else len(lines) - 1)) for k, s in enumerate(starts)]


def changed_original_lines(a, b):
    """Indices of lines of `a` that are replaced or deleted in `b`, with their replacement."""
    out = {}
    sm = difflib.SequenceMatcher(None, a, b, autojunk=False)
    for tag, i1, i2, j1, j2 in sm.get_opcodes():
        if tag in ("replace", "delete"):
            repl = b[j1:j2]
            for k, i in enumerate(range(i1, i2)):
                out[i] = repl[k] if k < len(repl) else None
    inserted = sum(j2 - j1 for tag, i1, i2, j1, j2 in sm.get_opcodes() if tag == "insert")
    return out, inserted


def docstring_lines(lines):
    """Line indices inside a docstring (a string that follows `(defn name` / `(def name` / `(ns name`)."""
    text = "\n".join(lines)
    idx = set()
    for m in re.finditer(r'\((?:defn-?|def|defmacro|defmulti|ns|defprotocol)\s+\S+\s+"((?:[^"\\]|\\.)*)"', text):
        first = text.count("\n", 0, m.start(1)); last = text.count("\n", 0, m.end(1))
        idx.update(range(first, last + 1))
    return idx


def kind_of(i, old, new, doc):
    if new is not None and old.strip() == new.strip():
        return "whitespace"
    if old.strip().startswith(";"):
        return "comment"
    code_old = re.sub(r'"(?:[^"\\]|\\.)*"', '""', old)
    if ";" in code_old and new is not None and old.split(";")[0].rstrip() == new.split(";")[0].rstrip():
        return "comment"
    if i in doc:
        return "docstring"
    return "code"


def collateral_of(original, reference, content):
    """(original lines, written lines, line indices of the intended forms, docstring line
    indices, [(line index, replacement or None, kind)] for every collateral line)."""
    a = original.split("\n"); w = content.split("\n"); r = reference.split("\n")
    ref_changed, _ = changed_original_lines(a, r)
    spans = form_spans(a)
    # forms the reference touches; an insertion between forms concerns the forms around it
    sm = difflib.SequenceMatcher(None, a, r, autojunk=False)
    touched_lines = set(ref_changed)
    for tag, i1, i2, j1, j2 in sm.get_opcodes():
        if tag == "insert":
            touched_lines.add(max(0, i1 - 1)); touched_lines.add(min(len(a) - 1, i1))
    intended = set()
    for s, e in spans:
        if any(s <= i <= e for i in touched_lines):
            intended.update(range(s, e + 1))
    got, _ = changed_original_lines(a, w)
    doc = docstring_lines(a)
    found = [(i, new, kind_of(i, a[i], new, doc)) for i, new in sorted(got.items())
             if i not in intended and a[i].strip()]
    return a, w, intended, doc, found


def main(exp, n_examples):
    trials = [json.loads(l) for l in open(f"{RESULTS}/{exp}/trials.jsonl")]
    writes = [t for t in trials if t.get("iface") == "write" and t.get("tool-calls") and re.match(r"ed-\d\d-", t["item"])]
    by_variant = collections.defaultdict(list)
    examples = []
    for t in writes:
        item = load_item(t["item"])
        original = open(f"{BASE}/{item['file']}").read()
        reference = original
        for old, new in item["steps"]:
            if reference.count(old) != 1:
                reference = None; break
            reference = reference.replace(old, new, 1)
        if reference is None:
            continue
        content = None
        for call in t["tool-calls"]:
            try:
                args = json.loads(call.get("arguments") or "{}")
            except ValueError:
                continue
            if isinstance(args, dict) and isinstance(args.get("content"), str):
                content = args["content"]
        if content is None:
            continue
        a, w, intended, doc, found = collateral_of(original, reference, content)
        kinds = collections.Counter()
        for i, new, k in found:
            kinds[k] += 1
            if len(examples) < n_examples and k != "whitespace":
                examples.append(f"{t['variant']} {t['item']} line {i + 1} [{k}]\n      - {a[i]}\n      + {new if new is not None else '(dropped)'}")
        outside_lines = sum(1 for i, l in enumerate(a) if i not in intended and l.strip())
        truncated = len(w) < 0.8 * len(a)
        by_variant[t["variant"]].append(dict(kinds=kinds, outside=outside_lines, passed=bool(t.get("pass-raw")),
                                             truncated=truncated, lines=len(a), comments=sum(1 for i, l in enumerate(a) if l.strip().startswith(";") and i not in intended),
                                             docs=len([i for i in doc if i not in intended])))
    print(f"{exp}: {len(writes)} full-file rewrites with stored content")
    for variant, rows in sorted(by_variant.items()):
        n = len(rows)
        tot = collections.Counter()
        for row in rows: tot.update(row["kinds"])
        dirty = sum(1 for row in rows if sum(row["kinds"].values()))
        dirty_real = sum(1 for row in rows if row["kinds"]["code"] + row["kinds"]["comment"] + row["kinds"]["docstring"])
        outside = sum(row["outside"] for row in rows)
        print(f"  {variant}: {n} rewrites of files with {sum(r['lines'] for r in rows) / n:.0f} lines on average; "
              f"{outside} lines outside the intended forms ({sum(r['comments'] for r in rows)} comment lines, {sum(r['docs'] for r in rows)} docstring lines)")
        print(f"    rewrites that changed or dropped at least one such line: {dirty}/{n} (other than whitespace: {dirty_real}/{n}); "
              f"rewrites shorter than 80% of the original: {sum(1 for r in rows if r['truncated'])}")
        print(f"    collateral lines: " + (", ".join(f"{k} {v}" for k, v in tot.most_common()) or "none") +
              f"  = {100 * sum(tot.values()) / max(1, outside):.2f}% of the lines outside the intended forms")
        passed_dirty = sum(1 for row in rows if row["passed"] and row["kinds"]["code"])
        print(f"    rewrites with collateral code changes that still passed the item's check: {passed_dirty}")
    for ex in examples:
        print("    " + ex)


if __name__ == "__main__":
    args = sys.argv[1:]
    n = 6
    if "--examples" in args:
        i = args.index("--examples"); n = int(args[i + 1]); del args[i:i + 2]
    if not args:
        sys.exit(__doc__)
    main(args[0], n)
