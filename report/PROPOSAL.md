# Open-source product proposal: formwork

*Deliverable D of the research brief. The evidence behind each claim is in `REPORT.md`; numbers
quoted here are taken from there. "formwork" is a working name (one web search on 2026-12-11
found no Clojure library or coding-agent tool of that name; a flat-file CMS uses it. Clojars and
GitHub should be checked properly before a release).*

## 1. Identity

**One sentence.** formwork gives a coding agent the answers a Clojure developer gets from the
editor, the linter and the REPL — in the results of the tools the agent already uses, without a
model call and without asking the model to learn anything.

**For whom.** People who let an agent work on Clojure code — in particular with a local
open-weight model, where every extra inference cycle is slow and every confused turn is
expensive — and authors of agent harnesses who want Clojure support without writing it.

**What it is not.** Not an agent, not a harness, not an editor plugin, not a prompt collection,
not a replacement for clojure-mcp's REPL integration or for clojure-lsp. It has no opinion on
which model or harness is used.

**What it has been shown to do, and what not** (report, Sections 7.1, 7.2, 7.7, 7.8; one
model, one day of experiments). With the checks, the turns an agent spends making a file
readable again fell in each of three experiments (by half to three quarters with the checks
alone; by two thirds over all their runs, p = 0.001), and none of the 248 runs with checks ended
with a file that does not read (6 of the 122 baseline runs did); with the watched REPL, compute time per run fell by
half or more where shell experiments used to hang. It has **not** been shown to raise the share
of tasks solved, which did not differ measurably with and without it in any experiment (62
against 60 of 66 runs for the checks alone). And the shorter, cheaper runs seen on the larger
project's development tasks (for the checks alone a seventh fewer turns, a quarter less output)
did not appear on eight held-out tasks. Whoever adopts it should expect one kind of friction to
go away, not a more capable agent.

## 2. Scope

In scope — each item is implemented in the prototype and was exercised in the experiments
unless marked otherwise:

1. **After-change checks** on results of the harness's own edit, write and shell tools:
   delimiter repair from indentation with a full report, nesting notes, clj-kondo delta
   (broken / suspicious tiers only).
2. **Automatic verification** after the last change of a turn: the project's tests in a fresh
   JVM, reported as a delta.
3. **JVM guard**: abbreviated failure reports and a stall watchdog for every test run of the
   user, however it is started.
4. **Two tools the model may call**: `clj_eval` (persistent REPL with safe reload and stall
   detection) and `clj_test` (fresh JVM, condensed report).
5. **Optional form-level tools**: `clj_outline`, `clj_replace_form`, `clj_insert_form`,
   `replace-sexp`.
6. **Adapters**: Pi extension; hook command for Claude-Code-style hooks; MCP server; plain CLI.

Out of scope, deliberately (reasons in the report, section "What should not be built"):
model calls inside tools, sub-agents, retrieval infrastructure (embeddings, vector stores),
project-wide reformatting or automatic style fixes, constrained decoding, an own agent loop,
editor integration, a fine-tuned model as a prerequisite.

## 3. Architecture

```
            harness (Pi, Claude Code, Qwen Code, Codex, OpenCode, ECA, …)        model
                 │  its own tools: read / edit / write / shell                     ▲
                 │                                                                 │ tool results
   ┌─────────────▼──────────────┐      ┌───────────────────────────────┐          │ (+ formwork notes)
   │ adapter (≈100–250 lines)   │      │ MCP server / extra tools       │          │
   │ extension · hooks · plugin │      │ clj_eval clj_test clj_outline… │──────────┘
   └─────────────┬──────────────┘      └───────────────┬───────────────┘
                 │ formwork after-edit / after-command / verify / hook        │ formwork eval / test / …
                 ▼                                                            ▼
   ┌──────────────────────────────────────────────────────────────────────────────────┐
   │ formwork CLI (Babashka)                                                           │
   │   check ── repair (infer) · lint delta (clj-kondo) · nesting                       │
   │   verify ─ test run in fresh JVM · delta against what the agent has seen           │
   │   forms ── outline · replace-form · insert-form · replace-sexp                     │
   │   repl ─── client of the project REPL                                              │
   │   project ─ snapshot of files · per-project state outside the repository          │
   └───────────────┬───────────────────────────────────────────┬──────────────────────┘
                   │ starts, talks to                           │ puts on the classpath
                   ▼                                            ▼
        project REPL JVM (repl_server.clj:               every test JVM of the user
        safe reload, watched evaluation)                 (guard/user.clj → test_guard.clj, hang.clj)
```

Principles the architecture encodes:

- **One core, thin adapters.** Every adapter shells out to the same CLI, so behaviour is
  identical across harnesses and in the benchmark. An adapter contains no Clojure knowledge.
- **Push before pull.** The valuable part rides on tool results the model reads anyway. Tools
  the model must choose are an optional second layer.
- **State outside the project and outside the model.** What the agent has been told (snapshot
  of files, known diagnostics, known failing tests) is kept per project in the user's cache
  directory; this is what makes deltas possible in a stateless CLI.
- **The project's own commands.** Tests run through the project's `:test` alias; nothing is
  configured twice.

## 4. Component boundaries and public interfaces

| component | interface (stable) | depends on |
|---|---|---|
| `formwork.infer` | `(infer text) → {:text … :edits […]} \| {:refused reason}`; pure; no dependencies | — |
| `formwork.repair` | `(check text)`, `(repair text)`; block-scoped policy, refusal rules, notes | infer, edamame |
| `formwork.lint` | `(lint-text …)`, `(lint-paths …)`, `(new-findings before after)`; tiers | clj-kondo binary |
| `formwork.check` | `(change {:path :old-text :new-text …}) → {:status :text :note :findings}` | repair, lint |
| `formwork.verify` | `(report …) → {:status :note …}` from a test run's output and what the agent has seen before; pure | testout |
| `formwork.forms` | `outline`, `replace-form`, `insert-form`, `replace-sexp`; pure text → text | repair, rewrite-clj |
| `formwork.project` | snapshot, state directory, test command, REPL process | the above, babashka.process |
| CLI | commands, exit codes, `--json` (section 5) | all |
| JVM resources | `repl_server.clj` (line protocol on a local socket), `test_guard.clj`, `hang.clj`, `guard/user.clj` | Clojure ≥ 1.10 in the project |
| adapters | harness-specific; no interface of their own | CLI |

The CLI is the compatibility contract: commands, the text of notes (models read them, so a
change in wording is a behaviour change and belongs in the changelog), exit codes (0 nothing
to act on, 1 the agent should look, 2 usage or internal error) and the JSON shape.

## 5. Repository structure

What exists today in this workspace; items marked *planned* do not.

```
formwork/
  README.md                   (planned with the first release: CHANGELOG.md, LICENSE)
  bb.edn                      task: test; the jar is built with `bb uberjar`
  bin/formwork                launcher (source checkout or formwork.jar)
  src/formwork/*.clj          core + CLI (≈2,350 lines)
  resources/formwork/         code that runs inside project JVMs (≈640 lines)
  test/formwork/              unit tests (20 tests, 187 assertions)
  test/scenarios/             scripted end-to-end scenarios: hook events, MCP session
  adapters/
    pi/formwork.ts            first Pi extension (checks after edits and commands); superseded
    pi/formwork-next.ts       the same plus automatic verification and two tools, as evaluated
                              (8 runs, Section 7.6); pi/test/: scripted stub server
    claude-code/              hook settings, written from the documented protocol; not run there
    qwen-code/                hook settings as run inside Qwen Code
  doc/                        planned: notes.md (every note the model can see, with the rule that
                              produces it), design.md (the rules of repair and verification with
                              their evidence — today that is Section 5 and 7.2 of the report)
bench/                        the benchmark: tasks, runner, sandbox, analysis — a separate
                              directory (or repository) so that anyone can re-measure with their model
```

## 6. Installation workflow

Target: three commands, no configuration file.

```sh
bbin install io.github.<org>/formwork      # or: brew install <org>/tap/formwork   (planned; today: git clone + symlink)
formwork guard on                          # once per user
pi install formwork                        # or copy one settings file for hook-based harnesses   (planned packaging)
```

Prerequisites the user already has in a Clojure project: JDK, Clojure CLI; plus Babashka and
clj-kondo (both single binaries, both in the common package managers). First use in a project
needs no setup: the snapshot and the lint cache are created on the first check.

Defaults follow the measurements (report, Sections 7.1, 7.7, 7.8). **On: the checks on every
change** — they carry the whole demonstrated effect and ask nothing of the model. Everything
else is a switch in the adapter (an environment variable), off until it is set:

| Switch | What the measurements say |
|---|---|
| `clj_eval`, `clj_test` | the model adopts them unprompted (16 of 18 runs); compute time per run fell by half or more where its shell experiments used to hang; no measured effect on passes, turns or tokens beyond the checks. Recommended for projects with concurrency or slow start-up |
| automatic verification | an automatic test run took 1.1 s at the median on the small projects and 2.3 s on average on the larger one; no measured gain over the checks alone. Switches itself off when the suite is slow |
| project map | the agent starts changing code 1.7 turns earlier on a 15-namespace project; no measured effect on a whole run. Costs 1,500 tokens of prompt |
| form tools | used in 10 of 24 runs; no measured gain |

## 7. Representative usage

*Agent edits a file and loses a parenthesis* — the edit result ends with the repair note and
the line as it now reads; the next turn continues with the task (in the baseline this is where
delimiter spirals start).

*Agent changes a function's parameters and misses a caller* — the same edit result carries
"clj-kondo found 1 new error … `lookup` is called with 1 arg but expects 2" with file and
line; without it this surfaces as an exception at the next test run. With automatic
verification switched on, the result also carries "Tests were run automatically after your
changes: 1 failure … (newly failing: x-test)" with expected and actual.

*Agent writes a test that deadlocks* — after 20 s: "TEST STALLED in ns/test … thread main —
deref of a promise that nobody has delivered — kv.cache/fetch! (cache.clj:27)" instead of a
silent three-minute timeout.

*Agent wonders what an expression returns* (with the REPL tools switched on) — `clj_eval`,
against the code as it is on disk now (changed namespaces reloaded first), answer in
milliseconds.

*A human* uses the same commands: `formwork check src/…`, `formwork test all`, and the guard
protects their own `clojure -M:test` runs.

## 8. Integration strategy

| harness | mechanism | status |
|---|---|---|
| Pi | extension: `tool_result` post-processing + two registered tools | implemented; run with the model |
| Qwen Code | command hooks → `formwork hook` (five events; a time budget for the hook the harness waits on) | implemented; run inside Qwen Code 0.29.9: scripted sessions for every note type, one session with the model (`adapters/qwen-code/README.md` lists what was observed and five limitations) |
| Claude Code, Codex CLI | command hooks → `formwork hook` | implemented against the documented protocol; tested with synthetic events only |
| any MCP client | `formwork mcp` (tools; pending checks ride on the next tool call) | implemented; scripted protocol test |
| OpenCode, ECA | plugin (`tool.execute.after`) / hooks (`postToolCall`) calling the CLI | not implemented; mechanisms exist per documentation |
| Aider | `--lint-cmd "formwork check"`, `--test-cmd "formwork test"` | not tested |
| clojure-mcp users | keep its `clojure_eval`; add formwork's checks through hooks | not tested together |

Order of work: harnesses that allow post-processing of built-in tool results first (that is
where the measured benefit is); MCP last (it cannot see built-in edits).

## 9. Why this is more than installing clojure-mcp

- clojure-mcp helps through tools the model must select; its own README now recommends the
  three-tool REPL profile and calls its editing tools maintenance-mode, written for frontier
  models. formwork's main effect needs no tool selection and no schema in context.
- clojure-mcp repairs delimiters silently inside its own edit tools, and not at all for the
  harness's edit tool or the shell; formwork repairs wherever the file changed, restricts
  itself to cases indentation decides, and always shows what it did.
- Nothing in clojure-mcp tells the agent that an edit broke a caller or a test; formwork
  appends lint and test deltas to the edit result.
- Tool definitions: 30.5k characters for clojure-mcp's default tool set against 3.5k for all
  six formwork tools, and none for the checks.

Measured comparison on the same tasks and model: report, Sections 7.6 (standalone tasks) and 7.7
(the larger project).
The two are complementary where a team already runs nREPL: clojure-mcp's `clojure_eval` talks
to the developer's live REPL, which formwork does not try to do.

## 10. Licensing

All code in `formwork/` was written for this project; no file derives from another project
(the first repair engine used parinferish and was replaced by an own implementation; the old
code lives only in the benchmark for comparison). Runtime dependencies and their licences:
Babashka (EPL-1.0) with its bundled edamame (EPL-1.0), rewrite-clj (MIT) and Cheshire (MIT);
clj-kondo as an external binary (EPL-1.0); Clojure (EPL-1.0) in the project JVM. None of
these constrains the licence of formwork's own source. (Sources: Maven metadata of the copies
in the sandbox for edamame, rewrite-clj, Cheshire and Clojure; Babashka's repository `LICENSE`;
clj-kondo per the tooling survey.)

Recommendation: **MIT** for everything (core, JVM resources, adapters). Reasons: adapters are
meant to be copied into harness ecosystems that are mostly MIT/Apache-2.0; the JVM resources
are loaded into arbitrary user projects; a single licence is simpler than a split. EPL-2.0
would follow Clojure community custom and is equally workable. This is the owner's decision.

The benchmark contains third-party material that keeps its own terms: MultiPL-E prompts
(repaired copy) and, at run time only, splint (MPL-2.0) and clojure-mcp (EPL-2.0) as
comparison tools, and parinferish (public domain) in the repair comparison.

## 11. MVP

The smallest release that carries the measured benefit:

1. `formwork after-edit`, `after-command`, `snapshot`, `verify`, `check`, `fix`, `test`,
   `eval`, `guard`, with the notes exactly as evaluated.
2. Pi extension and the hook command, each with a tested settings file.
3. `README.md`, `doc/notes.md`, the unit tests, and CI on Linux and macOS.

Explicitly not in the MVP: form-level tools (kept as experimental flags), MCP server
(shipped as experimental), project map, Leiningen and ClojureScript test support, Windows.

Definition of done for the MVP: the repair benchmark, the scenario scripts and one smoke run
per supported harness pass in CI; a fresh machine reaches a working agent session by
following the README only.

## 12. Roadmap

The same list as Section 11.2 of the report: ordered by measured impact first, then by
information gained per unit of effort. Items marked [H] rest on hypotheses, not measurements.

| # | item | why | effort |
|---|---|---|---|
| 1 | Package the MVP (bbin/brew, Pi package, CI) | turns measured effects into something installable | days |
| 2 | Independent replication: the benchmark with a one-command runner for any OpenAI-compatible endpoint; two more local models, one hosted model, a second code base, and several times the tasks with a held-out part | every result is one model, one quantization, small projects; and the saving over whole runs seen on nine development tasks was absent on eight held-out ones — the evidence, not the tool, is what is short | days to weeks |
| 3 | [H] Repair notes that make a second look unnecessary: name an opening line the edit deleted, the form a removed closer would have ended, an edit the repair reversed | the model looks at the file again after 56% of all repairs (77% on the held-out tasks; 8% after a change without a repair), which there gave back about half of the turns the repairs saved | days, plus one experiment |
| 4 | Bounded execution for anything the agent runs, not only tests and evaluations | hangs are the largest remaining cost in the configurations without a REPL | days |
| 5 | Keep automatic verification on after a slow run: test selection (affected namespaces first, whole suite at the end) instead of switching itself off; a prewarmed JVM [H: keeps verification under 2 s on projects ten times larger] | one run was lost to the present rule; removes the suite-size limit | 1–2 weeks |
| 6 | [H] Context for the two semantic areas where the model fails: one line on `delay` for once-only computation, an explanation attached to the compiler's `recur` message inside `lazy-seq` | the largest remaining failure class on the standalone tasks; the cheapest test of it | days, plus one experiment |
| 7 | [H] Completion check against the requirements the task states | the second remaining failure class; one failed run per arm on the held-out tasks | 1–2 weeks incl. evaluation |
| 8 | Hook adapters verified inside Claude Code and Codex CLI; OpenCode plugin; ECA hooks | reach; two of three adapter defects were found only inside the harness | days each |
| 9 | Leiningen, Kaocha, shadow-cljs/ClojureScript test commands; Windows | reach | weeks |
| 10 | [H] Fine-tuning study (data pipeline exists; needs hundreds of verified tasks and a GPU) | efficiency, not capability | weeks |

The parts of item 3, from the reading of all 173 repairs (report, Section 7.2), each a matter of
hours plus a replay of those repairs as a regression set: when the edit that left a file
unreadable deleted a line that opens a form, name that line in the repair note (6 of the 14
wrong repairs follow such an edit; refusing to repair instead was replayed on the 125 repairs
that followed an exact-text edit and would have refused 19 right repairs to stop 7 wrong ones); when a repair puts back exactly what the edit
changed, say so and name the line whose indentation contradicts the edit (4 repairs, one of
them wrong); let the note for a *removed* closer name the form it would have ended (four right
repairs were disputed, one for ten turns); treat a line of clj-kondo output without a position
as not reportable. The measure for all of them is the share of repairs after which the model
looks at the file again, now 56% (8% after a change without a repair). One more of the same
kind, from a single run in Pi (Section 7.6): when a change leaves a string open, say on which
changed line it opens; the reader's own message pointed six lines further down, and the model
needed 17 turns to find the missing quote.

## 13. Maintenance strategy

- **Small surface.** ≈3,000 lines in total; no dependency beyond Babashka and clj-kondo; the
  JVM side uses only `clojure.core`, `clojure.test` and the JDK.
- **Behaviour is pinned by examples.** Every note has a test with the exact text; the repair
  engine has a synthetic benchmark with ground truth (`bench/scripts/repair_bench.clj`) that
  must not regress: wrong repairs are counted separately from refusals.
- **Changes to what the model sees are releases.** Wording changes go through the benchmark
  smoke set before release, because they can change agent behaviour.
- **Upstream tracking** is limited to two things: clj-kondo's finding types (tier lists) and
  each harness's extension API (one small file per harness, version noted in its README).
- **Contributions**: adapters for further harnesses and test-runner integrations are the
  natural community contributions; the core stays deliberately closed to features that need
  the model to change its habits.
- **Security posture**: no network access, no model calls, no code execution other than the
  project's own test command and what the agent asks to evaluate; the REPL listens on the
  loopback interface only and answers only requests that carry a token from a file readable
  by the user alone; state lives in the user's cache directory.
