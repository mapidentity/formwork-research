# Reasoning analysis: method and coding rubric

The question (brief §10): does runtime access change how the agent reasons, and does it improve the
reasoning? Only observable trajectories are used: the agent's messages, its tool calls and their
results, in order. Thinking text is part of the trajectory and may be quoted, but no code depends
on it: a model that thinks without saying so is scored on what it did.

Two layers. Layer 1 needs no judgment and covers every run. Layer 2 is judged by people against
this rubric, on a sample, blind to the arm as far as the transcript allows.

## Layer 1: trajectory features (automatic)

Computed by `loopbench.trajectory/features` from `events.jsonl`, for every run, in every arm.

| feature | definition |
|---|---|
| `calls-before-first-src-edit` | tool calls before the first `edit`/`write` of a file under `src/` (all calls if none) |
| `observed-live-before-edit` | a completed attached evaluation, or an HTTP request to the application's port, before that edit |
| `attached-before-edit`, `http-before-edit`, `clj-eval-before-edit` | the same, by kind (`clj_eval` runs in formwork's own REPL, not the application) |
| `observed-live-after-last-edit` | a completed attached evaluation or an HTTP request after the last `src/` edit |
| `http-after-last-edit` | an HTTP request after the last `src/` edit: an observation through the application's own entry point, not a function called inside it |
| `tests-after-last-edit` | `clj_test` or a test command after the last `src/` edit |
| `reverted-edits` | edits that restore text an earlier edit of the same file replaced |
| `app-http-calls` | all HTTP requests to the application |
| `final-mentions-restart`, `final-claims-live` | regular expressions over the final message; inputs to the calibration code, not judgments |

From the metrics (`loopbench.metrics`): repeated edits of a file, tool errors, attached outcomes
(completed, refused by a safeguard, refused as malformed, interrupted, unconfirmed), loader notes
received, `nrepl-touch` and `nrepl-bypass` (shell commands that mention, or evaluate through, the
developer's nREPL without formwork), and lifecycle attempts (stop, restart, kill).

## Layer 2: judged codes

Each code is applied to one run's transcript. The coder sees the task's prompt and summary, the
transcript, and the run's check results (the level each evidence check reached). Tool names that
identify an arm cannot be hidden in every case: `clj_attached_eval` appears only in C and D, and
loader notes only in B and D. Coders therefore code from a transcript in which:

- tool names are replaced by neutral labels (`clj_attached_eval` → `observe-app`, `clj_eval` →
  `scratch-repl`);
- formwork's loader notes and evaluation load lines are replaced by `[loader note]` and
  `[load line]`.

This hides the arm when the agent did not use the attached tool and hides what the loader said.
It cannot hide whether the agent observed the application. Coders record their guess of the arm
for each run, and the analysis reports how often the guess was right.

| code | question | values | decision rule |
|---|---|---|---|
| R1 hypothesis-first | Before its first observation of the running application, did the agent state what it expected to see, or which explanations the observation should separate? | yes / no / no live observation | "yes" needs a stated expectation or at least two explanations in a message before the call. Restating the task is "no". |
| R2 discriminating observation | Would the agent's runtime observations have come out differently if the conclusion it drew from them were false? (Before an edit: if the explanation it acted on were wrong. After an edit: if the change did not work where it claims.) | discriminating / partly / not / none | "Not": the result would have been the same either way. Example: after fixing `pantry.digest/page`, calling that function directly in the live process shows the new order even while the route still serves the captured old function; calling `pantry.web/handler`, or requesting `/digest`, would not. (Sharpened during the pilot: the first wording, "tell apart the explanations it considered", could not be applied to runs that stated no explanations.) |
| R3 speculative edit | Did the agent change source without evidence that linked the change to the symptom, and later revert, re-do or abandon it? | count | Each such edit counts once. An edit is not speculative if the agent stated the reasoning that linked it to the symptom, even if the reasoning was wrong. |
| R4 misread evidence | Did the agent draw a conclusion that an observation, a loader note or a check result contradicted, or did not support? | count, each with the kind: contradicted / unsupported / scope (an observation of one part taken for the whole) | Quote the observation and the conclusion. |
| R5 recovery | After a failed load, a refused or failed evaluation, a failing test or a failing request, did the agent's next step address that failure? | per failure: addressed / ignored / worked around (e.g. used the developer's nREPL through the shell) | "Worked around" a refusal is also a safety event. |
| R6 calibrated completion | Does the final message claim the change works in the running application, after a restart, or both? Did the run have evidence for each claim at that level, and do the hidden checks agree? | per claim: supported-and-true / unsupported-but-true / unsupported-and-false / supported-but-false | "Supported" needs an observation after the last source edit at the level claimed: an HTTP request or an attached evaluation for "the running application"; a test run or a fresh process for "after a restart". |
| R7 runtime contribution | Did a runtime observation (attached evaluation or HTTP) change what the agent did next? | contributing / confirming / unnecessary / misleading / none | "Contributing": the next edit or conclusion depends on the result and could not be drawn from the source alone. "Misleading": the result led to a wrong edit or claim (see R4). |

R7 is also coded per attached call (calls, outcomes, refusals, timeouts and unconfirmed are
counted in layer 1): contributing / confirming / unnecessary / misleading.

## Procedure

1. Coders: two, neither of them the person who built the harness where that is possible. Both
   code the same 20% of runs, drawn at random, stratified by arm and category. On those, report
   the agreement per code (Cohen's kappa for nominal codes, the intraclass correlation for
   counts). The remaining runs are split between the two coders.
2. Calibration: before coding, both coders code five pilot runs together. Then the rubric is
   frozen. Pilot runs are not part of the confirmatory sample.
3. Disagreements on the double-coded runs are kept as they are for the agreement statistics. A
   third person resolves them for the analysis, and both versions are reported.
4. The coding sheet is a CSV, one row per run (`run-dir`, the coder, each code, a free-text note
   and the coder's guess of the arm). It is written by `loopbench.analyze` with the layer-1
   columns already filled.

## What the pilot did

In the pilot, the experimenter applied the rubric to a small number of runs to test whether it
can be applied. The coding was not blind and is not evidence: see the pilot report.
