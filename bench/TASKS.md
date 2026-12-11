# Task format

Every task lives in `bench/tasks/<tier>/<task-id>/`:

```
task.edn     metadata + the exact prompt the agent receives
repo/        initial project state (everything the agent can see)
hidden/      overlay copied over the agent's final workspace before evaluation
solution/    reference overlay — used only by `validate`, never shown to an agent
```

A task may build on a shared base project: `:base "_bases/storefront"` copies that directory
first and then applies `repo/` as an overlay (e.g. to inject a bug or remove a feature).

## task.edn

```clojure
{:id       "sf-03-bulk-discount"      ; unique, also the directory name
 :tier     :agentic                   ; :smoke | :agentic | :edit | ...
 :category :bugfix                    ; see categories below
 :split    :dev                       ; :dev | :val | :test (held out)
 :title    "One-line human description"
 :base     "_bases/storefront"        ; optional
 :project  "storefront"               ; directory name of the workspace (default "project")
 :prompt   "What the user asks, written the way a developer would ask it."
 :eval     {:cmd "clojure -M:test" :timeout-s 240}   ; optional, this is the default
 :tags     [:multimethod :malli]}
```

Categories: `:bugfix :feature :refactor :rename :debug :tests :macro :protocol :multimethod
:lazy :state :schema :simplify :interop :cljc :edn :comprehension`.

## Rules for task authors

1. **Fail before, pass after.** `bb -m bench.run validate --tasks <id>` must report OK: the hidden
   tests fail on `repo/` and pass on `repo/ + solution/`.
2. **The prompt is the whole specification.** Hidden tests may only check behaviour that the
   prompt states or that any reasonable reading implies (existing behaviour must keep working).
   Names, arities and data shapes that hidden tests depend on must be given in the prompt or
   already exist in the repo. No trick requirements.
3. **Hidden tests replace, not extend, files of the same name.** If `hidden/test/foo_test.clj`
   exists it overwrites the agent's copy, so agent edits to tests cannot make a wrong solution pass.
   Put task-specific hidden tests in files whose names the agent is unlikely to create
   (`*_hidden_test.clj`), and include pristine copies of the visible tests that must still pass.
4. **No leakage.** Nothing in `repo/` (comments, test names, git history) may reveal the fix.
   `solution/` and `hidden/` are never copied into the agent's workspace; the tasks directory is
   root-only (0700) and agents run as unprivileged users.
5. **Deterministic and offline.** Tests may not depend on wall-clock time, randomness without a
   fixed seed, or the network. All dependencies must be pre-fetched into `/opt/clj-cache`
   (`GITLIBS=/opt/clj-cache/gitlibs clojure -Sdeps '{:mvn/local-repo "/opt/clj-cache/m2"}' -P -M:test`,
   then `chmod -R a+rX /opt/clj-cache`).
6. **Realistic repos.** Each repo has `deps.edn` with a `:test` alias (cognitect test-runner),
   a `.gitignore`, and an `AGENTS.md` that states how to run the tests — the same information a
   real project gives an agent.
7. **Reference solutions are the supervisor's work**, kept strictly apart from anything the
   evaluated model produces.
