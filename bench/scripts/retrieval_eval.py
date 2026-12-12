#!/usr/bin/env python3
"""Offline retrieval evaluation: given only the text of a task, which deterministic retrieval
methods bring the code that has to change into view, and at what context cost?

  python3 scripts/retrieval_eval.py [--embed] [--per-task] [--set tasks|items|both]
  (for --embed run it with /opt/retrieval/venv/bin/python: needs the fastembed package)

No model is called (with --embed a small local embedding model runs on the CPU). The reference
solutions are used here, by the evaluator, to mark which top-level forms a task changes; nothing
of this reaches the agent.

Query sets
  tasks   the 9 storefront *development* tasks: the prompt the agent gets (symptom descriptions).
          Held-out tasks are not read by this script.
  items   the 40 edit-benchmark items: one-sentence instructions that usually name the function.

Unit of retrieval: a top-level definition in src/ or test/ (clj-kondo's analysis gives name and
line span), or a file. Gold: the existing definitions that the reference solution modifies or
removes ("gold forms"), and the files it changes at all ("gold files", also when it only adds
forms).

Methods (each produces a ranked list of forms; expansions add neighbours after each seed)
  symbol       identifiers of the task text that are names of project vars or namespaces
  bm25-form    BM25 keyword ranking over definitions (name, docstring, body)
  bm25-file    BM25 over files; a file's definitions are returned together ("full-file context")
  embed-form   cosine similarity of text embeddings (optional)
  hybrid       reciprocal rank fusion of symbol, bm25-form (and embed-form when present)
  …+graph      after each retrieved form, the project functions it calls and its callers
  …+tests      after each retrieved form, the tests that use it
Reference points: the project map (names only), and the whole source tree.

Reported per method: recall of gold forms within a context budget (tokens ≈ characters / 3.4),
tasks with every gold form inside the budget, mean reciprocal rank of the first gold form.
"""
import collections, json, math, os, re, shutil, subprocess, sys, tempfile

BASE = f"{repo.ROOT}/bench/tasks/_bases/storefront"
TASKS = f"{repo.ROOT}/bench/tasks/storefront"
ITEMS = f"{repo.ROOT}/bench/edit-items"
SCRATCH = "/tmp/claude-0/s/745269556350/scratchpad"
DEV = ["sf-01-money-allocation", "sf-02-discount-type", "sf-04-reserve-race", "sf-06-audited-store",
       "sf-08-tags-500", "sf-10-schema-region", "sf-12-shipping-tests", "sf-13-search-all-tags",
       "sf-16-simplify-allocate"]
BUDGETS = [500, 1000, 2000, 4000, 8000, 16000]
CHARS_PER_TOKEN = 3.4

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from collateral import edn_strings
import repo

# ---------------------------------------------------------------- project model


class Project:
    """Definitions, call graph and file texts of one source tree."""

    def __init__(self, root):
        self.root = root
        out = subprocess.run(
            ["clj-kondo", "--lint", "src", "test", "--config",
             "{:analysis {:var-definitions true :var-usages true} :output {:format :json}}"],
            cwd=root, capture_output=True, text=True).stdout
        a = json.loads(out)["analysis"]
        self.files = {}
        for d, _, fs in os.walk(root):
            for f in fs:
                if f.endswith((".clj", ".cljc")):
                    p = os.path.relpath(os.path.join(d, f), root)
                    if p.startswith(("src/", "test/")):
                        self.files[p] = open(os.path.join(root, p)).read().split("\n")
        self.forms = {}                                   # (ns, name) -> dict
        spans = collections.defaultdict(list)
        for v in a["var-definitions"]:
            if v.get("col") != 1 or v["filename"] not in self.files:
                continue                                  # top-level definitions only
            key = (v["ns"], v["name"])
            text = "\n".join(self.files[v["filename"]][v["row"] - 1:v["end-row"]])
            self.forms[key] = dict(key=key, file=v["filename"], row=v["row"], end=v["end-row"], text=text,
                                   doc=v.get("doc") or "", test=v["filename"].startswith("test/"),
                                   defined_by=v.get("defined-by", ""))
            spans[v["filename"]].append((v["row"], v["end-row"], key))
        self.spans = {f: sorted(s) for f, s in spans.items()}
        self.calls = collections.defaultdict(set)         # caller key -> callee keys (project vars)
        self.callers = collections.defaultdict(set)
        for u in a["var-usages"]:
            to = (u.get("to"), u.get("name"))
            if to not in self.forms or not u.get("from-var"):
                continue
            frm = (u.get("from"), u.get("from-var"))
            if frm in self.forms and frm != to:
                self.calls[frm].add(to); self.callers[to].add(frm)

        self.map_text = subprocess.run([f"{repo.ROOT}/formwork/bin/formwork", "outline", "."], cwd=root,
                                       capture_output=True, text=True).stdout

    def src_forms(self):
        return [f for f in self.forms.values() if not f["test"]]

    def all_forms(self):
        return list(self.forms.values())

    def cost(self, keys):
        return sum(len(self.forms[k]["text"]) for k in keys) / CHARS_PER_TOKEN


def overlay(dest, *dirs):
    for d in dirs:
        if os.path.isdir(d):
            shutil.copytree(d, dest, dirs_exist_ok=True)


def gold_between(before, after):
    """(modified-or-removed src definitions, changed src files, modified test definitions)."""
    forms, files, tests = set(), set(), set()
    for key, f in before.forms.items():
        g = after.forms.get(key)
        if g is None or g["text"] != f["text"]:
            forms.add(key)
            if f["test"]:
                tests.add(key)
    for p, lines in after.files.items():
        if before.files.get(p) != lines and p in before.files:
            files.add(p)
    for p in before.files:
        if p not in after.files:
            files.add(p)
    return forms, files, tests


# ---------------------------------------------------------------- text
STOP = set("""a an and are as at be been but by can do does for from had has have how i if in into is it its
of on or our please so than that the their them then there these they this to was we were what when where which
while who why will with would you your not no yes also all any each every one two both more most other some such
only same too very just should must may might get gets got make makes made use uses used using new""".split())


def stem(w):
    for suf in ("ations", "ation", "ingly", "ings", "ing", "edly", "ed", "ies", "es", "s"):
        if w.endswith(suf) and len(w) - len(suf) >= 3:
            return w[:len(w) - len(suf)] + ("y" if suf == "ies" else "")
    return w


def tokens(text):
    out = []
    for ident in re.findall(r"[A-Za-z][A-Za-z0-9*+!?<>=_.-]*", text):
        ident = ident.strip(".-").lower()
        parts = [p for p in re.split(r"[^a-z0-9]+", ident) if p]
        if len(parts) > 1:
            out.append(ident)                             # the whole kebab-case identifier
        for p in parts:
            if len(p) > 1 and p not in STOP:
                out.append(stem(p))
    return out


class BM25:
    def __init__(self, docs, k1=1.2, b=0.75):
        self.docs = [collections.Counter(d) for d in docs]
        self.len = [sum(d.values()) for d in self.docs]
        self.avg = sum(self.len) / max(1, len(self.len))
        self.df = collections.Counter(t for d in self.docs for t in d)
        self.n = len(docs); self.k1 = k1; self.b = b

    def scores(self, query):
        q = collections.Counter(query)
        out = []
        for d, n in zip(self.docs, self.len):
            s = 0.0
            for t in q:
                f = d.get(t, 0)
                if f:
                    idf = math.log(1 + (self.n - self.df[t] + 0.5) / (self.df[t] + 0.5))
                    s += idf * f * (self.k1 + 1) / (f + self.k1 * (1 - self.b + self.b * n / self.avg))
            out.append(s)
        return out


# ---------------------------------------------------------------- methods


def rank_symbol(project, query, forms):
    """Forms whose name (or namespace) is written in the task text; longer names first."""
    words = set(re.findall(r"[A-Za-z*+!?<>=_-][A-Za-z0-9*+!?<>=_.'/-]*", query))
    words |= {w.strip(".,:;()`'\"") for w in words}
    hits = []
    for f in forms:
        ns, name = f["key"]
        if name in words or f"{ns}/{name}" in words or any(w.endswith("/" + name) for w in words):
            hits.append((0, -len(name), f["key"]))
        elif ns in words or ns.split(".")[-1] in words and len(ns.split(".")[-1]) > 3:
            hits.append((1, f["row"], f["key"]))          # the namespace is named: its forms, in file order
    return [k for _, _, k in sorted(hits, key=lambda h: (h[0], h[1], h[2]))]


def rank_bm25_form(project, query, forms):
    docs = [tokens(f["key"][1] + " " + f["key"][1] + " " + f["text"]) for f in forms]
    s = BM25(docs).scores(tokens(query))
    order = sorted(range(len(forms)), key=lambda i: (-s[i], forms[i]["file"], forms[i]["row"]))
    return [forms[i]["key"] for i in order if s[i] > 0]


def rank_bm25_file(project, query, forms):
    files = sorted({f["file"] for f in forms})
    docs = [tokens(f + " " + "\n".join(project.files[f])) for f in files]
    s = BM25(docs).scores(tokens(query))
    out = []
    for i in sorted(range(len(files)), key=lambda i: -s[i]):
        if s[i] > 0:
            out += [k for _, _, k in project.spans.get(files[i], [])]
    return out


_embedder = None


def rank_embed_form(project, query, forms):
    global _embedder
    import numpy as np
    from fastembed import TextEmbedding
    if _embedder is None:
        _embedder = TextEmbedding("BAAI/bge-small-en-v1.5", cache_dir="/opt/retrieval/models")
    cache = project.__dict__.setdefault("_emb", {})
    missing = [f for f in forms if f["key"] not in cache]
    if missing:
        vecs = list(_embedder.embed([f"{f['key'][0]}/{f['key'][1]}\n{f['text']}"[:2000] for f in missing]))
        for f, v in zip(missing, vecs):
            cache[f["key"]] = v / np.linalg.norm(v)
    q = list(_embedder.query_embed([query[:2000]]))[0]
    q = q / np.linalg.norm(q)
    sims = [(float(cache[f["key"]] @ q), f["key"]) for f in forms]
    return [k for _, k in sorted(sims, key=lambda x: -x[0])]


def fuse(*rankings):
    """Reciprocal rank fusion (k = 60)."""
    score = collections.Counter()
    for r in rankings:
        for i, k in enumerate(r):
            score[k] += 1.0 / (60 + i + 1)
    return [k for k, _ in sorted(score.items(), key=lambda kv: -kv[1])]


def expand(project, ranking, graph=False, tests=False):
    out, seen = [], set()
    def add(k):
        if k not in seen:
            seen.add(k); out.append(k)
    for k in ranking:
        add(k)
        if graph:                                         # callees and callers in the sources
            for n in sorted(project.calls.get(k, ())) + sorted(project.callers.get(k, ())):
                if not project.forms[n]["test"]:
                    add(n)
        if tests:                                         # the tests that use this definition
            for n in sorted(project.callers.get(k, ())):
                if project.forms[n]["test"]:
                    add(n)
    return out


# ---------------------------------------------------------------- evaluation


def evaluate(queries, use_embed, per_task):
    """queries: [(id, text, project, gold forms, gold files, gold test forms)]"""
    methods = collections.OrderedDict()
    methods["symbol"] = lambda p, q, f: rank_symbol(p, q, f)
    methods["bm25-form"] = lambda p, q, f: rank_bm25_form(p, q, f)
    methods["bm25-file"] = lambda p, q, f: rank_bm25_file(p, q, f)
    if use_embed:
        methods["embed-form"] = lambda p, q, f: rank_embed_form(p, q, f)
        methods["hybrid (symbol+bm25+embed)"] = lambda p, q, f: fuse(rank_symbol(p, q, f), rank_bm25_form(p, q, f), rank_embed_form(p, q, f))
    methods["hybrid (symbol+bm25)"] = lambda p, q, f: fuse(rank_symbol(p, q, f), rank_bm25_form(p, q, f))
    methods["symbol, then bm25-form"] = lambda p, q, f: list(dict.fromkeys(rank_symbol(p, q, f) + rank_bm25_form(p, q, f)))
    methods["bm25-form +graph"] = lambda p, q, f: expand(p, rank_bm25_form(p, q, f), graph=True)
    methods["symbol, then bm25-form +graph"] = lambda p, q, f: expand(p, list(dict.fromkeys(rank_symbol(p, q, f) + rank_bm25_form(p, q, f))), graph=True)
    methods["symbol, then bm25-form +tests"] = lambda p, q, f: expand(p, list(dict.fromkeys(rank_symbol(p, q, f) + rank_bm25_form(p, q, f))), tests=True)

    usable = [q for q in queries if q[3]]
    print(f"  {len(queries)} queries, {len(usable)} with at least one existing definition to change "
          f"(gold forms per query: mean {sum(len(q[3]) for q in usable) / max(1, len(usable)):.1f}, max {max((len(q[3]) for q in usable), default=0)})")
    whole = [q[2].cost([f["key"] for f in q[2].src_forms()]) for q in usable]
    everything = [q[2].cost(list(q[2].forms)) for q in usable]
    print(f"  all definitions: {sum(whole) / max(1, len(whole)):.0f} tokens in src/, {sum(everything) / max(1, len(everything)):.0f} tokens with test/ (recall 100%)")
    named = sum(bool(re.search(r"(?<![\w*+!?<>=-])" + re.escape(k[1]) + r"(?![\w*+!?<>=-])", q[2].map_text)) for q in usable for k in q[3])
    print(f"  project map (names only): {sum(len(q[2].map_text) for q in usable) / max(1, len(usable)) / CHARS_PER_TOKEN:.0f} tokens; "
          f"names {named} of {sum(len(q[3]) for q in usable)} gold definitions")
    head = f"  {'method':34s} {'MRR':>5s} {'none':>5s} |" + "".join(f" {('≤' + str(b)):>7s}" for b in BUDGETS) + " |" + "".join(f" {('all≤' + str(b)):>9s}" for b in BUDGETS[2:]) + f" | {'files≤4000':>10s}"
    print(head)
    rows = {}
    for name, fn in methods.items():
        mrr = []; nothing = 0
        rec = {b: [] for b in BUDGETS}; allin = {b: 0 for b in BUDGETS}; filerec = []
        detail = []
        for qid, text, project, gold, gold_files, gold_tests in usable:
            ranking = fn(project, text, project.all_forms())
            if not ranking:
                nothing += 1
            first = next((i for i, k in enumerate(ranking) if k in gold), None)
            mrr.append(1.0 / (first + 1) if first is not None else 0.0)
            used = 0.0; got = {b: set() for b in BUDGETS}; files_at = set()
            for k in ranking:
                c = len(project.forms[k]["text"]) / CHARS_PER_TOKEN
                used += c
                for b in BUDGETS:
                    if used <= b:
                        got[b].add(k)
                if used <= 4000:
                    files_at.add(project.forms[k]["file"])
            for b in BUDGETS:
                r = len(got[b] & gold) / len(gold)
                rec[b].append(r); allin[b] += r == 1.0
            filerec.append(len(files_at & gold_files) / max(1, len(gold_files)))
            detail.append((qid, first, len(ranking), rec[4000][-1]))
        n = len(usable)
        print(f"  {name:34s} {sum(mrr) / n:5.2f} {nothing:5d} |" + "".join(f" {100 * sum(rec[b]) / n:6.0f}%" for b in BUDGETS) + " |" +
              "".join(f" {allin[b]:6d}/{n:<2d}" for b in BUDGETS[2:]) + f" | {100 * sum(filerec) / n:9.0f}%")
        rows[name] = detail
    if per_task:
        for name in ("symbol", "bm25-form", "symbol, then bm25-form +graph"):
            print(f"  -- {name}: rank of the first gold form / forms retrieved / recall within 4,000 tokens")
            for qid, first, total, r in rows[name]:
                print(f"     {qid:36s} {('-' if first is None else first + 1):>4} / {total:<4d} {100 * r:4.0f}%")
    return rows


def task_queries():
    out = []
    for task in DEV:
        edn = open(f"{TASKS}/{task}/task.edn").read()
        prompt = edn_strings(edn, ":prompt")[0]
        with tempfile.TemporaryDirectory(dir=SCRATCH) as a, tempfile.TemporaryDirectory(dir=SCRATCH) as b:
            overlay(a, BASE, f"{TASKS}/{task}/repo")
            overlay(b, BASE, f"{TASKS}/{task}/repo", f"{TASKS}/{task}/solution")
            before, after = Project(a), Project(b)
        forms, files, tests = gold_between(before, after)
        out.append((task, prompt, before, forms, files, tests))
    return out


def item_queries():
    base = Project(BASE)
    out = []
    for f in sorted(os.listdir(ITEMS)):
        if not re.match(r"ed-\d\d-", f):
            continue
        text = open(f"{ITEMS}/{f}").read()
        file = edn_strings(text, ":file")[0]
        if file not in base.files:
            continue                                      # items on data files (EDN) have no definitions
        instruction = edn_strings(text, ":instruction")[0]
        sol = text[text.index(":solution"):]
        original = "\n".join(base.files[file]); changed = original
        for old, new in zip(edn_strings(sol, ":old"), edn_strings(sol, ":new")):
            changed = changed.replace(old, new, 1)
        new_lines = changed.split("\n")
        gold = set()
        # a definition is gold when its text is no longer found unchanged in the file
        for row, end, key in base.spans.get(file, []):
            if base.forms[key]["text"] not in changed:
                gold.add(key)
        out.append((f[:-4], instruction, base, gold, {file}, set()))
    return out


if __name__ == "__main__":
    args = sys.argv[1:]
    which = "both"
    if "--set" in args:
        which = args[args.index("--set") + 1]
    use_embed = "--embed" in args
    if which in ("tasks", "both"):
        print("== storefront development tasks (query: the task prompt)")
        q = task_queries()
        evaluate(q, use_embed, "--per-task" in args)
        for qid, text, project, gold, files, tests in q:
            print(f"     {qid:28s} prompt {len(text):5d} chars; changes {len(gold)} existing definitions ({len(tests)} of them tests) in {len(files)} files")
    if which in ("items", "both"):
        print("\n== edit-benchmark items (query: the one-sentence instruction)")
        q = item_queries()
        evaluate(q, use_embed, False)
