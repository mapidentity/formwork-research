# Confirmatory analysis (SAP.md §3–§4)

Source: `/workspace/research-private/results/loop-confirmatory/runs.csv`: 384 runs, 0 infrastructure failures left out (their reruns take their place).

## Primary hypotheses (task-level t procedure, Holm over H1-H4)

| | what | tasks | estimate | 95% interval | Holm-level interval | p | Holm alpha | decision |
|---|---|---|---|---|---|---|---|---|
| H1 | attached effect on verified (two-sided) | 32 | +10.9 pts | +2.6 pts to +19.2 pts | +0.6 pts to +21.2 pts | 0.0115 | 0.0167 | effect shown |
| H2 | loader effect on unloaded final revisions (one-sided, fewer); 1 events in 156 eligible runs - UNINFORMATIVE (< 10 events), p := 1 | 13 | -1.3 pts | -4.1 pts to +1.5 pts | -3.6 pts to +1.0 pts | 1.0000 | 0.0500 | uninformative |
| H3 | loader non-inferiority on verified, margin 10 points (one-sided) | 32 | -6.8 pts | -14.5 pts to +1.0 pts | -14.5 pts to +1.0 pts | 0.2013 | 0.0250 | no claim: estimate and interval only |
| H4 | attached non-inferiority on output tokens, margin x1.10 (one-sided) | 32 | x0.856 | x0.747 to x0.981 | x0.731 to x1.002 | 0.0004 | 0.0125 | non-inferior (x1.10) shown |

The Holm-level interval is the two-sided interval whose one-sided bound matches the hypothesis' Holm step: for H1 (two-sided) the interval at 1 - alpha, for H2-H4 the one-sided bound at alpha.

## Interaction and secondary contrasts (95%, not corrected)

| contrast | outcome | tasks | estimate | 95% interval |
|---|---|---|---|---|
| interaction | verified | 32 | +1.0 pts | -9.7 pts to +11.8 pts |
| loader | verified | 32 | -6.8 pts | -14.5 pts to +1.0 pts |
| interaction | output tokens | 32 | x1.096 | x0.842 to x1.428 |
| loader | output tokens | 32 | x0.975 | x0.853 to x1.113 |

## Sensitivity: two-stage bootstrap (SAP §4.1; 10000 resamples, seed 20261216)

| | 95% percentile interval |
|---|---|
| H1 | +2.1 pts to +20.8 pts |
| H2 | -5.1 pts to +0.0 pts |
| H3 | -16.1 pts to +2.1 pts |
| H4 | x0.734 to x1.000 |
