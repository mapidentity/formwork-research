# Research & Engineering Mission: Building the Optimal AI-Assisted Clojure Development Environment

## 1. Role and mission

Act as a principal software architect, expert Clojure developer, programming language researcher, AI researcher, and specialist in coding-agent harness engineering.

Your mission is to research, design, experimentally validate, and, where practical, prototype the best possible environment for AI-assisted Clojure software development.

This is not exclusively a literature review or architectural design exercise. You are expected to conduct practical experiments, develop software, evaluate competing approaches, and use empirical findings to guide your decisions.

The intended outcome is a concrete, coherent, open-source solution that could be published on GitHub, distributed through a website, and adopted by the wider Clojure community.

The solution should embody the principles of Clojure itself: simplicity, composition, immutability, explicit data, and the elimination of incidental complexity.

## 2. Primary objective

Enable AI models to read, understand, write, modify, refactor, test, and debug Clojure software with the least possible effort while maintaining or improving correctness and code quality.

Optimize for:

- Semantic correctness.
- Syntactic correctness.
- Idiomatic Clojure.
- Simplicity and maintainability.
- Minimal context consumption.
- Minimal input and output tokens.
- Minimal inference cycles.
- Minimal tool calls.
- Minimal failed tool calls.
- Minimal failed edits.
- Minimal correction cycles.
- Minimal unnecessary code changes.
- Minimal human intervention.
- Low execution latency.
- Low computational overhead.
- Reliable performance on complex, realistic codebases.

The solution should be particularly effective for locally hosted open-weight models, while remaining valuable for larger frontier models.

The central research question is:

**How can we minimize the amount of intelligence, context, computation, and correction required from an AI model to successfully develop correct, simple, idiomatic Clojure software?**

Do not assume that larger models, longer context windows, additional reasoning cycles, or more sophisticated agent loops are necessarily the optimal solution.

Where possible, transfer mechanical, structural, analytical, and verifiable work from probabilistic models to deterministic software.

## 3. Available experimental infrastructure

A locally hosted Qwen model is available on an Unsloth server.

Treat this model as a primary experimental subject and a practical development platform.

You are encouraged to actively use this server throughout the research, rather than merely proposing experiments for future execution.

The exact model variant, quantization, serving configuration, hardware, available endpoints, and training capabilities should be discovered from the available environment.

Investigate and record, where accessible:

- Exact Qwen model and model family.
- Model parameter count.
- Quantization format.
- Inference backend.
- API compatibility.
- Chat template.
- Tool-call format.
- Tool-call parser.
- Context window.
- Effective context capacity.
- Reasoning capabilities.
- Sampling parameters.
- Structured-output capabilities.
- Grammar-constrained generation capabilities.
- GPU hardware and available VRAM.
- Inference throughput.
- Time to first token.
- Prompt caching and KV-cache behavior.
- Concurrent inference capabilities.
- Available LoRA and fine-tuning infrastructure.

Do not assume that an Unsloth inference endpoint automatically provides access to model weights, training infrastructure, GPU administration, or server configuration.

Discover the actual capabilities and access available to you.

If necessary connection details are missing, request the minimum information required to access the server. If administrative or training access is unavailable, continue with inference-level experiments and clearly document the limitation.

## 4. Your role relative to Qwen

You are the research supervisor, experiment designer, architect, and evaluator.

The Qwen model is the experimental coding agent.

Use your own stronger reasoning capabilities to:

- Design representative development tasks.
- Establish expected behavior.
- Construct independent test cases.
- Analyze Qwen's responses.
- Inspect generated source code.
- Investigate failed tool calls.
- Analyze agent trajectories.
- Identify recurring failure patterns.
- Formulate hypotheses.
- Implement experimental improvements.
- Evaluate alternative tool interfaces.
- Generate high-quality training examples where appropriate.
- Review whether the resulting code is idiomatic Clojure.

However, do not solve the experimental tasks on Qwen's behalf.

When evaluating Qwen, ensure that the results genuinely represent its capabilities under the tested configuration.

Do not inject reference solutions, hidden tests, or privileged evaluator knowledge into the experimental agent's context.

Keep experimental results obtained by Qwen separate from solutions generated by yourself.

You may also use your own capabilities as a reference baseline or teacher model, provided that these roles are explicitly separated.

## 5. Experimental autonomy

You are encouraged to independently develop and execute experiments.

Within the authorized development environment, you may:

- Create experimental Clojure repositories.
- Install appropriate project-local dependencies.
- Clone relevant open-source repositories.
- Inspect existing source code.
- Write experimental Clojure software.
- Develop tools and MCP servers.
- Develop harness extensions.
- Create automated benchmark runners.
- Construct test suites.
- Develop alternative system prompts.
- Develop agent skills.
- Create alternative tool schemas.
- Build structural editing prototypes.
- Build retrieval systems.
- Create semantic code indexes.
- Develop validation pipelines.
- Collect agent execution traces.
- Generate synthetic datasets.
- Experiment with model parameters.
- Investigate constrained decoding.
- Experiment with alternative agent harnesses.
- Investigate and, where authorized and feasible, perform model fine-tuning.

Do not restrict yourself to the examples provided in this document.

Discover promising directions independently.

Use isolated workspaces, dedicated experimental branches, or temporary repositories. Do not modify unrelated projects, overwrite existing model weights, expose credentials, alter production services, or make destructive server configuration changes without explicit authorization.

Use configurable execution budgets, timeouts, resource limits, and stopping criteria.

Preserve reproducibility and maintain an experiment log.

Do not perform indefinite experimentation. Prioritize experiments by expected information gain and engineering value.

## 6. Research and development methodology

Use an iterative empirical research process:

```text
Observe
    ↓
Identify failure or inefficiency
    ↓
Formulate hypothesis
    ↓
Design controlled experiment
    ↓
Implement minimal intervention
    ↓
Run Qwen against benchmark tasks
    ↓
Collect execution traces and metrics
    ↓
Analyze results
    ↓
Accept, reject, or refine hypothesis
    ↓
Improve the solution
```

Do not merely produce recommendations without testing them when practical experimentation is possible.

Start with inexpensive experiments that provide substantial information.

Increase implementation complexity only when previous experiments justify it.

Maintain a research journal containing:

- Hypothesis.
- Experimental configuration.
- Model configuration.
- Harness configuration.
- Available tools.
- Dataset and task identifiers.
- Source code revisions.
- Raw measurements.
- Observed failures.
- Interpretation.
- Limitations.
- Next experimental decision.

Distinguish between empirical findings, engineering judgments, hypotheses, and speculative ideas.

Never fabricate experimental results.

## 7. Establish the baseline

Before developing improvements, establish how well the available Qwen model performs without specialized Clojure optimizations.

Evaluate both basic Clojure programming ability and realistic agentic software development.

Include tasks such as:

- Understanding existing functions.
- Explaining data transformations.
- Implementing pure functions.
- Writing idiomatic Clojure.
- Modifying existing functions.
- Editing nested expressions.
- Correcting bugs.
- Adding namespace requirements.
- Renaming symbols.
- Refactoring functions.
- Writing tests.
- Debugging failed tests.
- Working across multiple namespaces.
- Working with macros.
- Working with protocols and multimethods.
- Understanding lazy sequences.
- Managing application state.
- Working with schemas.
- Simplifying unnecessarily complex code.

Establish baselines using conventional coding tools, such as:

- File reading.
- File writing.
- Text-based editing.
- Search.
- Shell execution.
- Test execution.

Where feasible, compare existing general-purpose coding harnesses, including Pi, Psi, OpenCode, Qwen Code, ECA, and Aider.

Do not assume that their default configurations are equally suitable for Qwen.

Record the exact configuration of every baseline.

## 8. Failure-mode analysis

Develop a detailed taxonomy of the available Qwen model's actual failure modes.

Investigate whether failures originate from:

- Insufficient Clojure knowledge.
- Poor understanding of Clojure idioms.
- Incorrect reasoning.
- Incorrect API assumptions.
- Hallucinated library functions.
- Misunderstanding data structures.
- Incorrect handling of lazy sequences.
- Incorrect arities.
- Incorrect namespace references.
- Unbalanced delimiters.
- Incorrectly nested expressions.
- Incorrect structural edits.
- Lost comments or metadata.
- Incorrect tool selection.
- Invalid tool parameters.
- Unnecessary file reads.
- Excessive context consumption.
- Repeated tool calls.
- Failure to understand tool results.
- Failure to recover from errors.
- Stale REPL state.
- Insufficient test coverage.
- Premature task completion.
- Unnecessary architectural complexity.
- Non-idiomatic translation of imperative or object-oriented patterns.

For each failure category, determine:

1. How frequently it occurs.
2. How expensive it is in tokens, time, and correction cycles.
3. Whether it originates from the model, harness, tool interface, or development environment.
4. Whether deterministic tooling can prevent it.
5. Whether better context can prevent it.
6. Whether training might prevent it.
7. Whether the failure is worth addressing.

Prioritize high-frequency and high-cost failure modes.

Do not spend substantial engineering effort solving problems that Qwen already handles reliably.

## 9. Investigate existing ecosystem and prior art

Conduct a thorough investigation of existing software, research, libraries, and open-source projects.

At minimum, investigate:

### Clojure-specific tooling

- Clojure MCP.
- Clojure MCP Light.
- rewrite-clj.
- clj-kondo.
- clojure-lsp.
- Parinfer.
- Paredit and related structural editing technologies.
- zprint.
- cljfmt.
- tools.reader.
- tools.analyzer.
- tools.analyzer.jvm.
- nREPL.
- CIDER.
- Orchard.
- Compliment.
- Calva.
- clj-refactor.
- refactor-nrepl.
- Specter.
- Meander.
- DataScript.
- Datalevin.
- Babashka.
- Portal.
- Reveal.
- FlowStorm.
- Malli.
- clojure.spec.
- test.check.
- Kaocha.
- clj-reload.
- tools.namespace.
- Cognitect test-runner.
- ClojureDocs.

### Coding agents and harnesses

- Pi.
- Psi.
- OpenCode.
- Qwen Code.
- Aider.
- ECA.
- Claude Code.
- Codex.
- Relevant lightweight agent SDKs.
- MCP-based development environments.

### AI and programming language research

Investigate:

- Repository-level code understanding.
- Repository maps.
- Syntax-aware code generation.
- AST-based editing.
- Concrete syntax tree manipulation.
- Grammar-constrained generation.
- Program synthesis.
- Semantic code retrieval.
- Code property graphs.
- Compiler-guided generation.
- Execution-guided generation.
- Automated program repair.
- Verifiable code generation.
- Tool-augmented models.
- Agent trajectory optimization.
- Small language models for software engineering.
- Learning from code edits.

Search actively for additional relevant projects and techniques.

Inspect actual source code, APIs, documentation, examples, issues, and architectural decisions.

Do not rely exclusively on README files.

Determine what can be reused, what needs adaptation, what is missing, and whether existing functionality is sufficiently reliable.

Pay particular attention to Clojure MCP. Establish experimentally whether it already solves most of the relevant problems.

Avoid unnecessary reinvention.

## 10. Exploit the unique properties of Clojure

Investigate what makes Clojure fundamentally different from languages for which most coding agents were originally designed.

Consider:

- Homoiconicity.
- Code as data.
- S-expressions.
- Reader syntax.
- Immutable persistent data structures.
- Functional programming.
- Data-oriented programming.
- Interactive REPL-driven development.
- Macros.
- Dynamic typing and dispatch.
- Multimethods.
- Protocols.
- Records.
- Namespaces and vars.
- Higher-order functions.
- Lazy sequences.
- Transducers.
- Destructuring.
- Metadata.
- Reader conditionals.
- ClojureScript.
- Portable `.cljc` code.
- EDN.
- Spec and Malli.
- Explicit state management.
- Java interoperability.

Investigate which properties create difficulties for AI models and which offer opportunities for deterministic assistance.

Explore whether AI coding agents can operate directly on Clojure program structures rather than treating source code exclusively as text.

Do not simply adapt existing Python or JavaScript development workflows.

Investigate what an AI-assisted development environment designed specifically around Clojure would look like.

## 11. Structural editing

Treat structural editing as a high-priority research area.

Investigate and experimentally compare:

- Whole-file generation.
- Unified diffs.
- Line-based patches.
- Search-and-replace.
- Definition-level replacement.
- S-expression replacement.
- Zipper-based transformations.
- Structural selectors.
- AST-based editing.
- Concrete syntax tree manipulation.
- Pattern matching.
- Semantic refactoring.
- Declarative edit operations.
- Transactional multi-file edits.
- Hybrid textual and structural editing.

Use the actual Qwen model to evaluate these alternatives.

Do not merely compare whether they can theoretically perform the same operation.

Measure how reliably and efficiently Qwen can use each interface.

Investigate alternative representations such as:

```clojure
{:op :replace-definition
 :symbol app.orders/calculate-total
 :source "..."}
```

```clojure
{:op :replace-expression
 :within app.orders/checkout
 :match (* price 0.21)
 :replacement (tax/calculate price)}
```

```clojure
{:op :add-require
 :namespace app.orders
 :require [app.tax :as tax]}
```

These are illustrative possibilities, not mandatory design decisions.

Investigate:

- Stable node identifiers.
- Structural paths.
- Pattern-based selectors.
- Source spans.
- Semantic symbol identifiers.
- Revision hashes.
- Structural fingerprints.
- Edit scripts.
- Edit plans.
- EDN-based editing DSLs.
- JSON-schema-constrained tool calls.
- Grammar-constrained generation.

Compare whether Qwen performs better when it generates complete replacement forms, partial expressions, structured transformations, or conventional patches.

Investigate whether the model should be allowed to choose between editing mechanisms or whether the tooling should select the mechanism automatically.

Address:

- Ambiguous structural matches.
- Stale revisions.
- Comments and whitespace.
- Metadata.
- Reader macros.
- Reader conditionals.
- Discarded forms.
- Quoted expressions.
- Syntax quoting.
- Nested forms.
- Multiple arities.
- Anonymous functions.
- Custom defining forms.
- Multimethod implementations.
- Protocol implementations.
- Namespace changes.
- Multi-file refactorings.

Investigate how rewrite-clj, Parinfer, zprint, cljfmt, and related tools can be combined.

Establish the difference between safely repairing delimiters and silently changing program semantics.

Investigate whether formatting can be performed deterministically without producing unnecessary source changes.

The objective is to identify the editing interface that produces the greatest number of correct changes with the least model effort.

## 12. Idiomatic Clojure and Clojure values

Syntactically valid code that passes tests is not necessarily good Clojure code.

Investigate how to encourage software that reflects the values and philosophy of Clojure:

- Simplicity over complexity.
- Simplicity as distinct from ease.
- Immutability by default.
- Pure functions where appropriate.
- Explicit management of effects.
- Separation of values, identities, and state.
- Data-oriented design.
- Composition.
- Declarative programming.
- Appropriate abstractions.
- Small, focused functions.
- Clear data transformations.
- Information preservation.
- Minimal incidental complexity.
- Avoidance of unnecessary object-oriented patterns.
- Avoidance of unnecessary frameworks.
- Avoidance of premature abstraction.
- Appropriate use of Clojure core.
- Appropriate use of macros.
- Appropriate use of protocols and multimethods.
- Separation of policy and mechanism.
- Functional core, imperative shell.
- REPL-driven development.
- Readability and maintainability.
- Consistency with repository conventions.

Research the work of Rich Hickey and other experienced Clojure practitioners, including relevant talks, essays, books, style guides, and high-quality open-source projects.

Investigate how to operationalize these principles through:

- Curated examples.
- Skills.
- System prompts.
- Repository instructions.
- Retrieval.
- Custom clj-kondo lint rules.
- Static analysis.
- Semantic analysis.
- Deterministic transformations.
- Code review tools.
- Model-based critique.
- Evaluation rubrics.
- Fine-tuning.
- Preference optimization.

Experimentally evaluate whether these interventions improve Qwen's code.

For example, compare:

- Default Qwen.
- Qwen with an idiomatic Clojure skill.
- Qwen with curated examples.
- Qwen with dynamically retrieved examples.
- Qwen with custom lint feedback.
- Qwen with a Clojure-specific review mechanism.
- Qwen with a specialized LoRA adapter, if feasible.

Distinguish between objective correctness, broadly accepted idioms, context-dependent design trade-offs, subjective preferences, and existing project conventions.

Avoid encouraging unnecessarily complicated functional abstractions merely because they appear sophisticated.

The simplest appropriate Clojure solution should generally be preferred.

## 13. Deterministic tooling and intelligence offloading

Develop a systematic framework for determining which responsibilities should belong to the language model and which should belong to deterministic software.

Investigate operations such as:

- Locating definitions.
- Resolving symbols.
- Finding references and callers.
- Finding dependencies.
- Adding and removing namespace requirements.
- Renaming symbols.
- Moving definitions.
- Extracting functions.
- Replacing expressions.
- Repairing delimiters.
- Formatting.
- Detecting unresolved symbols.
- Detecting invalid arities.
- Detecting namespace conflicts.
- Detecting unused bindings.
- Selecting relevant tests.
- Running tests.
- Inspecting runtime values.
- Expanding macros.
- Checking schemas.
- Validating transformations.
- Managing revisions and rollbacks.
- Selecting relevant context.

Classify operations as:

1. Fully deterministic.
2. Deterministic with model-supplied parameters.
3. Heuristic.
4. Model-driven with deterministic validation.
5. Fully model-driven.

Investigate whether deterministic components can eliminate entire model inference cycles.

For example, an edit operation might automatically:

1. Locate a definition.
2. Apply a structural transformation.
3. Validate syntax.
4. Format the changed form.
5. Run incremental static analysis.
6. Return only relevant diagnostics and a minimal diff.

Test whether such combined operations outperform separate low-level tool calls.

Do not assume that deterministic tooling is always preferable. Assess implementation cost, correctness boundaries, error behavior, and whether it introduces unnecessary complexity.

## 14. Tool interface optimization

Investigate how to expose tools in a way that maximizes Qwen's reliability and minimizes its context and reasoning requirements.

Experiment with:

- Tool names.
- Tool descriptions.
- Number of available tools.
- Schema complexity.
- Parameter count.
- Parameter nesting.
- Optional parameters.
- Output formats.
- Error formats.
- Tool discoverability.
- Progressive disclosure.
- Batched operations.
- High-level versus low-level tools.
- Native function calling.
- Structured output.
- Grammar-constrained invocation.
- Automatic validation.
- Automatic context enrichment.
- Deterministic error recovery.

Compare:

- A small number of powerful tools.
- Many specialized tools.
- Hierarchical tool discovery.
- Composable operations.
- Declarative edit programs.
- Direct access to Clojure data structures.
- Conventional JSON-schema-based tools.

Investigate whether JSON, EDN, XML, compact text, or another representation is most efficient for tool outputs consumed by Qwen.

Measure actual token consumption using the relevant tokenizer or reliable server metrics where available.

Do not assume that a more compact character representation necessarily consumes fewer model tokens.

Investigate how tool schemas and descriptions affect Qwen's tool-selection accuracy.

Experiment with removing tools that are rarely useful or that cause confusion.

Investigate whether existing Clojure MCP tools should be exposed unchanged, wrapped, combined, simplified, or selectively enabled.

## 15. Context engineering and RAG

Treat context management as a first-class architectural concern.

The objective is to maximize useful information per token, not to maximize context size.

Experimentally compare:

- Full-file context.
- Repository maps.
- Definition-level retrieval.
- Symbol-aware retrieval.
- Namespace-aware retrieval.
- Dependency graphs.
- Call graphs.
- Exact search.
- Keyword search.
- BM25.
- Vector embeddings.
- Hybrid retrieval.
- Graph-based retrieval.
- Test-aware retrieval.
- Git-history-aware retrieval.
- Runtime-aware retrieval.
- Documentation retrieval.
- Schema-aware retrieval.

Investigate whether Clojure's explicit program structure makes traditional chunk-based vector RAG unnecessarily inefficient.

Explore retrieval units such as:

- Functions.
- Macros.
- Vars.
- Namespaces.
- Protocols.
- Multimethod implementations.
- Records.
- Specs.
- Malli schemas.
- Tests.
- Configuration data.
- Individual expressions.
- Related groups of definitions.

Investigate whether clj-kondo and clojure-lsp provide sufficient information for a deterministic context engine.

Experiment with automatically enriching a symbol inspection request with its relevant callers, dependencies, tests, schemas, and diagnostics.

Investigate:

- Dynamic context budgets.
- Lazy context expansion.
- Incremental retrieval.
- Context invalidation following edits.
- Semantic context reconstruction.
- Context compaction.
- Context caching.
- Version-aware library documentation.
- Dependency source retrieval.
- Retrieval of idiomatic Clojure examples.

Evaluate whether semantic retrieval allows Qwen to successfully complete tasks using substantially smaller context windows.

Measure not only retrieval quality but downstream task success.

## 16. REPL-driven development and runtime intelligence

Investigate how Qwen can exploit the interactive nature of Clojure development.

Consider:

- Persistent nREPL connections.
- Incremental evaluation.
- Runtime introspection.
- Var metadata.
- Argument lists.
- Docstrings.
- Macro expansion.
- Runtime values.
- Interactive debugging.
- Exception analysis.
- Function tracing.
- Namespace reloading.
- Development system lifecycle management.
- Executable examples.
- Hypothesis testing.
- Property-based testing.

Compare:

- Editing without REPL access.
- Editing with unrestricted REPL access in an isolated environment.
- Editing with specialized runtime inspection tools.
- REPL-first development.
- Test-first development.
- Automatic evaluation following structural edits.

Investigate whether deterministic runtime feedback reduces hallucinations, inference cycles, and correction cycles.

Address source/runtime inconsistencies, stale definitions, side effects, namespace reload semantics, rollback limitations, resource limits, and sandboxing.

Ensure final correctness can be independently validated in a clean process.

## 17. Model and inference optimization

Experiment directly with the available Qwen model and inference configuration.

Where supported, investigate:

- Temperature.
- Top-p and top-k.
- Reasoning settings.
- Maximum output tokens.
- Context length.
- Repetition penalties.
- Prompt caching.
- Prefix caching.
- Tool-call parsing.
- Native function calling.
- Structured-output constraints.
- Grammar-constrained generation.
- Quantization alternatives.
- Prompt templates.
- Few-shot examples.
- Stop conditions.

Use model-specific recommended settings as a baseline where appropriate, rather than assuming generic coding defaults.

Measure how these parameters interact with:

- Structural editing.
- Tool selection.
- Clojure generation.
- Idiomatic quality.
- Correction behavior.
- Context retrieval.
- Execution latency.

Investigate effective context capacity rather than relying solely on the advertised maximum context length.

A model that receives less but more relevant context may perform better.

Avoid optimizing inference parameters against a single task or a small number of favorable examples.

## 18. Model training and specialization with Unsloth

Investigate whether model specialization provides meaningful additional benefits beyond improved tooling.

Unsloth is of particular interest as a potential platform for efficient fine-tuning and LoRA experimentation.

Where the necessary infrastructure, model weights, permissions, and computational resources are available, consider practical experiments involving:

- Supervised fine-tuning.
- LoRA.
- QLoRA.
- Continued pretraining.
- Knowledge distillation.
- Preference optimization.
- Reinforcement learning with verifiable rewards.
- Synthetic training data.
- Curriculum learning.
- Tool-call training.
- Agent trajectory training.
- Training on code transformations.
- Training on compiler and lint feedback.
- Training on REPL interactions.
- Training on idiomatic Clojure examples.

Do not assume that fine-tuning on large quantities of raw Clojure source code is the best approach.

Compare potential training objectives.

### A. Clojure language competence

Improve understanding of syntax, semantics, core functions, macros, and language constructs.

### B. Idiomatic Clojure competence

Improve the model's preference for simple, functional, immutable, data-oriented solutions.

### C. Structural editing competence

Train the model to produce reliable structural editing operations and minimal code changes.

### D. Tool-use competence

Improve tool selection, argument generation, interpretation of results, and recovery from errors.

### E. Efficient agent trajectories

Train the model to complete development tasks using fewer inference cycles, fewer tool calls, and less context.

### F. Self-correction

Train the model to interpret compiler errors, lint diagnostics, failing tests, and runtime exceptions.

Investigate potential training datasets from:

- High-quality Clojure repositories.
- Git commits.
- Historical bug fixes.
- Pull requests.
- Code reviews.
- Exercism.
- 4clojure.
- ClojureDocs.
- Public documentation.
- Refactoring examples.
- Verified structural edit operations.
- Successful agent trajectories.
- Compiler and lint corrections.
- REPL-driven development sessions.

You may act as a teacher model to generate candidate training trajectories.

Validate generated trajectories through executable tests and deterministic checks wherever possible.

Preserve both successful and unsuccessful experimental trajectories where useful.

Investigate whether failed trajectories can be transformed into useful correction examples or preference pairs.

Address:

- Licensing.
- Training data quality.
- Contamination.
- Deduplication.
- Repository-level train/test separation.
- Model overfitting.
- Catastrophic forgetting.
- Reproducibility.
- Hardware requirements.
- Training cost.
- Inference overhead.
- Adapter portability.

Keep the original model and its baseline configuration intact.

Use separate adapters or experimental model versions.

If actual training is not feasible, produce a concrete, reproducible training pipeline and explain what infrastructure would be required.

Model specialization should be recommended only when the evidence indicates that it provides additional value.

## 19. Harness integration

A new general-purpose agent loop is probably outside the desired scope unless existing harnesses impose fundamental limitations.

Investigate whether existing systems can provide the necessary infrastructure.

In particular, investigate Pi, Psi, and other extensible coding agents.

Consider:

- Extensions.
- Plugins.
- Hooks.
- Custom tools.
- Tool interception.
- Tool-result transformation.
- System prompt augmentation.
- Dynamic context injection.
- Custom context providers.
- Custom compaction.
- Validation hooks.
- Custom development workflows.
- MCP integration.
- JSON-RPC.
- Direct Clojure library integration.
- CLI integration.

Determine which responsibilities belong in:

1. The model.
2. The inference server.
3. The general-purpose harness.
4. A harness extension.
5. An MCP server.
6. A reusable Clojure library.
7. A persistent workspace service.
8. Deterministic development tools.
9. An external retrieval component.

Investigate whether the optimal solution is:

- An optimized Clojure MCP configuration.
- An extension of Clojure MCP.
- Additional MCP tools.
- A Pi or Psi extension.
- A harness-independent Clojure library.
- A companion service.
- A specialized tool protocol.
- A reusable skill package.
- A specialized model adapter.
- A combination of these approaches.

Do not recreate generic agent infrastructure unnecessarily.

Prefer portability across models and harnesses.

## 20. Experimental matrix

Develop and execute a progressively refined experimental matrix.

An illustrative starting point is:

| Configuration | Intervention |
|---|---|
| A | Qwen with conventional coding tools |
| B | A + idiomatic Clojure instructions |
| C | A + Clojure MCP REPL tools |
| D | A + Clojure MCP structural editing |
| E | D + optimized tool interfaces |
| F | E + semantic code retrieval |
| G | E + automatic validation |
| H | E + optimized REPL workflows |
| I | Best combination of measured interventions |
| J | I + optimized inference configuration |
| K | I + specialized LoRA adapter |
| L | Best overall configuration |

This matrix is illustrative.

Do not blindly execute every possible combination.

Design targeted ablation studies to isolate the contribution of individual interventions.

Use the same model, tasks, evaluation conditions, and resource budgets when comparing configurations.

Repeat experiments where stochastic variation is material.

Randomize task order where useful.

Avoid treating a single successful demonstration as evidence of general effectiveness.

Investigate interactions between improvements.

For example:

- Structural editing may be particularly beneficial for a smaller model.
- Semantic retrieval may reduce context consumption without improving raw coding competence.
- Fine-tuning may improve tool use without improving architectural reasoning.
- Automatic validation may improve correctness but increase tool overhead.
- Combining multiple tools into one operation may reduce inference cycles but make error recovery more difficult.

Use empirical findings to decide which components belong in the final solution.

## 21. Benchmark and evaluation framework

Develop a reproducible Clojure-specific benchmark.

Use a mixture of:

- Small controlled tasks.
- Realistic repository-level tasks.
- Historical bug fixes.
- Existing code modifications.
- Structural editing challenges.
- Refactoring tasks.
- Idiomatic improvement tasks.
- Multi-file development tasks.
- Runtime debugging tasks.

Include tasks covering Clojure, ClojureScript, `.cljc`, and EDN where appropriate.

Use executable tests, hidden tests, property-based tests, behavioral equivalence checks, and static analysis wherever practical.

Separate benchmark tasks into development, validation, and held-out evaluation sets.

Do not repeatedly optimize against the final held-out evaluation set.

Investigate how to evaluate idiomatic quality using a combination of:

- Expert human review.
- Static analysis.
- Custom lint rules.
- Behavioral equivalence.
- Structural metrics.
- Pairwise preference evaluation.
- Independent model-based review.

Do not rely exclusively on an LLM judge.

Do not assume that passing tests proves idiomatic quality or complete correctness.

Make the benchmark independently useful and suitable for open-source publication.

## 22. Metrics and instrumentation

Instrument the experimental environment to collect detailed measurements.

Record:

- Task success rate.
- Semantic correctness.
- Syntax correctness.
- Idiomatic quality.
- Input tokens.
- Output tokens.
- Cached tokens, where available.
- Total inference cycles.
- Tool calls.
- Failed tool calls.
- File reads.
- Bytes or tokens returned by tools.
- Failed edits.
- Correction cycles.
- Repeated actions.
- Context growth.
- Retrieval precision.
- Time to first valid edit.
- Time to successful completion.
- Model inference time.
- Tool execution time.
- Human intervention.
- Unnecessary modifications.
- Diff size.
- Regression rate.
- GPU resource consumption, where measurable.

Calculate useful combined metrics:

- Successful tasks per million tokens.
- Successful tasks per minute.
- Successful tasks per unit of compute.
- Correct edits per model invocation.
- Tokens per successfully completed task.
- Inference cycles per successfully completed task.
- End-to-end latency per successfully completed task.

Include failed tasks in aggregate cost and latency calculations.

Distinguish between improvements that increase absolute correctness and improvements that reduce effort while preserving correctness.

Investigate Pareto-optimal configurations across correctness, code quality, latency, context consumption, and implementation complexity.

Do not optimize individual metrics at the expense of overall software quality.

## 23. Agent trajectory analysis

Capture complete experimental trajectories where possible.

For example:

```clojure
{:experiment/id "structural-edit-001"
 :model "discovered-qwen-model"
 :task/id "checkout-bug-017"
 :configuration :structural-editing
 :events
 [{:type :model-response}
  {:type :tool-call
   :tool :inspect-symbol}
  {:type :tool-result}
  {:type :tool-call
   :tool :replace-expression}
  {:type :validation-result}
  {:type :test-result}]
 :metrics
 {:input-tokens nil
  :output-tokens nil
  :inference-cycles nil
  :tool-calls nil
  :failed-edits nil
  :duration-ms nil}
 :outcome :not-yet-evaluated}
```

The example is illustrative. Populate measurements from actual experiments.

Analyze trajectories to determine:

- Which tool calls were unnecessary.
- Which information was missing.
- Which context was irrelevant.
- Which model decisions caused errors.
- Which failures could have been prevented.
- Which operations could have been combined.
- Which feedback caused successful corrections.
- Which interventions reduced the amount of reasoning needed.

Identify recurring successful development patterns.

Investigate whether these patterns should become:

- Deterministic workflows.
- Composite tools.
- Harness extensions.
- Agent skills.
- Context retrieval policies.
- Training examples.
- Fine-tuning datasets.

Treat agent trajectories as a potentially valuable research artifact in their own right.

## 24. Prototype development

Do not stop at architectural descriptions when a promising hypothesis can be tested using a small prototype.

Develop minimal experimental implementations as appropriate.

Potential prototypes include:

- A simplified structural editing interface.
- A rewrite-clj-based transformation tool.
- A Clojure MCP extension.
- A semantic symbol inspection tool.
- A clj-kondo-backed context provider.
- A clojure-lsp adapter.
- A deterministic validation pipeline.
- A compact tool-response formatter.
- A REPL-aware debugging tool.
- A Pi extension.
- A Psi extension.
- An idiomatic Clojure skill.
- A benchmark execution framework.
- A training trajectory generator.
- An Unsloth fine-tuning pipeline.

Use existing mature libraries wherever possible.

Prefer small, independently testable components.

Discard prototypes that do not demonstrate sufficient value.

Do not turn every experiment into a permanent product feature.

## 25. Alternative architectures

Develop at least three meaningfully different solution architectures.

For example:

### Architecture A: Minimal integration

Existing harness, Clojure MCP, optimized tools, deterministic validation, and idiomatic guidance.

### Architecture B: Clojure intelligence layer

A reusable layer providing structural editing, semantic retrieval, runtime intelligence, context optimization, and validation.

### Architecture C: Model-specialized environment

A combination of optimized tooling, harness integration, curated training datasets, and specialized model adapters.

These are examples, not mandatory conclusions.

Evaluate each architecture according to:

- Measured effectiveness.
- Efficiency.
- Technical feasibility.
- Implementation complexity.
- Maintenance burden.
- Portability.
- Compatibility with existing harnesses.
- Compatibility with different models.
- Existing component reuse.
- Licensing.
- Adoption barriers.
- Security.
- Extensibility.
- Community value.

Prefer the simplest architecture that delivers the required outcomes.

## 26. Open-source product design

The ultimate result must be a coherent solution that developers can realistically install and use.

Investigate whether the product should take the form of:

- A GitHub repository.
- A standalone CLI.
- A Clojure library.
- A Babashka tool.
- An MCP server.
- A Clojure MCP extension.
- A Pi extension.
- A Psi extension.
- A collection of reusable skills.
- A benchmark suite.
- A model adapter.
- A reproducible training pipeline.
- A website documenting and distributing the solution.
- A combination of independently usable components.

Design for:

- Minimal installation effort.
- Sensible defaults.
- Discoverability.
- Existing project integration.
- Local inference.
- Hosted model support.
- Cross-platform compatibility.
- Security.
- Testing.
- Documentation.
- Versioning.
- Continuous integration.
- Licensing.
- Community contributions.

The user should not need to assemble a complicated custom AI infrastructure to benefit from the project.

Explain precisely what makes the solution valuable beyond simply installing existing Clojure MCP tooling.

If experimentation demonstrates that an optimized configuration of existing tools already provides the best solution, accept that conclusion.

Novelty is not more important than effectiveness.

## 27. Research principles

Throughout the research:

- Use current and authoritative sources.
- Inspect source code when relevant.
- Verify claimed functionality.
- Reuse mature software.
- Challenge assumptions.
- Prefer empirical evidence.
- Investigate competing approaches fairly.
- Report negative experimental results.
- Preserve reproducibility.
- Avoid unnecessary complexity.
- Avoid premature architecture decisions.
- Avoid optimizing for benchmark performance alone.
- Avoid overfitting to a single Qwen configuration.
- Avoid confusing syntax correctness with semantic correctness.
- Avoid confusing test success with idiomatic quality.
- Avoid proposing speculative features without explaining their expected value.

Treat every proposed optimization as a hypothesis until adequately supported.

## 28. Required deliverables

Produce the following artifacts where feasible.

### A. Research report

A comprehensive technical report covering:

- Clojure-specific opportunities.
- Existing ecosystem analysis.
- Observed Qwen failure modes.
- Structural editing research.
- Idiomatic Clojure strategy.
- Deterministic tooling strategy.
- Context engineering and retrieval.
- REPL-driven development.
- Inference optimization.
- Model specialization.
- Harness integration.
- Alternative architectures.
- Recommended architecture.
- Risks and limitations.
- References.

### B. Experimental results

Provide:

- Baseline measurements.
- Experimental configurations.
- Comparative results.
- Ablation studies.
- Agent trajectory analysis.
- Failed experiments.
- Successful experiments.
- Observed trade-offs.
- Reproducibility instructions.
- Unresolved hypotheses.

Clearly distinguish actual measurements from estimates and proposed future experiments.

### C. Experimental software

Produce reusable source code for relevant:

- Benchmark runners.
- Instrumentation.
- Tool prototypes.
- Structural editors.
- Retrieval components.
- Harness extensions.
- Validation pipelines.
- Training pipelines.

Do not claim that a component is implemented or working unless it has actually been implemented or verified.

### D. Open-source product proposal

Provide:

- Proposed project identity.
- Product scope.
- Technical architecture.
- Component boundaries.
- Public interfaces.
- Repository structure.
- Installation workflow.
- Representative usage examples.
- Integration strategy.
- Licensing considerations.
- MVP definition.
- Implementation roadmap.
- Maintenance strategy.

### E. Model specialization artifacts

Where justified and feasible, provide:

- Training datasets.
- Verified agent trajectories.
- Fine-tuning scripts.
- LoRA adapters.
- Evaluation datasets.
- Model configuration.
- Reproducible training instructions.

Do not produce these artifacts merely because they are technically possible. Their creation should follow from demonstrated need.

## 29. Final recommendation

Conclude with a decisive, evidence-based recommendation answering:

1. What should actually be built?
2. Which problems does it solve?
3. Which improvements were demonstrated experimentally using Qwen?
4. Which improvements remain hypothetical?
5. What existing software should be reused?
6. What new software should be developed?
7. What should explicitly not be developed?
8. Which model and inference optimizations are worthwhile?
9. Is model fine-tuning justified?
10. What is the smallest coherent initial release?
11. How should the solution be distributed?
12. How can its effectiveness be independently verified?
13. Why would the Clojure community adopt it?
14. How can the project remain simple and maintainable?

Provide a concrete development roadmap prioritized by measured impact, engineering effort, and information gain.

## 30. Initial execution instructions

Begin by inspecting the available environment and identifying how to communicate with the Unsloth-hosted Qwen model.

Then:

1. Establish the exact model and inference configuration.
2. Create an isolated experimental workspace.
3. Establish an initial benchmark.
4. Run baseline experiments.
5. Analyze the resulting failures and inefficiencies.
6. Investigate existing tools relevant to the observed failures.
7. Select the most promising intervention.
8. Implement or configure the smallest experiment capable of testing it.
9. Evaluate the intervention using Qwen.
10. Record the results.
11. Iterate according to the evidence.
12. Consolidate successful interventions into a coherent product architecture.

Do not unnecessarily delay experimentation until the entire literature review is complete.

Research and experimentation should inform each other continuously.

## 31. Guiding principle

**The best AI-assisted Clojure development environment is not necessarily the environment with the smartest model. It is the environment that requires the least intelligence, context, computation, correction, and incidental complexity to produce correct, simple, idiomatic, maintainable software.**

Apply this principle both to the generated software and to the development environment itself.

Your goal is not to create the most sophisticated AI development system.

Your goal is to create the simplest system that demonstrably works exceptionally well.