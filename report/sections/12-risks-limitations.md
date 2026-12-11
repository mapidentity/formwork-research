## 12. Risks and limitations

### 12.1 What the evidence does not support

**One model, one quantization, one server.** Every model result is for `Qwen4-35B-A3B` at 3-bit quantization behind one llama.cpp build. The measured failure distribution — delimiters right at writing time and wrong after repeated edits, exact-text edits that mostly apply, no malformed tool calls — is a property of this model. A weaker model, a different quantization or a model with JSON-escaped tool arguments will have a different distribution, and the ranking of interventions may change with it: the prior-art survey found that the main Clojure tool author reversed his advice on structural editing within a year as models changed (Section 6). What transfers is the method — attribute every turn, remove the largest measured cost, measure again — and the benchmark that makes repeating it cheap.

**Small benchmark, wide intervals.** Eight standalone tasks and seventeen tasks on one application, two or three repetitions each. Per-task differences dwarf per-configuration differences; cost differences of a quarter or more are detectable, pass-rate differences below about fifteen points are not (Section 3.6). Where the report says two configurations "do not differ", it means "not distinguishable here".

**Development data was reused.** All design iteration used the eight standalone tasks and the nine development tasks of the storefront; the tool's rules (for example what the repair refuses) were shaped by failures on exactly those tasks. The held-out evaluation (Section 7.8) is the only result free of that; it is eight tasks on the same application as the development tasks, written by the same process, and therefore measures generalization to new tasks in a known codebase, not to new codebases.

**Tasks are small and well specified.** The largest codebase has 1,500 lines of source. Every task has a precise prompt, a fast deterministic test suite and a `deps.edn` project. Nothing here measures: vague requirements, large legacy codebases, slow or flaky test suites, ClojureScript, Leiningen or shadow-cljs projects, multi-module repositories, long sessions with context compaction, or interactive use with a human in the loop. The project map was tested at 15 namespaces; whether it still pays at 300 is an open question [H].

**Synthetic authorship.** Tasks, the application, the edit items and the evaluation-prediction set were written by AI systems (the supervisor and its sub-agents), not sampled from real repositories. They were validated mechanically, but their distribution is what such systems think Clojure development looks like. HumanEval is very likely in the subject's training data; the storefront is not.

**Passing hidden tests is not the same as correct.** Hidden tests check what the prompt states. Idiom and simplicity were measured by proxies — linter findings, counts of loops and state forms, lines, nesting depth, distance from a reference solution — not by expert review. No human Clojure developer read the generated code for this report.

**Statistical independence.** Repetitions of a task share the task; runs of one experiment share the server's load history. Pairing by task (t-intervals over tasks, permutation within tasks) accounts for the first; the second is addressed by interleaving the configurations of an experiment and by a cost measure that does not depend on the server's load (Section 3.5). Experiment E08 was paused and resumed and its second half ran on a slightly newer code version (the two visible differences are listed in the journal); its results are reported per half as a check.

**Timing.** All runs queue for one model slot, so wall-clock time measures the queue. The report uses compute seconds (server-side model time plus tool time). Even those depend on load, because prefix-cache hits fell when many conversations were interleaved (Section 3 and journal); token and turn counts do not.

**The supervisor is an AI model.** The harness, tools, tasks, analysis scripts and this text were produced by an AI model under time pressure, with no human review. Mechanical validation, tests and re-derivation of reported numbers from raw data reduce the risk of error but do not remove it; three hygiene defects and several analysis errors were found and corrected during the work (all recorded in the journal), and there is no reason to believe those were the last.

### 12.2 What could not be done

- **No fine-tuning**: the key allows inference only, the sandbox has no GPU and no access to the weights. Section 10 is an assessment and a pipeline, not a result.
- **No constrained decoding in the agentic loop**: on this server a grammar is applied inside the reasoning block and collides with thinking (Section 2).
- **No controlled server-side settings**: quantization, context length, number of slots, cache size and chat template were whatever the server had.
- **No seeds**: a seed disables the prefix cache on this server, so no run is exactly reproducible; reproduction means "same distribution".
- **Existing harnesses were compared selectively**: Pi was run as a full arm; Qwen Code was used to verify the hook adapter (one real-model session); OpenCode, ECA, Aider and Psi were studied from source and documentation only (Section 6). The Claude Code hook configuration was written from documentation and has not been run inside Claude Code.

### 12.3 Risks of the recommended design

| risk | why it is real | mitigation in the design | residual |
|---|---|---|---|
| A wrong automatic repair goes unnoticed | a dropped *opening* delimiter cannot be told from an extra closing one; 90% of such synthetic cases are "repaired" to a different structure (Section 7.2) | repairs only where the file does not read, only line-end closers, at most two lines, never with foreign literals; every repair is shown with the changed lines; tests run right after | a repair in code that no test covers, accepted by a model that does not look |
| Automatic test runs are slow or have side effects | the tool runs the project's test command without being asked | fresh JVM, time limit, a budget for harnesses that wait only seconds, off by configuration; never runs anything but the project's own test alias | projects whose tests touch shared databases or cost money must turn it off |
| Tests that hang or print forever | observed in the baseline (115 s and an out-of-memory error per occurrence) | watchdog on output progress; print limits for assertion values | a test that hangs silently is cut at the time limit only |
| The project's tests are weak | verification notes say "all pass" when nothing checks the change | the note reports what ran (counts), not "correct" | false confidence remains possible; the tool cannot know what is untested |
| Code evaluation is an injection surface | a REPL executes what the model sends | REPL process runs as the user, loopback only, token file readable by the user only; no network listener beyond that | the model can already run shell commands in every harness considered; the REPL adds no new power |
| Linter false positives mislead the model | macros and generated vars confuse static analysis | only findings the change introduced; only errors and thirteen linter types that indicate a likely bug, never style; the project's own clj-kondo configuration is respected | a new false positive costs a turn |
| Harness hooks change | adapters depend on hook protocols of fast-moving harnesses; two of three defects were found only by running inside the harness | one generic command, thin per-harness settings; adapter tests against the real harness | each harness release can break an adapter |
| Dependence on upstream tools | clj-kondo, Babashka, rewrite-clj | all three are stable, widely used, permissively licensed; one workaround for a clj-kondo cache defect is isolated in one function | upstream regressions |
| The model gets better | the largest measured saving comes from errors better models may stop making | the layer is silent when nothing is wrong: its cost is then near zero (Section 7.1) | the value shrinks to verification and feedback shaping |
