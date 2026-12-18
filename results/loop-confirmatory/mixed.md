# Mixed models (SAP.md §4 item 2; sensitivity, not used for decisions)

Source: `runs.csv`, 384 runs, 32 tasks. Factors coded ±1/2, so the main effects are averaged over the other factor. The interaction term is the product of the two codes (±1/4), so its coefficient is (D − C) − (B − A) on the model's scale. Category is coded against `source`. Wald 95% intervals, without small-sample correction.

## verified ~ attached × loader + category + (1 | task): logistic, ML, adaptive Gauss–Hermite (25 nodes)

| term | log odds ratio | SE | 95% interval | odds ratio | p |
|---|---|---|---|---|---|
| intercept | +2.755 | 1.267 | +0.271 to +5.239 | 15.72 | 0.0297 |
| attached | +1.066 | 0.333 | +0.413 to +1.719 | 2.90 | 0.0014 |
| loader | -0.665 | 0.327 | -1.305 to -0.024 | 0.51 | 0.0419 |
| attached x loader | -0.020 | 0.645 | -1.284 to +1.245 | 0.98 | 0.9757 |
| category: application-level | -2.201 | 1.691 | -5.516 to +1.113 | 0.11 | 0.1930 |
| category: cross-file | +0.088 | 1.730 | -3.302 to +3.479 | 1.09 | 0.9593 |
| category: discrepancy | +0.659 | 1.706 | -2.684 to +4.002 | 1.93 | 0.6993 |
| category: runtime | -1.892 | 1.640 | -5.107 to +1.323 | 0.15 | 0.2487 |

Task SD (logit scale): 2.569. Log-likelihood: -152.423.

## log(output tokens) ~ attached × loader + category + (1 | task): linear, REML

| term | estimate (log) | SE | 95% interval | ratio | p |
|---|---|---|---|---|---|
| intercept | +9.9244 | 0.3312 | +9.2752 to +10.5736 | x20422.865 [x10670.611, x39088.053] | 0.0000 |
| attached | -0.1556 | 0.0580 | -0.2692 to -0.0419 | x0.856 [x0.764, x0.959] | 0.0073 |
| loader | -0.0258 | 0.0580 | -0.1394 to +0.0879 | x0.975 [x0.870, x1.092] | 0.6569 |
| attached x loader | +0.0921 | 0.1159 | -0.1352 to +0.3193 | x1.096 [x0.874, x1.376] | 0.4272 |
| category: application-level | +0.1291 | 0.4684 | -0.7889 to +1.0472 | x1.138 [x0.454, x2.850] | 0.7828 |
| category: cross-file | +0.2780 | 0.4684 | -0.6401 to +1.1961 | x1.320 [x0.527, x3.307] | 0.5528 |
| category: discrepancy | +0.3118 | 0.4514 | -0.5729 to +1.1965 | x1.366 [x0.564, x3.308] | 0.4897 |
| category: runtime | +0.3673 | 0.4514 | -0.5174 to +1.2520 | x1.444 [x0.596, x3.497] | 0.4158 |

Task SD: 0.7945; residual SD: 0.5680 (log scale).

