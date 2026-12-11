### 7.8 Confirmation on held-out tasks (E18)

**Why.** Everything up to here was measured on tasks that were also used to build and tune the tools. Eight storefront tasks (four labelled validation, four test) were set aside when the tasks were written; until this experiment no model run used them and the supervisor did not read them. They were validated mechanically by the same script as all tasks (hidden tests fail on the starting state and pass on the reference solution). Because no design decision was taken between validation and test tasks, the two groups are evaluated together.

**Design, fixed in advance** (journal 12:50, 13:21, 13:27, 14:22): two arms — the baseline `conv` and the configuration selected by E17, which turned out to be `check` (the checks on every change and nothing else: no automatic test run, no added tool, no map) — × 8 tasks × 3 runs = 48 runs, interleaved, four workers, default reasoning effort, the budgets of Section 3.4. Run once; not repeated, not extended, no arm added, whatever the result. Analysis as for E08: paired by task, t-intervals over tasks and a permutation test within tasks; every failed run read.

**How it is read**, written down before the first run (journal 16:18). Four measures, each for the selected configuration against the baseline, paired by task: turns spent repairing an unreadable file, turns per run, output tokens per run, pass rate. A measure is *confirmed* if its direction is the one seen on the development tasks and the permutation p is below 0.05; *same direction, not established* if the direction agrees and p is 0.05 or more; *not confirmed* if the direction is the opposite. No improvement of the pass rate is claimed in advance. Compute seconds are reported but not used for the verdict, because single hanging commands dominate them. Runs that end at the 40-turn limit count as 40 turns, which understates the turns of whichever arm hits the limit more often.

**What can be concluded from it.** With eight tasks and three runs, a difference in pass rate below roughly 20 points cannot be established (Section 3.6); differences in cost of a quarter or more can. The tasks are new, the application is not: this measures generalization to new tasks in a known code base.

**Tasks.** ⟨E18: table of the eight tasks, written after the runs.⟩

**Results.**

{{table e18-status.txt}}

{{table e18-combined-md.txt}}

The selected configuration against the baseline, paired by task:

{{table e18-compare-md.txt}}

The reading rule applied (`scripts/verdict_e18.py`; every number is taken from the two comparison tables):

{{table e18-verdict.txt}}

By task:

{{table e18-task-matrix.txt}}

⟨E18 results: reading of the tables above.⟩

**Failures.**

{{table e18-failures-md.txt}}

⟨E18 failures: the cause of each, from the traces.⟩

**Reading.** ⟨E18 reading.⟩
