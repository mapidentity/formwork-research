> **A test of the analysis code, not results.** The re-pilot ran one run per task and arm on the 8 development tasks, at the ceiling; SAP.md applies to the held-out confirmatory runs only.

# Confirmatory analysis (SAP.md §3–§4)

Source: `../results/loop-repilot/runs.csv`: 32 runs, 0 infrastructure failures left out (their reruns take their place).

## Primary hypotheses (task-level t procedure, Holm over H1-H4)

| | what | tasks | estimate | 95% interval | Holm-level interval | p | Holm alpha | decision |
|---|---|---|---|---|---|---|---|---|
| H1 | attached effect on verified (two-sided) | 8 | +6.2 pts | -8.5 pts to +21.0 pts | -11.5 pts to +24.0 pts | 0.3506 | 0.0250 | not established |
| H2 | loader effect on unloaded final revisions (one-sided, fewer); 0 events in 16 eligible runs - UNINFORMATIVE (< 10 events), p := 1 | 4 | — | — | — | 1 (by rule) | 0.0500 | uninformative |
| H3 | loader non-inferiority on verified, margin 10 points (one-sided) | 8 | +6.2 pts | -8.5 pts to +21.0 pts | -11.5 pts to +24.0 pts | 0.0177 | 0.0125 | no claim: estimate and interval only |
| H4 | attached non-inferiority on output tokens, margin x1.10 (one-sided) | 8 | x1.018 | x0.793 to x1.306 | x0.770 to x1.345 | 0.2425 | 0.0167 | no claim: estimate and interval only |

The Holm-level interval is the two-sided interval whose one-sided bound matches the hypothesis' Holm step: for H1 (two-sided) the interval at 1 - alpha, for H2-H4 the one-sided bound at alpha.

## Interaction and secondary contrasts (95%, not corrected)

| contrast | outcome | tasks | estimate | 95% interval |
|---|---|---|---|---|
| interaction | verified | 8 | -12.5 pts | -42.1 pts to +17.1 pts |
| loader | verified | 8 | +6.2 pts | -8.5 pts to +21.0 pts |
| interaction | output tokens | 8 | x1.560 | x0.735 to x3.315 |
| loader | output tokens | 8 | x0.715 | x0.382 to x1.339 |

## Sensitivity: two-stage bootstrap (SAP §4.1; 2000 resamples, seed 20261216)

| | 95% percentile interval |
|---|---|
| H1 | +0.0 pts to +18.8 pts |
| H3 | +0.0 pts to +18.8 pts |
| H4 | x0.842 to x1.228 |
