## 4. Baseline: what the model does with conventional tools, and what goes wrong

### 4.1 What the model knows without tools

Two single-request probes establish what the model brings before any tool is involved (journal E01, E03).

**Writing a function** (161 HumanEval problems translated to Clojure; hidden tests in a fresh JVM). The published prompts needed repair first: 71 of the 161 are not readable Clojure because their docstrings contain unescaped quotes, which penalises a model for copying the prompt faithfully.

| Reasoning effort | Pass | 95% interval | Output tokens per problem | Unreadable | Compile error | Runtime exception | Wrong value |
|---|---|---|---|---|---|---|---|
| none | 62.1% | 54–69 | 250 | 11 | 4 | 15 | 28 |
| low | 80.1% | 73–86 | 584 | 1 | 3 | 7 | 20 |
| high (default) | 82.6% | 76–88 | 942 | 2 | 3 | 6 | 15 |

**Predicting what code evaluates to** (130 small expressions in 17 categories; the expected values come from a REPL, not from a person).

| Reasoning effort | Correct | 95% interval | Output tokens per item | No answer within 8,192 tokens |
|---|---|---|---|---|
| none | 43.8% | 36–52 | 125 | 0 |
| low | 70.8% | 62–78 | 825 | 9 |
| high | 77.7% | 70–84 | 1,279 | 15 |

Three things follow for the design.

- **Most single-shot failures are not syntax.** With thinking on, about 1% of the functions do not read; roughly 80% of the failures are wrong values or runtime exceptions that no static check sees (clj-kondo flags 6 of the 32 failing `low` solutions). What finds them is running the code.
- **The model is a poor Clojure interpreter and an expensive one.** Without thinking it mispredicts more than half of the expressions; with thinking it still misses or never answers a quarter, and the unanswered items are not hard — one of them is `[(conj nil 1) (assoc nil :a 1) (get nil :a) (count nil) (first nil)]`, on which the model once produced 27,000 characters of self-doubt. Three quarters of all output tokens at `high` went into such runaway reasoning about facts an evaluator settles in milliseconds.
- **Passing code hides a latent defect**: 15 of the 129 passing `low` solutions call `clojure.string` functions without requiring the namespace and pass only because the test JVM has it loaded. clj-kondo reports every one of them.

### 4.2 The agentic baseline

⟨Set-up and headline table from the pooled baseline: E02 and the `conv` arm of E08, 48 runs on the eight standalone tasks; pass, turns, output tokens, compute seconds by task; where the turns go.⟩

### 4.3 Failure taxonomy

⟨The 25 categories of the brief: frequency, cost, origin, preventable by, worth addressing.⟩

### 4.4 The failed runs, read one by one

⟨Every failed baseline run with its cause.⟩

### 4.5 What the baseline says about what to build

⟨Three sinks; what each needs.⟩
