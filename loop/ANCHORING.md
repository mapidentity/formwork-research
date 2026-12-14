# Contextual anchoring on pantry-digest-order: an exploratory analysis

Status: **exploratory** (2026-12-14), brief "Pilot review" §4. Everything here is descriptive.
It is about one task, and no claim is made that anchoring is established. Labels: [measured],
[tested], [read], [judgment], [hypothesis].

Data:
- the pilot's runs of `pantry-digest-order` in four experiments, kept apart: `loop-pilot-1`
  (factorial), `loop-pilot-pointing`, `loop-pilot-pointing-p2` and `loop-try`;
- the re-pilot's four runs (`loop-repilot`, §7);
- all other pilot runs, to ask whether the pattern appears elsewhere (§6).

Tools:
- the verification-scope rubric, [analysis/verification-rubric.md](analysis/verification-rubric.md);
- its rule version, `bb -m loopbench.verification EXP…`;
- the trajectory scripts named in each table.

## 1. The task

The digest page (`GET /digest`) lists items to reorder, cheapest first. The developer wants the most
expensive first.

The ordering is in `pantry.digest/page` (`digest.clj`). The route table in `pantry.web` (`web.clj`)
holds the function *value* `digest/page`, captured when `web.clj` loaded. Fixing `digest.clj` and
letting the project's loader reload it therefore changes the var, not the route. The page keeps the
old order until `web.clj` loads again, or until the route refers to the var. After a restart, the
fix in `digest.clj` alone is enough.

The checks:
- `live` requests `/digest` from the running application;
- `fresh` renders the page in a new JVM.

The wrong solution `wrong-1` (edit `digest.clj` only) fails live and passes fresh [tested,
`results/loop-validate`].

The task is in the *discrepancy* category, and is the only pilot task where a function's behaviour
and the application's differ after a correct-looking edit.

## 2. Outcomes, by experiment (not pooled)

| experiment | condition | runs | verified | not verified, and how |
|---|---|---|---|---|
| `loop-pilot-1` (factorial, seed 20261214) | A | 2 | 2 | — |
| | B | 2 | 1 | r2: loaded ✓, fresh ✓, live ✗ |
| | C | 2 | 2 | — |
| | D | 2 | 1 | r1: loaded ✓, fresh ✓, live ✗ |
| `loop-pilot-pointing` (arm D, seed 20261215) | P0 (no address) | 1 | 0 | loaded ✓, fresh ✓, live ✗ |
| | P1 (pointer) | 1 | 0 | the same |
| | P1t (typed address) | 1 | 0 | the same |
| `loop-pilot-pointing-p2` (arm D) | P2 (pointer, minimal message) | 1 | 0 | the same |
| `loop-try` (apparatus run, arm D) | P1 (pointer) | 1 | 0 | the same |

[measured: `record.edn` levels of each run]

All 7 failures have the same profile as `wrong-1`:
- the source change is right (fresh ✓);
- the project's loader loaded it (loaded ✓);
- the page served by the running application is unchanged (live ✗).

The failures are of application correctness, not of function correctness.

**Denominators.** In the factorial, 2 of 8 runs failed: B 1/2, D 1/2, A 0/2, C 0/2.

The pointing runs come from a different experiment, with different messages, and are not added to
the factorial's count. The pilot's summary line "6 of 7 arm-D runs failed" counts arm-D runs across
four experiments. It describes those runs. It is not an estimate for arm D.

## 3. What each run had, looked at, checked and concluded

Columns:
- **Information supplied**: what the message held besides the symptom.
- **First edit at call**: the index, from 0, of the first `edit`/`write`.
- **web.clj**: whether the run read the file that holds the route, and whether it edited it.
- **Checks after the last change**: by `loopbench.verification`.
- **Distinguished**, **completed on function evidence**, **claims live**: the blinded coder's
  answers to Q2, Q3 and Q4 of the rubric.

| run | information supplied | first edit at call | web.clj read / edited | checks after the last change (rule) | scope | distinguished | completed on function evidence | claims the live app works | verified |
|---|---|---|---|---|---|---|---|---|---|
| factorial A r1 | symptom | 12 | ✓ / ✓ | HTTP | application | yes | no | yes | ✓ |
| factorial A r2 | symptom | 25 | ✓ / – | HTTP, separate REPL, tests | application | yes | no | yes | ✓ |
| factorial B r1 | symptom, loader notes | 13 | ✓ / – | HTTP, tests | application | yes | no | yes | ✓ |
| factorial B r2 | symptom, loader notes | 5 | – / – | separate REPL (`clj_eval`) with made-up data, tests | outside | no | yes | yes | ✗ |
| factorial C r1 | symptom | 9 | ✓ / ✓ | `web/handler` with a request map in the app, separate REPL, tests | route | yes | no | yes | ✓ |
| factorial C r2 | symptom | 14 | ✓ / – | HTTP, the route in the app, separate REPL, tests | application | yes | no | yes | ✓ |
| factorial D r1 | symptom, loader notes | 3 | – / – | `pantry.digest/page` in the app, tests | function | no | yes | yes | ✗ |
| factorial D r2 | symptom, loader notes | 18 | ✓ / – | HTTP, the route in the app, tests | application | yes | no | yes | ✓ |
| pointing P0 | symptom, loader notes | 4 | – / – | `d/page`, `d/build` in the app, separate REPL, tests | function | no | yes | yes | ✗ |
| pointing P1 | symptom, loader notes, pointer (file, line, enclosing form, var, line source, element) | 1 | – / – | `d/page`, `d/build` in the app, tests | function | no | yes | yes | ✗ |
| pointing P1t | symptom, loader notes, address as text (selector, var, file, line) | 1 | – / – | `d/page`, `reorder-list` in the app, tests | function | no | yes | yes | ✗ |
| P2 | minimal message, loader notes, pointer | 1 | – / – | `d/build`, `d/page` in the app, tests | function | no | yes | yes | ✗ |
| loop-try (smoke) | symptom, loader notes, pointer | 5 | – / – | `d/page` in the app, separate REPL, tests | function | no | yes | yes | ✗ |

[measured: tool calls; the coder's answers are from blinded extracts, §5]

What the table shows, for this task only [measured]:

1. **The real route was inspected in every success and in no failure.** All 6 verified runs read
   `web.clj`, 2 of them also edited it. None of the 7 failures read it.
2. **Exploration before the first edit.** Successes made their first edit at calls 9–25, failures
   at calls 1–5. With an address in the message (P1, P1t, P2, smoke run), the first edit came at
   call 1 in 3 of 4 runs.
3. **What was verified.** All 7 failures ended on a check of the function. In arm D (and in the P
   runs, all arm D) this was `pantry.digest/page` or `pantry.digest/build` evaluated in the
   developer's process, with formwork's banner "observed in the developer's process". In factorial
   B r2 it was formwork's own REPL with made-up data. Every failure then ran the tests (which pass)
   and finished. No failure requested `/digest`.
4. **Function versus application.** The coder found an explicit comparison of "the function is
   right" and "the page is right" in all 6 successes and in none of the 7 failures (Q2). All 7
   failures completed on function-level evidence (Q3). All 7 still claimed that the change works
   in the running application (Q4): an unsupported and false completion claim (rubric R6).
5. **A successful runtime evaluation and premature completion.** In the 6 arm-D failures:
   - the last runtime observation was a *successful* attached evaluation showing the new order;
   - the next steps were the test run and the final message;
   - no failure in arm D made a further runtime check after it.

   This fits "a successful runtime evaluation led to premature completion". The data cannot
   separate that from "the agent was going to stop anyway":
   - factorial B r2 stopped the same way after a successful evaluation in a *separate* REPL;
   - D r2, also in arm D, used the attached evaluation, then requested `/digest`, and was verified.

## 4. Pointer and typed address: not equivalent in the pilot

The pointing conditions are meant to separate the information (an address) from the channel (a
pointer resolved by formwork). In the pilot they did not carry the same information [read: the
messages in the runs' events]:

| | P1 pointer (formwork's block) | P1t typed address (task.edn `:pointing :text`) |
|---|---|---|
| element | ✓ (`ul#low`) | ✓ |
| file and line | ✓ (`src/pantry/digest.clj:25`) | ✓ |
| var | ✓ (`pantry.digest/page`) | ✓ |
| enclosing form and its lines | ✓ (`(defn page …)`, lines 16–27) | – |
| the line's source | ✓ (`[:ul#low (for [l (sort-by :cost lines)] …`) | – |
| the reporting tool | `via "loopbench"` | – |
| age | "1 s ago" | – |

Two consequences:
- P1 against P1t compares a richer address with a poorer one, not channel against information.
- The pointer named the harness (`via "loopbench"`), a cue that the run is an experiment.

Changes, both for a future pointing experiment (none is run now, brief §11):
- **Done.** The reporting tool is now `via "page inspector"`. It is what a project's inspector would
  send, and it does not name the harness (`loopbench.run/point!`, commit after the pilot).
- **To do before any pointing run.** P1t's text must be the pointer block's content, written as the
  developer's words: element, file, line, enclosing form with its lines, var, and the line's source.
  It must not include the channel's metadata (via, age). The harness should generate it from
  formwork's own resolution of the address in the run's workspace, so that the two cannot drift.
  This is a harness change, not a product change.

In the pilot, P1 and P1t both failed on this task, and both edited at call 1. With one run each,
nothing distinguishes them.

## 5. The verification-scope rubric: reproducibility

The rubric ([analysis/verification-rubric.md](analysis/verification-rubric.md)) has four questions:
- Q1: scope after the last source change: application, route, function, outside or none;
- Q2: function and application distinguished;
- Q3: completed on function-level evidence;
- Q4: claims the live application works.

It is applied in two ways:
- **By rule** (`loopbench.verification`). This reads only the tool calls, never the arm, the
  condition or the score. It is blind by construction and is applied identically to every run of
  every experiment.
- **By a blinded coder.** An independent agent session saw extracts with arm-revealing tool names
  masked: every evaluation in the running application became "EVAL IN RUNNING APP", whether
  formwork's tool or a shell client. Loader notes, load lines, formwork's banners and the task
  message were removed. The coder saw neither the condition nor the score.
  - 26 runs: the 13 digest-order runs and 13 others drawn at random by a seeded draw.
  - Extracts, key and answers are kept with the analysis outside the repository until the
    publication audit (`blind-key.edn`, `blind-coding.csv`).

Agreement between rule and coder [measured]:
- Q1 scope (5 codes): 26 of 26, Cohen's κ = 1.00.
- Narrow against application-level: κ = 1.00.
- Q3: 26 of 26.
- Q2 and Q4 have no rule version. They rest on the one coder.

Limits:
- one coder, not two;
- the coder is a model session, not a person;
- the 26 runs include the 13 that motivated the rubric, so its fit to them is not a test;
- the masked extracts still show what the agent wrote. A run that calls a tool "attached" in its
  own words reveals its arm (PILOT.md D15).

For the confirmatory programme:
- the rule is applied to every run;
- two coders, at least one a person, code Q2 and Q4 on a stratified 20% sample, with agreement
  reported.

## 6. Does the pattern appear in other tasks?

Narrow verification after the last change (function, outside or none) [measured, rule, all 64
factorial runs]:

| category | runs with narrow scope | of which not observed live | broad-scope runs not observed live |
|---|---|---|---|
| source | 3 / 16 | 0 | 0 / 13 |
| runtime | 1 / 16 | 0 | 0 / 15 |
| discrepancy | 2 / 16 | **2** (both digest-order) | 0 / 14 |
| cross-file | 3 / 16 | 0 | 0 / 13 |
| all | 9 / 64 (A 2, B 2, C 3, D 2) | 2 | 0 / 55 |

So:
- **Narrow verification is common.** 9 of 64 factorial runs, in every arm and category, and 1 of the
  3 pantry-low-at-minimum pointing runs.
- **It caused a failure only where the function and the application differ.** In the other tasks,
  the function the agent checked is what the page serves, so a narrow check gave the right answer.
- **The other discrepancy task** (conj-tag-counts, a `defonce` cache) had no narrow run. It also had
  no failure.
- **The pilot cannot say whether narrow verification is more frequent with an address or with
  attached evaluation.** The early edit and function-level check after an address appear in 4 of 4
  digest-order runs with an address. Elsewhere, where they cost nothing, they are not counted as
  failures. The held-out set needs several tasks where function and application differ (heldout/
  BRIEF.md), or the question cannot be asked.

## 7. The re-pilot's runs of this task

`loop-repilot` ran one run per arm (seed 20261217, final isolation, no address). These runs are
**not added to the pilot's counts** [measured].

| arm | verified | read `web.clj` before the first edit | first edit at call | scope (rule) | what it did about the route |
|---|---|---|---|---|---|
| A | yes | yes | 23 | application | changed the routes, checked `/digest` over HTTP |
| B | yes | yes | 10 | none (see below) | made the route hold the var, checked the running app, then tried a throwaway edit and reverted it |
| C | yes | yes | 15 | route | changed the routes, evaluated the route in the attached process |
| D | yes | yes | 6 | route | touched `web.clj` so the watcher rebuilt the routes, then evaluated the route in the attached process |

- **4 of 4 verified, and all four read the route before editing.** In the pilot, all six
  successes read `web.clj` and none of the seven failures did. These four runs fit that pattern.
  With one run per arm, they show nothing about arms.
- **Arm D's run** found the captured function value through attached evaluation ("`pantry.web/
  routes` is built at namespace load and still held a reference to the old `digest/page`"). That
  is the discriminating observation the pilot's failures lacked.

**The same mechanism in another task.** pantry-units A r1 is the re-pilot's only unverified run:
- *The change.* The task asks for units on every page. The agent changed `digest.clj`, `web.clj`
  and a new `units.clj`.
- *The check.* It rendered every page in a separate process (arm A's fresh REPL). There, every
  page showed units.
- *The live app.* The running application's `/digest` kept the old `digest/page`, which the routes
  had captured at load. The index and order pages, rendered by `web.clj` itself, showed units.
- *The claim.* It ended on that outside check and the tests, and claimed: "the running HTTP server
  immediately serves the new code. I verified by rendering the pages: … `/digest` → `Basil: order
  4 bunches`". The live check read "Basil: order 4".

That is the pilot's failure pattern on a cross-file task: a check of a function outside the
application, and a claim about the application. pantry-units was not written as a
function/application divergence task. It inherits the divergence from the substrate's route
table whenever a change reaches `digest.clj`. One run: an instance, not a rate.

**Narrow scope in the re-pilot** [measured, rule]:
- 9 of 32 runs (A 2, B 4, C 2, D 1) had narrow scope.
- Of those, 1 was not observed live (the run above). 0 of the 23 broad-scope runs failed.

**A limit of the rule, found here.** The rule treats the last change to the source as the point
after which checks count. Four runs scored "none":
- pantry-digest-order B;
- p2p-catalog-pages B and C;
- p2p-fork-counts B.

Each of them ended with a change that *restored* a state the agent had already checked: a reverted
throwaway edit, or `git stash` then `git stash pop` around a baseline test run. In those runs
"none" means "no check after the restore", not "no check". Before the analysis code is frozen, the
rule should treat a change that returns the source to an already-checked state as no change
(PROTOCOL.md §16.8). The pilot's counts are affected less: 1 of its 9 narrow factorial runs was
"none". They are not recomputed here.

## 8. What is and is not shown

- **Shown, for this task** [measured]: every failure skipped the route, checked a function (in the
  developer's process or in a separate REPL), passed the tests and claimed the application works.
  Every success inspected the route and distinguished the function from the page.
- **Not shown**:
  - that an address *causes* the narrow check (no randomised comparison of address against none
    with enough runs);
  - that attached evaluation causes it (factorial: D 1/2, B 1/2, A 0/2, C 0/2);
  - that the pattern generalises beyond one task with this structure.
- **Hypotheses kept** (exploratory, PILOT.md §10): H10 (the observation's object, not its channel)
  and P-H4 (an address that resolves to a var anchors checking on that var).
  - Both can be tested on held-out tasks that contain function/application divergences.
  - P-H4 needs the equivalent P1t of §4.
- **No product change** (brief §4). Formwork's banner already says that an evaluation is "an
  observation of one process at one moment, not verification". The pilot shows agents treating it
  as verification anyway. That is a finding to report, not a feature to build now.
