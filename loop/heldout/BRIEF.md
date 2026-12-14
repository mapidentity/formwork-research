# Writing the held-out tasks: brief for the author

You are writing the **held-out** tasks of an experiment about AI coding agents working on a
Clojure application that runs on the developer's machine (PROTOCOL.md §13). Your tasks are used
once, to test hypotheses fixed beforehand. They must not be shaped by how agents behaved in
earlier runs, so:

- **Do not read**:
  - `results/loop-pilot-*`, `results/loop-try`, `results/loop-repilot`, `results/loop-scripted`;
  - `loop/PILOT.md`, `loop/REPILOT.md`, `loop/ANCHORING.md`, `loop/analysis/`;
  - the development tasks' checks, beyond `tasks/check_support.clj` and the one example named
    below.

  You may read:
  - this brief;
  - PROTOCOL.md §4–§6 (categories, checks, the developer);
  - ISOLATION.md (what a run can reach);
  - `loop/substrates.edn`, the substrates' source, and the task format below.
- Do not run an agent on your tasks. Validate them with the harness, which runs no model.

## What to write

As many tasks as the experimenter gives you: 24, 32 or 48, depending on the design the owner
chooses. They are spread over at least three substrates: pantry (`loop/substrates/pantry`),
conj-2026 and parens-to-production (`/opt/loopbench/bases/…`). Use a fourth if you can.

**Five categories**, in equal shares as far as the number allows. The experimenter gives you the
counts.

| category | the task is right when |
|---|---|
| source-determined | the cause and the fix can be found from the source alone; the running process adds nothing needed |
| runtime-dependent | the symptom depends on facts of the running process that the source does not fix: its configuration or environment, data created at run time, state built by the developer's earlier actions |
| discrepancy | a correct-looking change loads but does not take effect in the running process (a captured function, a `defonce`, a cache, a registry filled at start), or takes effect live but not after a restart |
| cross-file / asynchronous | the change spans files, and an intermediate or final state can fail to load, or the loader's order matters; or the effect happens later or elsewhere (a scheduled job, a queue, a future, a watcher) so that a check right after the change does not show it |
| application-level behavioural verification | a change can make the function the symptom points at return the right thing while the application, as its user reaches it, still behaves wrongly: a route, a middleware, a handler's wrapping, a serialization boundary, a side effect |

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
6. `task.edn`: `:id`, `:substrate`, `:category`, `:split :heldout`, `:summary` (one sentence: the
   cause, for the coders), `:kinds`, `:expect`, `:difficulty` (which of the construction features
   above it has), `:setup`, `:prep`, `:prompt`, `:reference`, `:wrong`.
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
- **The developer's own edits.** The `:developer-edit` tasks, across categories.
- **No downloads.** A task must not need anything outside what the substrate's base and the
  worker's prepared caches have. Runs have no network (ISOLATION.md). A dependency that is not
  cached makes the task fail for every arm.
- **Agent instruction files** (`AGENTS.md`, `CLAUDE.md` and the like) in a substrate: leave them
  as they are, unless the experimenter gives you a decision about them.
- **Where to write.** Create your tasks under the directory the experimenter gives you. The
  worker users must not be able to read it; the harness reads tasks as root.

## Validating

```sh
cd loop
bb -m loopbench.run validate TASK none reference wrong-1 …
```

Every task must fail with no change (at least one live or fresh check). It must pass at every
level with its reference. Each wrong solution must fail where you said it would. Fix the checks
until it does. Keep the validation results (`results/loop-validate`).

Validation runs in the same sandbox as the trials, so a task that needs the network or a file
outside the workspace fails here.

**Exclusion before sealing** (the only one allowed): a task that cannot be made to validate is
dropped, and replaced by a new task of the same category and kinds. Record each dropped task and
the reason. No task is dropped or changed for any other reason, and never after sealing.

## Sealing

When all tasks validate, run `bb -m loopbench.run seal TASK…` and give the hashes to the person
running the experiment. They are committed to PROTOCOL.md before the first held-out run. After
that, the tasks do not change.
