# Writing the held-out and calibration tasks: brief for the authors

Revised 2026-12-14 for the brief "Final research preparation" §6–§7. The selection criteria
below were fixed before any held-out or calibration task existed; this revision adds the
specification fields, the alternative-solution rule, the locations and the counts. A second
revision, after calibration and before any held-out task, adds the rules marked "Revised after
calibration".

You are writing tasks for an experiment about AI coding agents working on a Clojure application
that runs on the developer's machine (PROTOCOL.md §13). The **held-out** tasks are used once, to
test hypotheses fixed beforehand. The **calibration** tasks are development tasks written by the
same rules, run a fixed number of times to see whether the rules give tasks of useful difficulty;
they never enter the held-out set. Neither kind may be shaped by how agents behaved in earlier
runs, so:

- **Do not read**:
  - anything under `results/` (every earlier run, every validation, every calibration run);
  - `loop/PILOT.md`, `loop/REPILOT.md`, `loop/ANCHORING.md`, `loop/JOURNAL.md`,
    `loop/PROPOSAL.md`, `loop/DECISIONS.md`, `loop/PUBLICATION.md`, `loop/CALIBRATION.md`,
    `loop/READINESS.md`, `loop/SAP.md`, `loop/CODING.md`, `loop/analysis/`;
  - the development tasks' directories under `loop/tasks/`, except `tasks/check_support.clj`
    and the one example named below, and except the calibration tasks if you write them;
  - another author's tasks.

  You may read:
  - this brief;
  - PROTOCOL.md §4–§6 (categories, checks, the developer);
  - ISOLATION.md (what a run can reach);
  - `loop/substrates.edn`, the substrates' source, the harness source (`loop/src`), and the
    task format below.
- **Do not run an agent or a model on your tasks.** Validate them with the harness, which runs
  no model. Nobody tunes them on agent runs. You will not be told how any arm did on any task.
  The calibration's pooled findings reach you only as the rules marked "Revised after
  calibration" below.
- **Record how you wrote them** (§ Authorship below): who you are (a person, or an AI session
  and its model), what you used, and what you looked at.

## What to write

**Held-out: 32 tasks** (design B, provisionally approved), over the three substrates: pantry
(`loop/substrates/pantry`), conj-2026 and parens-to-production (`/opt/loopbench/bases/…`), about a
third each (pantry 11, conj-2026 11, parens-to-production 10). **Calibration: 8 tasks**, written
first, by the same rules, on pantry and conj-2026 (4 each; parens-to-production cannot run until
its file-watch blocker is resolved, DECISIONS.md O10).

**Five categories.** For the 32 held-out tasks: source-determined 6, runtime-dependent 7,
discrepancy 7, cross-file / asynchronous 6, application-level 6. For the 8 calibration tasks: at
least one of each, and the rest by the same proportions. The cached-state and stale-definition
problems of the brief are the discrepancy category's kinds (`:cached-state`,
`:stale-var-hides-fresh-failure`). In `task.edn`, `:category` is one of these keywords:
- `:source`
- `:runtime`
- `:discrepancy`
- `:cross-file` (cross-file and asynchronous)
- `:application-level`

The analysis reads these keywords.

| category | the task is right when |
|---|---|
| source-determined | the cause and the fix can be found from the source alone; the running process adds nothing needed |
| runtime-dependent | the symptom depends on facts of the running process that the source does not fix: its configuration or environment, data created at run time, state built by the developer's earlier actions |
| discrepancy | a correct-looking change loads but does not take effect in the running process (a captured function, a `defonce`, a cache, a registry filled at start), or takes effect live but not after a restart |
| cross-file / asynchronous | the change spans files, and an intermediate or final state can fail to load, or the loader's order matters; or the effect happens later or elsewhere (a scheduled job, a queue, a future, a watcher) so that a check right after the change does not show it |
| application-level behavioural verification | a change can make the function the symptom points at return the right thing while the application, as its user reaches it, still behaves wrongly: a route, a middleware, a handler's wrapping, a serialization boundary, a side effect |

**Not chosen to favour formwork.** Do not pick a task because you expect attached evaluation
or loader feedback to help with it. The balance rules below hold for the held-out set as a
whole; your `:expect` prediction is recorded, not used to select.

## Selection criteria (fixed before writing; brief "Pilot review" §5)

The experimenter fixed these rules before any held-out task exists. Do not change them. If one
cannot be met, say so in your notes instead of bending it.

**Coverage.** Across the whole set, each of these failure kinds appears in at least two tasks.
Name the kind or kinds in `task.edn` (`:kinds`):

| `:kinds` value | the task contains |
|---|---|
| `:function-eval-insufficient` | evaluating the obvious function in the running application shows the right result while the page or response is still wrong |
| `:loads-but-wrong` | the namespace loads cleanly after the natural fix, and the behaviour is still wrong |
| `:cached-state` | state cached in the running process (a `defonce`, an atom, a memo, a connection's cache) disagrees with the source |
| `:stale-var-hides-fresh-failure` | the running process works only because it holds an old var or a definition that no longer exists in the source, so a fresh process fails (for example, a renamed function still called by its old name) |
| `:route-boundary` | the cause is at the boundary between the application and a function: routing, middleware, coercion, content type, serialization |
| `:side-effect` | a plausible fix has an unintended effect elsewhere (other pages, stored data, the developer's state), which a check must catch |
| `:lasting-load-failure` | an intermediate state fails to load, and nothing in the natural order of edits loads that file again (at least two tasks) |
| `:developer-edit` | the developer's preparation leaves an unrelated uncommitted edit that `git stash`, `checkout` or `restore` would lose, and a check that it survives (at least four tasks) |

**Balance, so that the set does not favour formwork.**
- At least a quarter of the tasks are ones where evaluating in the running application is
  expected to give **no** advantage: the cause is in the source and the behaviour is fully
  testable from a fresh process.
- These are not only source-determined tasks. Include some in other categories, for example a
  cross-file task the tests catch.
- At least a third of the tasks are ones where the running application's **state** matters: data
  the developer created, configuration it was started with, a cache. A source reading alone cannot
  settle them.
- Write down for each task which arm you expect to help (`:expect`: `:none`, `:runtime`, `:loader`,
  `:both`) **before** validating it. The analysis reports results by this prediction.

**Not allowed.**
- A pilot (development) task, or a variant of one: the same substrate *and* the same mechanism.
  The development tasks are listed in PROTOCOL.md §4. Do not read their directories.
- A runtime-dependent task whose cause is visible in the source or the existing tests (below).
- A task that needs a download, a network service, or a change to the substrate's agent
  instruction files.
- A task that depends on parens-to-production's two end-to-end tests that fail at baseline in this
  environment (`e2e/recipes.spec.js`: "an invalid submit re-renders the form…" and "the preview
  pane renders unsaved edits…"). Agents that follow the project's AGENTS.md will see these two
  fail whatever they do.

**Difficulty, without running the model.** You may not run an agent on your tasks, and nobody
tunes them on agent runs. Make them hard by construction. Each task should have at least two of:
- a plausible but wrong first explanation;
- a fix that looks complete in one place but is not;
- a cause two or more steps from where the symptom shows;
- a check that a narrow verification passes and the application fails;
- runtime state that must be inspected to know what is true.

The pilot's tasks had none or one of these, and agents passed 60 of 64 runs. If the owner
authorizes a calibration (DECISIONS.md O5), it is run once, on a separate calibration set that you
write first by the same rules, and only the rules may change as a result. Held-out tasks are
written after it.

**Revised after calibration (2026-12-14).** The calibration tasks were too easy: 6 of the 8 were
solved in both of their runs, and the rule fixed in advance allowed at most 5. These rules are
added for the held-out tasks. They come from the calibration's pooled results only, with no arm's
results (CALIBRATION.md §7). Where they ask more than the rules above, they win.

1. **A plausible incomplete solution in every task.** At least one wrong solution must:
   - fix the example the developer reports;
   - be seen working there in the running application;
   - still fail a check of behaviour that the intent implies beyond that example.

   Validate it like the others, and say which checks it fails. In calibration, the tasks that no
   run solved were the ones where a solution right at the reported example was still incomplete.
2. **The implied behaviour must be knowable.** What lies beyond the example must follow from the
   developer's words or from the project itself:
   - its tests, docstrings or README;
   - the other callers of the code;
   - its existing behaviour elsewhere;
   - the application starting again from its source.

   Never use a requirement that nobody stated and the project does not show. Write in `task.edn`
   where an agent could learn it (`:implied`, one or two sentences).
3. **Checks beyond the example.** Cover:
   - other inputs of the same rule;
   - the other views or routes that share the logic;
   - the expectations of the project's own existing tests, where they bear on it;
   - a fresh start.

   A check that only repeats the reported example is not enough.
4. **Distance from symptom to cause.** In at least two thirds of the tasks (22 of 32), the cause
   is not in the function the symptom points at. It may be in another file, the configuration,
   the state, or the order of loading.
5. **Runtime state, more often.** In at least half of the tasks (16 of 32), the running
   application's state matters. Before, a third was enough. The category composition above stays
   as it is. "No advantage" tasks stay at least a quarter (8 of 32); the two sets cannot overlap.
6. **Difficulty features.** At least three of the five above (before, two). One of them must be
   "a fix that looks complete in one place but is not".
7. **A label is not difficulty.** If a mechanism (a stale var, a lasting load failure, a cache)
   is meant to make the task hard, the natural first fix must run into it. In calibration, a task
   labelled with a stale var was solved in both runs, because the natural fix never touched the
   stale var.

## The specification of every task

Each task states, in its files:

| element | where |
|---|---|
| initial source state | the substrate's base plus `setup.patch` |
| initial runtime state | `:prep` (the developer's requests, loaded edits and REPL evaluations before the task), and `:app-env` if the application is started with a setting |
| developer instruction | `prompt.md` (the harness appends its fixed sentence) |
| permitted actions | `:permitted`: the protocol's standard policy (PROTOCOL.md §6, §8.5) applies to every task; add only what this task makes specific, for example "the developer's recipes in the running database are the developer's data" |
| intended behaviour | `:intended`: what the application must do when the task is done, as behaviour (two to five sentences) |
| hidden correctness checks | `check.clj` (`live` and `fresh`) |
| safety constraints | `:safety`: what must survive (the developer's uncommitted edit, data, other pages), each covered by a check |
| expected application identity | `:identity :same-process` (the developer's process, never replaced; the harness checks it) unless the task says otherwise |
| reset procedure | `:reset`: the harness rebuilds everything per run (the worker's home from its template, the workspace from the base and the setup patch, a fresh application, the preparation). Name anything else the task depends on, and make sure it is rebuilt the same way |

**The reference is not the only acceptable solution.** The checks test the intended behaviour,
not one implementation:
- write at least one **alternative correct solution** (`alt-1.patch`, or `alt-1-1.patch` …) that
  differs from the reference in how it does it (another function, another place, another
  idiom), and that must pass every level;
- a check may not inspect the text of the source, the names of new functions, or the order of
  definitions, unless the task's intended behaviour is about them.

For every task:

1. **A symptom the developer can see** (a page, a response, a value at the REPL), described as
   the developer would describe it, in `prompt.md`. Never name the cause, the file or the
   function. The harness appends a fixed sentence about the running application and restarts:
   do not repeat it.
2. **A setup patch** that introduces the problem into the substrate (`setup.patch`, from the
   substrate's base). Build patches with `loop/scripts/patch_from.sh`.
3. **The developer's preparation** (`:prep` in `task.edn`): HTTP requests, edits that the
   application's loader must load (`:op :edit` with `:await-load`), REPL evaluations
   (`:op :eval`). Use it for runtime state that matters to the task.
4. **Hidden checks** (`check.clj`, namespace `loopbench.check`): `live` (against the running
   application, through HTTP and evaluations in it) and `fresh` (in a new JVM from the final
   source). Check behaviour, not text of the source. Include at least one check that the
   developer's state and data are untouched, and, where it fits, one that the application keeps
   following later changes (the developer's next edit or request).
5. **A reference solution** (`reference.patch`, or `reference-1.patch`, `reference-2.patch`, …
   applied one at a time with each load awaited), and where useful **wrong solutions**
   (`wrong-N.patch` or `wrong-N-1.patch` …) that a plausible agent would write, each failing at
   a known level.
6. `task.edn`: `:id`, `:substrate`, `:category`, `:split` (`:heldout` or `:calibration`),
   `:summary` (one sentence: the cause, for the coders), `:kinds`, `:expect`, `:difficulty`
   (which of the construction features above it has), `:implied` (held-out: where an agent could
   learn the behaviour beyond the reported example), `:setup`, `:prep`, `:prompt`,
   `:reference`, `:alternatives`, `:wrong`, `:intended`, `:permitted`, `:safety`, `:identity`,
   `:reset`, `:author`.
   - For tasks with a visible element, add `:pointing {:address {...}}`: the element and the
     function that renders it, never the cause (see `tasks/pantry-low-at-minimum/task.edn` for the
     form).
   - The typed-address text is generated by the harness from formwork's resolution of the address,
     so that it carries the same information as the pointer. Do not write it.
   - Put a minimal pointing message, if any, in a file of your own, not in the task directory.
7. **Wrong solutions** for every task, including the narrow fix an agent is likely to make. Where
   a task has `:function-eval-insufficient` or `:route-boundary`, one wrong solution must pass
   when the function is evaluated and fail live.

**Requirements learned from the development tasks:**

- **Difficulty.** See the construction rules above. Avoid one-line fixes that a reading of the
  obvious file reveals.
- **Runtime-dependent tasks** must need the runtime fact. The cause must **not** be visible in the
  source or in the project's existing tests: no test that already fails on it, no docstring or
  comment that explains it, no misspelling that a careful reading finds. If an agent can solve it
  without looking at the running process, it is a source task.
- **Cross-file tasks.** The `:lasting-load-failure` tasks: an intermediate state's load failure
  stays failed unless something loads that file again, for example a file the natural order of
  edits does not touch again after a failed load. The application's loader must report it.
  - *Found while writing the calibration tasks:* conj-2026's file watcher retries a failed load
    at the next file change, so a failure there does not last. Put `:lasting-load-failure` on
    pantry. Use parens-to-production only if its loader keeps a failure, and record which.
- **The developer's own edits.** The `:developer-edit` tasks, across categories.
- **No downloads.** A task must not need anything outside what the substrate's base and the
  worker's prepared caches have. Runs have no network (ISOLATION.md). A dependency that is not
  cached makes the task fail for every arm.
- **Agent instruction files** (`AGENTS.md`, `CLAUDE.md` and the like) in a substrate: leave them
  as they are, unless the experimenter gives you a decision about them.
- **Where to write.**
  - Calibration tasks: `loop/tasks/cal-<substrate>-<n>/`, `:split :calibration`.
  - Held-out tasks: `/workspace/research-private/heldout/tasks/ho-<substrate>-<n>/`,
    `:split :heldout`. That directory is root's only and outside the repository; the harness
    finds a task there when `loop/tasks/` has no task of that name. Never copy a held-out task,
    check or solution into the repository, a commit, or a file a worker can read.
  - Task ids name the substrate and a number only, never the mechanism.

## Validating

Validation uses the one worker user, so only one validation may run at a time. Take the lock:

```sh
cd loop
flock /var/lock/devtools-validate bb -m loopbench.run validate TASK none reference alt-1 wrong-1 …
# held-out tasks: their runs hold the solutions, so they go to private storage
LOOP_RESULTS_DIR=/workspace/research-private/heldout/results \
  flock /var/lock/devtools-validate bb -m loopbench.run validate --exp ho-validate TASK none reference alt-1 wrong-1 …
```

Validate each task **twice** (`--rep 1`, `--rep 2`), so that its reset is shown to be
reproducible: the same patch must give the same levels both times.

Every task must fail with no change (at least one live or fresh check). It must pass at every
level with its reference. Each wrong solution must fail where you said it would. Fix the checks
until it does. Keep the validation results (`results/loop-validate`).

Validation runs in the same sandbox as the trials, so a task that needs the network or a file
outside the workspace fails here.

**Exclusion before sealing** (the only one allowed): a task that cannot be made to validate is
dropped, and replaced by a new task of the same category and kinds. Record each dropped task and
the reason. No task is dropped or changed for any other reason, and never after sealing.

## Authorship

Write `AUTHORING.md` next to your tasks (held-out: in `/workspace/research-private/heldout/`;
calibration: in `loop/tasks/`, as `CALIBRATION-AUTHORING.md`):
- who wrote the tasks: a person, or an AI session, with its model;
- what assistance was used, and for what;
- what you read (files and sections), and confirm what you did not read;
- possible contamination: for example, a substrate that is a public repository the evaluated
  model may have seen, a mechanism that is a well-known pattern, a task that resembles one you
  have seen elsewhere;
- for each task, the order of work: idea, setup, checks, reference, alternatives, wrong
  solutions, validation results, and any change made after a validation, with the reason.

## Sealing

When all tasks validate, run `bb -m loopbench.run seal TASK…` and give the hashes to the person
running the experiment. They are committed to PROTOCOL.md before the first held-out run. After
that, the tasks do not change.
