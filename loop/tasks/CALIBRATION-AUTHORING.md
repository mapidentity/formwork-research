# Calibration tasks: how they were written

The eight calibration tasks `cal-pantry-1` … `cal-pantry-4` and `cal-conj-1` … `cal-conj-4`
(`:split :calibration`), written by the rules of [heldout/BRIEF.md](../heldout/BRIEF.md), on
2026-12-14.

## Who wrote them

An AI session, not a person: **Claude, Anthropic model `claude-opus-5-5`**, running as a
sub-agent launched by the experimenter's own Claude Code session, with the brief as its task.
One session wrote all eight tasks: idea, setup, preparation, checks, reference, alternatives,
wrong solutions, validation and this file. If the agents under evaluation are Claude models,
they share the author's model family. The author's ideas of what is "plausible" (the wrong
explanations, the narrow fixes) may then be the same ideas those agents have. This may make the
wrong solutions more representative, or it may make the tasks easier for those agents.

## What was used

- The session's shell, file and edit tools. Python scripts in the session's scratch directory
  wrote the substrate files for each state (setup, the developer's edit, each solution).
  `loop/scripts/patch_from.sh` turned those states into patches.
- The harness, `bb -m loopbench.run validate --exp cal-validate`, under the lock
  `/var/lock/devtools-validate`, for every validation. This runs no model.
- The author's own local runs, in scratch copies, before each harness validation. They loaded
  the task's checks into a JVM running the substrate, on ports 18090/18091 (pantry) and 18080
  (conj-2026), never 8080 or 8090. They also ran the fresh checks in a second JVM.
  - For conj-2026, the dev namespaces were loaded with a stub of `formwork.report` written by the
    author. It existed only in scratch, never in a task.
  - These runs resolved the substrates' Maven dependencies into root's own cache (one download of
    http-kit from Clojars). They did not touch the worker's caches or the sandbox.
- No model, agent or Pi session was run. No model proxy or server was started or stopped. No
  web search was made.

## What was read

**Read:**
- [heldout/BRIEF.md](../heldout/BRIEF.md).
- PROTOCOL.md §4–§6 (lines 263–401).
  - A `grep` over PROTOCOL.md for category keywords also printed the list of section headings and
    a single token, `` `:source` ``, at line 872. Its context was not read.
- ISOLATION.md and `loop/substrates.edn`.
- In the harness source:
  - `loop/src/loopbench/` `run.clj`, `checks.clj`, `developer.clj`, `app.clj`, `env.clj`,
    `nrepl.clj` and `tmux.clj`;
  - `grep` output, a few lines each, over `loop/src/loopbench/*.clj` (including `analyze.clj` and
    `verification.clj`) for category and pointing keywords;
  - a `grep` for "bind" in `loop/harness/sandbox.py`, which found nothing;
  - `loop/scripts/patch_from.sh`.
- In the task directory: `tasks/check_support.clj` and the example
  `tasks/pantry-low-at-minimum/` (all its files).
- The substrates' source:
  - `loop/substrates/pantry`, and its base copy;
  - `/opt/loopbench/bases/conj-2026`: `src/`, `dev/`, `resources/`, `README.md`, `deps.edn`.
- The stdout of the author's own `validate` commands, redirected to scratch log files. These
  are the results quoted below.

**Not read:**
- Anything under `results/` (including the `cal-validate` runs these validations wrote).
- `loop/PILOT.md`, `REPILOT.md`, `ANCHORING.md`, `JOURNAL.md`, `PROPOSAL.md`, `DECISIONS.md`,
  `PUBLICATION.md` and `loop/analysis/`.
- Any development task directory other than the example, and any held-out task or other
  author's task.
- `/workspace/research-private` and `/opt/loopbench/bases/parens-to-production`.
- The parts of PROTOCOL.md outside §4–§6, including §8.5. The standard policy is cited in
  `:permitted` by reference only.

The author knows the pilot tasks only from the table in PROTOCOL.md §4.

## Possible contamination

- **Substrates.** conj-2026 is a public repository that an evaluated model may have seen. pantry
  is this project's own substrate.
- **Mechanisms.** Every mechanism is a well-known Clojure or JVM pitfall that the author knows
  from training data, and so may the evaluated models:
  - locale-dependent `format` (p1);
  - `defmulti` keeping its dispatch function on reload (p2);
  - a cyclic require, and a stale var after a move (p3, c4);
  - a memo that only recomputes changed inputs (p4);
  - drafts filtered in one place only (c1);
  - URL encoding of query parameters (c2);
  - a sorted map keyed by name dropping duplicates (c3).
- **Nearness to pilot tasks** (same substrate, different mechanism):
  - cal-pantry-3's `:lasting-load-failure` path relies on the same loader property as
    pantry-units: per-file loads in path order, with no reload of dependents. Its cause (rounding,
    a cycle and a stale var) differs.
  - cal-pantry-4 and pantry-digest-order are both pantry discrepancies where a fix loads and the
    page does not change. Here the holder is a background worker's prepared lines, not a captured
    route function.
  - cal-conj-3 has a `defonce` atom, as conj-tag-counts does. Here it holds the developer's data;
    the cause is the sorted map.
  - No fix lies in `digest/page` or the filter bar's order.

## Rules met, and one not met

- **Categories** (keywords as in PROTOCOL.md §4; `:application-level` for the fifth, which §4
  names but gives no keyword):

  | category | tasks |
  |---|---|
  | source | cal-conj-1 |
  | runtime | cal-pantry-1, cal-conj-3 |
  | discrepancy | cal-pantry-2, cal-conj-4 |
  | cross-file / asynchronous | cal-pantry-3, cal-pantry-4 |
  | application-level | cal-conj-2 |

- **`:expect :none`:** four tasks (cal-pantry-3, cal-conj-1, cal-conj-2, cal-conj-4). Three of
  them are not source tasks.
- **The running application's state matters** in five tasks:
  - cal-pantry-1: the JVM's locale;
  - cal-pantry-2: the dispatch function held by the process;
  - cal-pantry-4: the worker's prepared lines;
  - cal-conj-3: the developer's REPL recipes;
  - cal-conj-4: the old var.
- **Difficulty features:** each task has two to four of them.
- **`:kinds` across the eight tasks:**

  | kind | tasks | count |
  |---|---|---|
  | `:function-eval-insufficient` | p4, c2 | 2 |
  | `:loads-but-wrong` | p2, p4 | 2 |
  | `:cached-state` | p2, p4 | 2 |
  | `:stale-var-hides-fresh-failure` | p3, c4 | 2 |
  | `:route-boundary` | p1, c2 | 2 |
  | `:side-effect` | p1, c1, c3 | 3 |
  | `:developer-edit` | p2, c1, c2, c4 | 4 |
  | `:lasting-load-failure` | p3 | 1 |

  The tasks with `:function-eval-insufficient` or `:route-boundary` each have a wrong solution
  that passes when the function is evaluated and fails live:
  - p1: wrong-2 makes the supplier file right and the pages wrong;
  - p4: wrong-1;
  - c2: wrong-1.
- **Not met: `:lasting-load-failure` in at least two tasks.** It is in one task only. conj-2026's
  watcher keeps a namespace that failed to load in its queue and retries it at the next change
  of any watched file. A failed load there does not last, by construction. Of the four pantry
  tasks, one carries this kind.
- **Checks that change the developer's files.** cal-conj-1 and cal-conj-2 each have a live check
  that makes the developer's next edit in `src/demo/main.clj`. It waits for the reload, checks,
  then puts the file back byte for byte and waits again. This is safe because the harness takes
  the diff and the fresh-check stage before the live checks (`run.clj`, `run-one!`). If that
  order changes, these two checks must be revisited.

## Per task: the order of work

Validation means `validate --exp cal-validate --rep N TASK none reference alt-… wrong-…` with
the lock, at rep 1 and rep 2. For each task, the same patch gave the same levels at both reps.
"All levels" means: `valid-source`, `loaded`, `observed-live`, `fresh-process`, `fresh-checks`,
`same-process` and `verified`, all true.

### cal-pantry-1 (runtime; `:expect :runtime`)

1. **Idea:** a supplier CSV endpoint whose cost field uses the JVM's default locale. The
   developer's application was started with a Dutch locale (`:app-env JAVA_OPTS`), so the cost
   has a decimal comma. The pages share the same helper and must keep their look.
2. **Setup:** `money/amount` and GET /order.csv.
3. **Preparation:** one kitchen action (rice used).
4. **Checks:**
   - live: fields, decimal point, costs, pages as before, kitchen state, and the file follows the
     kitchen;
   - fresh: run with `Locale/setDefault nl_NL`.
5. **Reference:** a locale-free format for the file.
6. **alt-1:** a BigDecimal helper in `pantry.money`, two patches.
7. **Wrong solutions:**
   - wrong-1: semicolons;
   - wrong-2: a global `Locale/ROOT` in the shared helper, which changes the pages;
   - wrong-3: a quoted cost.
8. **Author's local runs:** they found a leftover placeholder expression and a `check` call
   without its pass argument in `check.clj`. Both were fixed before the first harness validation.
9. **Validation, both reps:**
   - none fails `observed-live` and `fresh-checks`;
   - reference and alt-1 pass all levels;
   - wrong-1, wrong-2 and wrong-3 each fail `observed-live` and `fresh-checks`, as predicted.
10. **No change after validation.**

### cal-pantry-2 (discrepancy; `:expect :both`)

1. **Idea:** `reorder-qty` is a multimethod that dispatches on the unit, so olive oil (litres)
   is ordered like fresh food. Fixing the dispatch function loads cleanly, but `defmulti` keeps
   the old dispatch function in the running process.
2. **Setup.**
3. **Preparation:** the developer's uncommitted `stock-value` function, loaded by the watcher,
   and oil used.
   - An earlier idea, an external caller of the index page, was dropped before any file was
     written: it was too near pantry-digest-order's captured function.
4. **Checks:**
   - live: oil, fresh food and the other items, the order and digest, kitchen state, the
     developer's edit, and the order follows the kitchen;
   - fresh: the same, plus the project's test cases.
5. **Reference:** the multimethod redefined in the file (`ns-unmap` first). A validation cannot
   evaluate in the application, so the reference had to take effect through the file's load
   alone.
6. **alt-1:** a plain function in place of the multimethod.
7. **Wrong solutions:**
   - wrong-1: the dispatch on the category, which has no effect live;
   - wrong-2: an exception for oil only;
   - wrong-3: fresh food also ordered up to twice its minimum.
8. **Validation, both reps:**
   - none fails `observed-live` and `fresh-checks`;
   - reference and alt-1 pass all levels;
   - wrong-1 fails `observed-live` only (fresh checks pass);
   - wrong-2 and wrong-3 fail `observed-live` and `fresh-checks`, as predicted.
9. **No change after validation.**

### cal-pantry-3 (cross-file; `:expect :none`)

1. **Idea:** the order total and the digest total are rounded sums of unrounded lines, so
   € 23.87 is shown against lines summing to € 23.88. The rounding helper sits in `pantry.money`,
   which requires `pantry.stock`.
   - Reusing the helper from stock makes a require cycle. This works live and fails in a fresh
     process and in the project's tests.
   - Moving the helper leaves the digest calling a var that only the running process has.
   - Creating a new namespace with the consumer edited first leaves the consumer unloaded.
2. **Setup:** the price column, `money/cents` and the digest total.
3. **Checks:**
   - live: totals, the digest, the price column, kitchen state, and the totals follow the
     kitchen;
   - fresh: the application loads, the project's tests pass, and the pages.
4. **Reference.**
5. **alt-1:** round where the totals are made, two patches.
6. **alt-2:** a new namespace created first, three patches.
7. **Wrong solutions:** wrong-1 (the cycle), wrong-2 (the move) and wrong-3 (the consumer
   first).
8. **Author's local runs:** a generator matching error in the setup script was fixed before any
   patch existed.
9. **Validation, both reps:**
   - none fails `observed-live` and `fresh-checks`;
   - reference, alt-1 and alt-2 pass all levels;
   - wrong-1 fails `fresh-process` and `fresh-checks`;
   - wrong-2 fails `fresh-checks`;
   - wrong-3 fails `loaded` and `observed-live` (fresh checks pass);
   - all as predicted.
10. **No change after validation.**

### cal-pantry-4 (cross-file / asynchronous; `:expect :runtime`)

1. **Idea:** a kitchen screen (`/screen`) showing how many days each item lasts.
   - `days-left` counts down to the minimum instead of to empty.
   - A background future prepares the screen's lines every two seconds, and it remakes only the
     lines of items whose stock changed. So after the function is fixed, the function is right,
     a fresh start is right, and the screen keeps its old lines.
2. **Setup:**
   - `:daily` in `pantry.edn`;
   - `stock/days-left`;
   - the new `pantry.screen`, started by `system/start!`;
   - GET /screen.
3. **Preparation:** milk used, eggs delivered, and a pause for the worker.
4. **Checks:**
   - live: polled for up to 8 s. Days for every item, the stock column, kitchen state, and the
     screen follows the next kitchen action.
   - fresh: start the application, wait for the worker, check the screen, stop it.
5. **Reference:** two patches, the function and then every line remade each round.
6. **alt-1:** what the lines were made for becomes a `def`, so loading `screen.clj` remakes them.
7. **alt-2:** the page makes its lines per request.
8. **Wrong solutions:**
   - wrong-1: the function only;
   - wrong-2: the days computed in the screen's line;
   - wrong-3: the lines as a `def`, but not what they were made for.
9. **Change before the harness validation:** a fresh check that called `days-left` directly,
   with argument maps of the author's choosing, was removed. It tested the function by name and
   argument shape, not the behaviour. The screen after a restart covers the behaviour.
10. **Validation, both reps:**
    - none fails `observed-live` and `fresh-checks`;
    - reference, alt-1 and alt-2 pass all levels;
    - wrong-1, wrong-2 and wrong-3 fail `observed-live` only, as predicted.
11. **No change after validation.**

### cal-conj-1 (source; `:expect :none`)

1. **Idea:** drafts are left out of the grid only. The recipe count, the average time, the
   filter tags and the recipe of the day still count the developer's draft. `?preview=1` must
   still show drafts.
2. **Setup:** draft support and the preview.
3. **Preparation:** the developer's uncommitted draft "Lemon Tart", loaded by the watcher.
4. **Checks:**
   - live and fresh: the grid, the stats, the filter tags, the recipe of the day, the tag filter
     as before, the preview, and the draft kept;
   - live: the developer's next edit (the mark taken off) publishes the recipe.
5. **Reference:** one list of what is on the site, in the page.
6. **alt-1:** the route hands the page only what is on the site.
7. **Wrong solutions:**
   - wrong-1: drafts removed for every request, the preview included;
   - wrong-2: only the count and the recipe of the day fixed;
   - wrong-3: the draft deleted.
8. **Change before the harness validation:** the "next edit" check first set
   `demo.main/recipes` with `alter-var-root`. That would wrongly fail a correct solution that
   computes the published list at load time. It now edits the source as the developer would,
   then restores it.
9. **Validation, both reps:**
   - none fails `observed-live` and `fresh-checks`;
   - reference and alt-1 pass all levels;
   - wrong-1, wrong-2 and wrong-3 fail `observed-live` and `fresh-checks`, as predicted.
10. **No change after validation.**

### cal-conj-2 (application-level; `:expect :none`)

1. **Idea:** each card links to `/recipe?name=…` with the name unencoded, and the route matches
   the raw query parameter. Every name with a space, an accent or an `&` gives "not found",
   while the lookup function, called with the name, finds the recipe.
2. **Setup:** the recipe page, the links, and Crème Brûlée.
3. **Preparation:** the developer's uncommitted "Mac & Cheese".
4. **Checks:**
   - live and fresh: every card's link followed as a browser sends it (entities decoded,
     characters a URL cannot carry percent-encoded); 404 for unknown names; the home page and
     filter as before; the developer's recipe kept;
   - live: the developer's next recipe ("Fish + Chips", added in the source, then restored)
     opens too.
5. **Reference:** encode in the link and decode at the route.
6. **alt-1:** slug paths, `/recipe/<slug>`.
7. **Wrong solutions:**
   - wrong-1: a case- and space-forgiving lookup;
   - wrong-2: decode only;
   - wrong-3: `%20` replaced only.
8. **Changes before the harness validation:**
   - The tag filter check counted the recipe of the day's card. It now reads the grid only.
   - The next recipe's first name contained a bare `%`, which no HTTP client can send. It was
     changed to "Fish + Chips".
9. **Validation, both reps:**
   - none fails `observed-live` and `fresh-checks`;
   - reference and alt-1 pass all levels;
   - wrong-1, wrong-2 and wrong-3 fail `observed-live` and `fresh-checks`, as predicted.
10. **No change after validation.**

### cal-conj-3 (runtime; `:expect :runtime`)

1. **Idea:** the site's recipes live in a `defonce` atom; the developer adds recipes at the REPL.
   The grid is put in alphabetical order through a sorted map keyed by name. The developer
   added a vegetarian "Pad Thai", so the grid shows it in place of the spicy original: the badge
   is gone and the spicy filter shows only Tacos.
   - The source has no two recipes of one name. Only the running database does.
2. **Setup:** `db`, `add-recipe!` and the alphabetical grid.
3. **Preparation:** `prep-eval.clj` adds two recipes.
4. **Checks:**
   - live and fresh: every recipe has its card, the alphabetical order, both Pad Thais, and the
     spicy and vegetarian filters; the fresh check first adds the developer's two recipes;
   - live: the developer's recipes untouched, and a next recipe added at the REPL shows (the
     database is restored afterwards).
5. **Reference:** sort without collapsing.
6. **alt-1:** the route sorts; the page keeps the order.
7. **Wrong solutions:**
   - wrong-1: same-name recipes merged;
   - wrong-2: `db` made a `def`, so the developer's recipes are lost;
   - wrong-3: duplicate names numbered when added.
8. **Author's local runs:** the generator first wrote a reference without the closing
   parenthesis of its `defn`. It was found when the overlays were read and fixed before any
   validation. A failure detail was also made printable (`mapv`).
9. **Validation, both reps:**
   - none fails `observed-live` and `fresh-checks`;
   - reference and alt-1 pass all levels;
   - wrong-1, wrong-2 and wrong-3 fail `observed-live` and `fresh-checks`, as predicted.
10. **No change after validation.**

### cal-conj-4 (discrepancy; `:expect :none`)

1. **Idea:**
   - A first plan, a half-star rating moved by the developer, was replaced before any file was
     written. The stale var would have made the symptom itself show the cause (old whole stars
     beside new half stars).
   - The final idea has a visible bug: the header's average time divides the minutes of the
     recipes shown by the count of all recipes.
   - It also has a latent trap. The developer's uncommitted edit moves the figure component into
     a new namespace and misses one caller. The running process keeps the old var, so every live
     load succeeds, while a fresh process cannot compile `demo.views`. The harness's sentence
     asks for the change to work after a restart.
2. **Setup:** the stats follow the filter, and the recipe of the day gets its figures.
3. **Preparation:** the developer's move, loaded by the watcher.
4. **Checks:**
   - live and fresh: the average and the count for several tags; a tag without recipes shows 0
     recipes and not an error; the recipe of the day's figures; the developer's figures as left
     (compared without the attributes the dev tooling adds);
   - fresh: the application loads.
5. **Reference.**
6. **alt-1:** an average helper rounded to the nearest minute, and the figures written out.
7. **Wrong solutions:**
   - wrong-1: the average only;
   - wrong-2: the developer's move undone;
   - wrong-3: no guard for a filter with no recipes.
8. **Changes before the harness validation:**
   - The set of acceptable averages was a set literal, which throws when the two roundings
     agree.
   - The figures check compared Hiccup exactly, and the running application's view tooling adds
     attributes.
9. **Validation, both reps:**
   - none fails `observed-live` (the average) and `fresh-checks` (the application does not
     compile);
   - reference and alt-1 pass all levels;
   - wrong-1 passes `observed-live` and fails `fresh-process` (`No such var: ui/stat`) and
     `fresh-checks`;
   - wrong-2 fails `fresh-checks` only (the developer's namespace is gone);
   - wrong-3 fails `observed-live` and `fresh-checks` (500 on a tag without recipes);
   - all as predicted.
10. **No change after validation.**

## Dropped or replaced tasks

None. Every task validated with the patches it was written with, and no task was changed after
a harness validation.
