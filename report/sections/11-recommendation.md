## 11. Recommendation

⟨DRAFT — written before E17, E18, E16, E11 and E13 were complete; every number and every sentence that depends on them is marked.⟩

### 11.1 The fourteen questions

**1. What should be built?** A small, harness-neutral **feedback layer for Clojure**, and the **benchmark** that measures it. The layer is a command-line tool and library (prototype: `formwork`, about 3,000 lines) that answers, deterministically and without being asked, the questions an agent has after it changed Clojure code — does it read, what did the change break, do the tests still pass, why does this not return — and appends the answers to the results of the tools the agent already uses. By default only the checks on every change are active — the configuration that the selection rule picked on both task sets; the watched REPL tools, automatic verification and the project map are switches, because their additional effect on turns, output and passes could not be separated from that of the checks at the sample sizes used here (Sections 7.1, 7.7); what the watched REPL adds in compute time is established against the baseline on the standalone tasks (−61% to −64%, p ≤ 0.003) and falls just short against the checks alone (p = 0.06 to 0.07). It is not an agent, not a harness, not an editor and not a model.

**2. Which problems does it solve?** Those that the baseline measurements show to be costly *and* deterministic (Section 4.5):

- unreadable files after edits and the manual delimiter counting that follows (13% of all baseline turns, three of six failed baseline runs);
- commands that hang or run for minutes (78% of the baseline's tool time in 20 commands);
- errors that surface one or several turns after the edit that caused them (wrong arity at a changed call site, unresolved names);
- test output that is cut off by the model's own `tail` or floods the context.

It does not solve what the remaining failures are made of: semantics of laziness and concurrency, and requirements that the visible tests do not check (Sections 7.1, 8.6).

**3. Which improvements were demonstrated with the model?** [M]

- Turns spent repairing unreadable files: −81% (2.3 → 0.4 per run; 48 baseline runs against 120 runs with checks; p < 0.001), and no run lost to a delimiter spiral in 120 (3 of 48 without). Section 7.1.
- Compute time per run in the three arms with bounded evaluation: −50%, −61% and −64% (p = 0.04, 0.002, 0.003), all of it from hangs that no longer happen. Section 7.1.
- Suggestive only: total turns per run on the standalone tasks, −13% pooled over the five arms with tooling (17.8 → 15.4, p = 0.051), −6% for the checks alone (p = 0.62). Section 7.1; see the last bullet.
- Repair accuracy: on synthetic damage with known ground truth, 2,648 of 2,649 errors in closing delimiters restored exactly and none wrongly; in the agent runs, 159 of 173 repairs gave the structure the model meant (63 of 67 on the standalone tasks, 72 of 80 and 24 of 26 on the development and held-out tasks of the larger project); the fourteen others (deleted lines, opener errors, misleading indentation) cost 29 turns and none reached final code. Section 7.2.
- No final code with linter errors in 120 runs with checks (2 of 48 without).
- On the nine development tasks of the larger project (18 baseline runs against 72 with checks): turns repairing unreadable files −87% (4.6 → 0.6 per run, p < 0.001), turns per run −19% (33.1 → 26.9, p = 0.004), output tokens per run −24% (16.7k → 12.7k, p = 0.002), prompt tokens per run −33%. Section 7.7.
- On eight held-out tasks of the same project (the configuration with the checks alone against the baseline, 24 runs each, design and reading rule fixed in advance, run once): turns repairing unreadable files −66% (2.3 → 0.8 per run; p = 0.12, the same direction and size as before, not established by this experiment alone; over all 17 tasks of the project −71%, p = 0.004). Section 7.8.
- **Not demonstrated: a higher pass rate**, anywhere. On the standalone tasks all arms lie between 20 and 23 of 24; on the development tasks of the larger project the baseline passed 18 of 18 and the arms with checks 68 of 72 (p = 0.56); on the held-out tasks both arms passed 22 of 24.
- **Not demonstrated as a general result: a lower total cost of a task.** The checks alone needed 14% fewer turns and 24% fewer output tokens on the development tasks (19% and 24% for the four arms with checks together); on the held-out tasks they needed 6% and 5% more (the intervals, −8% to +21% and −15% to +24%, exclude a saving of the size seen before), and on the standalone tasks the saving was not there either (−6% turns, +7% output tokens). Over all three task sets, for the checks alone against the baseline (25 tasks, 66 runs per arm; table at the end of Section 7.8): 62 against 60 runs passed, turns on unreadable files −67% (p = 0.001), turns −7% (p = 0.22), output tokens −11% (p = 0.11). What is established is the removal of one kind of work, not a shorter run.

**4. Which improvements remain hypothetical?** [H] In order of expected value:

- that the checks shorten the whole run where a task makes the model write much nested code. The development tasks of the larger project, on which the baseline lost 4.6 turns per run to unreadable files, showed it; the held-out tasks, on which it lost 2.3, did not (Section 7.8);
- that the optional layers add to the checks. On the storefront two measures order the four arms as features are added — turns on unreadable files 1.2, 0.8, 0.3, 0.1; runs ended by a limit 5, 4, 3, 1 of 18 — while turns, output tokens, passes and compute time do not, and no step between the arms was established with 18 runs per arm (Section 7.7); the compute-time saving of the watched REPL on the standalone tasks is established against the baseline and just short of it against the checks alone (p = 0.06 to 0.07; 7.1);
- a line of idiom at the right moment for the construct whose absence made a task large and fragile (`delay` for once-only computation): 6 of the 20 failed runs on the standalone tasks (Section 8.6);
- a completion check against the requirements stated in the task: 5 of the 20;
- explanations attached to the compiler's and the linter's most cryptic messages;
- the watchdog extended from test runs to any script the agent starts;
- test selection, so that automatic verification stays fast on large projects;
- everything about other models, other quantizations, larger code bases and longer sessions.

**5. What existing software should be reused?** Babashka as the runtime; edamame (reader with delimiter diagnostics), rewrite-clj (layout-preserving edits) and Cheshire, all bundled in it; clj-kondo for static analysis; the project's own test runner; the harness's own tools, prompts and extension or hook interface. clojure-mcp's REPL profile where a team already works against a live nREPL session: it is small (three tools, 1,100 tokens more in every request), the model used its evaluation tool, and it cut compute time on the larger project by 38% (p = 0.025); it left the turns and the delimiter problems where they were, and on the standalone tasks it changed nothing measurable (Sections 7.6, 7.7). Its full tool set shows that the mechanism recommended here works in a second implementation — its editing tools check delimiters on every write, and no project file was left unreadable in 16 runs — and that the packaging matters: with sixteen tool definitions and an unbounded REPL the output tokens of this model nearly doubled (+90%, p = 0.004; Section 7.6). splint for measuring idiom. MultiPL-E's Clojure problems (after repair of the prompts) for single-request probes.

**6. What new software should be developed?** Only what did not exist (Section 6.6): a delimiter repair that is restricted to what indentation decides and reports every change; the check that follows files instead of one edit tool; the test-run delta; the guard that makes any test run short, bounded and explained; a small evaluation server with safe reload; one thin adapter per harness; and the benchmark with its analysis.

**7. What should explicitly not be developed?**

- **An expression-level structural editor for this class of model.** In isolation it applied in 31 of 80 requests against 80 of 80 for exact-text edits, and more thinking made it worse (Section 7.4); offered next to text editing, form-level tools were used in 10 of 24 runs without measurable benefit (Section 7.1).
- **Retrieval infrastructure** (embeddings, vector stores, indexes) for projects of this size: a generated one-page map names 79% of the definitions a task changes for 1,500 tokens, and the agent's own `grep` finds the rest (Section 7.9). Given to the agent, the map shortened the search before the first change by 1.7 turns and changed nothing measurable in the run as a whole (Section 7.7).
- **Another harness.** The effect does not need one, and a harness is the expensive thing to maintain (Section 9).
- **A large catalogue of Clojure tools.** The model adopts one tool by itself, evaluation; a catalogue of sixteen adds 7,600 tokens to every request and, with an unbounded REPL in it, came with 90% more output (Section 7.6).
- **Model calls inside tools**, sub-agents and LLM-written summaries: they compete for the same single slot.
- **Constrained decoding** for syntax: it collides with thinking on this server, and repair leaves little for it to win.
- **A general idiom engine or automatic style fixes**: the linter finds one nit in every third or fourth solution (Section 7.5).
- **A fine-tuned model**, now (question 9).

**8. Which model and inference optimizations are worthwhile?** [M] The reasoning-effort setting is the one large lever found: in single requests thinking at low effort solves 129 of 161 problems against 100 without, and the default (high) solves 133 for 61% more output tokens, a difference that cannot be told from noise (Section 7.3). In agent runs it is a smaller lever: low effort saves 15–25% of the output tokens and switching thinking off about a third, the number of turns stays the same, and passes go from 43 of 48 to 26 and 25 of 32, which is neither established nor excluded; twelve of the thirteen failures at reduced effort are finished runs with a stated detail wrong. Keep the default effort where correctness counts. The checks neither need thinking nor replace it: their effect on unreadable files is the same at every setting, and with reduced effort the arm with checks passed as often as the baseline. Sampling settings moved nothing measurable (three variants on single functions, two on single edits). Keep the prompt prefix stable and do not send a seed (it disables the prefix cache on this server); keep the number of conversations per model slot at two to four. ⟨E20: context.⟩ Quantization, context size, parallel slots and speculative decoding could not be varied with the access given.

**9. Is model fine-tuning justified?** No, not on this evidence (Section 10): the syntactic costs are removed deterministically; the failures that remain are few and concentrated in two semantic areas for which a paragraph of context has not been tried; the task pool is two orders of magnitude too small; and the published gains from adapters are efficiency inside one frozen harness. The conditions under which a controlled experiment becomes worthwhile are listed in 10.4; the data pipeline for it exists and is verified up to the training step (`training/`).

**10. What is the smallest coherent initial release?** The command-line tool with the checks (on by default) and, behind switches, the guard, automatic verification and the two tools, all exactly as evaluated; the Pi extension and the hook command, each with a settings file tested inside the harness it is for; a README; the unit tests and the repair benchmark in CI. Form-level tools, the MCP server and the project map are left out or marked experimental (proposal, §11).

**11. How should it be distributed?** As one Babashka tool (source repository, installable with `bbin` or a package manager; a single uberjar exists), one file per harness (a Pi package; a settings snippet for hook-based harnesses), and the benchmark as a separate directory or repository with a one-command runner for any OpenAI-compatible endpoint. No service, no account, no model download.

**12. How can its effectiveness be verified independently?** By running the benchmark: tasks with hidden tests, the sandboxed runner, the configurations and every analysis script are in `bench/`; Appendix A gives the command for every table; all raw traces of this study are in `results/`. The repair benchmark needs no model at all. The honest test is a second model and a second code base, which this study could not provide.

**13. Why would the Clojure community adopt it?** Because it asks for nothing: no new workflow, no REPL to keep running, no prompt to maintain, no change of harness — the agent's tools look the same and their results get better. Because it is small, has two dependencies the community already trusts, and never changes a file without saying so. And because the claims come with the means to check them.

**14. How can the project remain simple and maintainable?** By keeping the rule that defined the prototype: the core contains only deterministic answers to questions the agent provably has, each one justified by a measurement; nothing that requires the model to change its habits goes into the core; every note the model can see is pinned by a test, and a change of wording is a release; adapters stay thin enough to rewrite in an afternoon when a harness changes its interface.

### 11.2 Roadmap

Ordered by measured impact first, then by information gained per unit of effort.

| # | Item | Why (evidence) | Effort |
|---|---|---|---|
| 1 | Package the release of question 10 | turns measured effects into something installable | days |
| 2 | Run the benchmark with two more local models and one hosted model; add a second code base and several times the tasks, with a held-out part | every result here is one model on small projects (Section 12.1), and the saving over whole runs that nine development tasks showed was absent on eight held-out ones (7.8): the evidence, not the tool, is what is short | days to weeks |
| 3 | [H] Repair notes that make a second look unnecessary: name an opening line that the edit deleted, the form that a removed closer would have ended, and an edit that the repair reversed | the model looks at the file again after 56% of all repairs (77% on the held-out tasks; 8% after a change without a repair), which there gave back about half of the turns the repairs saved (7.2, 7.8) | days, plus one experiment |
| 4 | Bounded execution for anything the agent runs, not only tests and evaluations | hangs are the largest remaining cost in the arms without a REPL (7.1; one storefront run lost to it, 7.7) | days |
| 5 | Keep automatic verification on after a slow run, with a selection of tests instead of switching itself off | one run lost to the present rule (7.1) | days |
| 6 | [H] Context for the two semantic areas: one line on `delay` for once-only computation, and an explanation attached to the compiler's `recur` message inside `lazy-seq` | 6 of 20 failed runs (concurrency), 37 lint findings in 12 runs (`recur`); the cheapest test of the largest remaining failure class | days, plus one experiment |
| 7 | [H] Completion check against the task's stated requirements | 5 of 20 failed runs on the standalone tasks; one failed run per arm on the held-out tasks changed a behaviour the task had said must stay (7.8) | 1–2 weeks with evaluation |
| 8 | Adapters verified inside Claude Code and Codex CLI; OpenCode plugin; ECA hooks | reach; two of three adapter defects were found only inside the harness (7.6) | days each |
| 9 | Leiningen, Kaocha, shadow-cljs test commands; Windows | reach | weeks |
| 10 | [H] Fine-tuning study under the conditions of 10.4 | efficiency, not capability | weeks, GPU |

### 11.3 Open hypotheses

What this study believes without having shown it, each with the experiment that would decide it. ⟨Rows marked E16, E14 and E17 to be updated from those results.⟩

| # | Hypothesis | Why it is believed | Experiment that would decide it |
|---|---|---|---|
| 1 | The effects carry over to other models, quantizations and code bases | they do not depend on the model choosing a tool; but the error distribution they answer is this model's | the benchmark as it is with two more local models and one hosted one; a second application |
| 2 | One line of context on `delay`, given when a task is about once-only computation, removes most of the concurrency failures | 6 of 8 concurrency failures hand-built what `delay` provides; the reference solution is a `delay` in an atom | the two concurrency tasks, with and without the line, ten runs each; and a check that the line is not applied where it does not fit |
| 3 | An explanation attached to the compiler's `recur` message inside `lazy-seq` saves the turns now spent on it | 37 such findings in 12 runs; the message names the symptom, not the cause | the lazy-sequence task with and without the explanation; turns in the compile-error state |
| 4 | A completion check against the requirements stated in the task reduces "done, tests green, requirement unmet" | 5 of 20 failed runs on the standalone tasks; further cases on the larger project (7.7) | needs a design first (a deterministic check of signatures and names quoted in the task, or one extra model turn); then all tasks, three runs |
| 5 | A watchdog for any process the agent starts removes the remaining runs lost to hangs | two runs lost to shell scripts that wait for ever (7.1, 7.7) | scripted scenarios, then the concurrency tasks |
| 6 | Test selection and a warm JVM keep automatic verification under two seconds on projects ten times larger | per automatic test run: 1.1 s at the median on the small projects, 2.3 s on average for the 76–82 tests of the larger one | open-source projects of 10k–100k lines: time per edit, and the same benchmark design |
| 7 | Other names or descriptions change how often optional tools are chosen | form tools were chosen in 10 of the 24 runs that offered them | description variants of one tool, same tasks |
| 8 | A repair note that names the opening line an edit removed, and the form a removed closer would have ended, shortens recoveries and disputes | 6 of the 14 wrong repairs follow an edit that deleted a line that opens a form; four right repairs were disputed, one for ten turns; four repairs exactly reversed the model's edit, three of them rightly; the model looks at the file again after 56% of all repairs. Refusing to repair was replayed offline for both situations and does not pay (7.2) | the new wording replayed on the edits of the wrong, the disputed and the reversed repairs; then the share of repairs followed by a look, in an agent experiment |
| 9 | A style linter's findings attached to edits improve idiom at no cost in turns | 0.24 new style findings per passing run, concentrated in two rules (7.5) | ⟨E14⟩; then an agent arm |
| 10 | Telling the model that a response is its only one makes single edits more complete | incomplete follow-up: 12 items gained, 2 lost (7.4) | finish E09b |
| 11 | Lower reasoning effort with the checks costs fewer tokens at the same pass rate | single requests: low effort loses 4 of 161 problems and saves 38% of the output. Agent runs with the checks (E16): low effort −25% output tokens (p = 0.060), 14 of 16 passed against 23 of 24 at default effort (p = 0.57) (7.3) | open: the saving is there, the pass rate is undecided; the same comparison interleaved, with three times the runs |
| 12 | On projects of 100k lines a map no longer fits and keyword ranking over definitions, then fusion with embeddings, is the order in which to add retrieval | offline ranking on one small project (7.9) | a benchmark on a large code base with symptom-style tasks |
| 13 | Fine-tuning inside the frozen harness buys efficiency (fewer turns), not capability | published results in other languages (Section 10) | the conditions of 10.4: several hundred verified tasks, a GPU, held-out evaluation |
| 14 | Checking against schemas (malli, spec) at the edit would catch data-shape errors early | two storefront tasks turn on data shapes behind an HTTP layer | not designed |
| 15 | The optional layers (watched REPL, automatic test runs, project map) each add to the checks on a larger project | on the storefront two measures order the four arms as features are added (turns on unreadable files, runs ended by a limit), the others do not, and no step is established (7.7) | the storefront development tasks with `check` and `auto-repl+map` only, with several times the runs used here: the differences seen (turns −11%, runs ended by a limit 1 against 5 of 18) are too small for 18 runs per arm |
| 16 | A larger turn budget changes the comparison on the larger project | 8 of 18 baseline runs were cut off at 40 turns, all in a passing state (12.1) | the same arms with 80 turns |
| 17 | The checks shorten whole runs where a task makes the model write much nested code, and not otherwise | development tasks: baseline 4.6 turns per run on unreadable files, runs with checks 14% shorter; held-out tasks: 2.3 turns, runs not shorter (7.8). Two task sets, chosen for other reasons | new tasks in two groups that differ in how much test code has to be written, the checks alone against the baseline, enough runs to see a difference of two turns |
