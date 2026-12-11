### 7.4 Edit interfaces (E09, E09b)

**Question.** Structural editing is the first idea everyone has for an AI working on Lisp code: address forms instead of text, and delimiter errors become impossible. Does this model edit more reliably through a structural interface than through the text tools every harness already has?

**Set-up.** 40 edit items: one file of the storefront (25–287 lines, median 118), one precise change request, an executable check of the requested behaviour plus the project's tests. Ten kinds of change, four items each: add a clause, wrap an expression, new `let` binding, change arguments, change deep inside a literal, edit a threading pipeline, several sites, edit a test, new form, delete. The file is in the prompt; the model gets one tool and one response, and every tool call of that response is applied in order. Six interfaces × two effort levels (thinking off, default) = 480 trials.

| interface | what the model has to supply |
|---|---|
| `write` | the whole new file |
| `edit` | old text (exact, unique) and new text — the tool of Pi, Claude Code, Qwen Code, … |
| `lines` | first line, last line (the listing is numbered), new lines |
| `form` | the name of a top-level form and its complete new code |
| `sexp` | an old expression and a new one; matched structurally, whitespace-insensitive (formwork's `replace-sexp`; the same idea as clojure-mcp's `clojure_edit_replace_sexp`) |
| `patch` | a unified diff, applied with `patch -l -F3` |

"Pass raw" is the file as the calls left it; "pass" is after formwork's delimiter repair on the result, which is what an agent would experience with the feedback layer in place.

| interface | effort | pass raw | **pass** | 95% CI | output tokens | did not apply | applied, wrong |
|---|---|---|---|---|---|---|---|
| `write` | default | 40/40 | **40/40** | 91–100% | 1,862 | 0 | 0 |
| | off | 36/40 | **38/40** | 84–99% | 1,756 | 0 | 2 |
| `edit` | default | 35/40 | **36/40** | 77–96% | 226 | 0 | 4 |
| | off | 28/40 | **28/40** | 55–82% | 150 | 0 | 12 |
| `lines` | default | 30/40 | **36/40** | 77–96% | 258 | 0 | 4 |
| | off | 26/40 | **32/40** | 65–90% | 148 | 0 | 8 |
| `form` | default | 32/40 | **32/40** | 65–90% | 377 | 4 | 4 |
| | off | 29/40 | **29/40** | 57–84% | 270 | 1 | 10 |
| `patch` | default | 11/40 | **11/40** | 16–43% | 311 | 25 | 4 |
| | off | 22/40 | **24/40** | 45–74% | 216 | 10 | 6 |
| `sexp` | default | 7/40 | **9/40** | 12–38% | 225 | 30 | 1 |
| | off | 16/40 | **17/40** | 29–58% | 176 | 19 | 4 |

*E09, n = 40 per cell, one trial per item. Paired by item (exact McNemar): `edit` against `sexp` 36 vs 9 with thinking (28 items only `edit`, 1 only `sexp`; p < 0.0001) and 28 vs 17 without (p = 0.007); `edit` against `lines` and `form`: no difference at either effort (p ≥ 0.34); `write` against `edit`: 40 vs 36 (p = 0.13) with thinking, 38 vs 28 (p = 0.006) without.*

**What fails, and why** (from the recorded error of every failed trial):

1. **The structural interface fails on its arguments.** All 49 `sexp` failures to apply have the same cause: `old` is not a complete expression. In 23 it is the beginning of a form without its end; in 26 it begins in the middle of a form, so that it holds closing delimiters without their openers. The tool description says "one or more complete expressions exactly as they occur in the file"; the model selects *lines*. A structural tool turns the delimiter problem from "the result does not read" (which a repair step can fix afterwards) into "the request does not read" (which nothing can fix but another request).
2. **Unified diffs fail the same way**: 35 of 80 patches are rejected by `patch` (17 "malformed patch", 18 without any hunk it recognizes).
3. **More thinking makes both worse**: `sexp` 9/40 with thinking against 17/40 without (p = 0.04), `patch` 11/40 against 24/40 (p = 0.001). For `edit` it is the reverse (36 vs 28, p = 0.02).
4. **Exact-text `edit` never failed to apply** — 80 of 80. With the file in view, copying text exactly is something this model does reliably. In the agent runs, where the model's picture of the file can be stale, 42 of 975 `edit` calls found no match (4.3%; in 29 of the 168 runs on the standalone tasks), and none matched more than once; each costs one turn (Section 4.3, row 13).
5. **`edit`'s failures are incomplete changes, not wrong ones** [H]: without thinking the model made exactly one call in all 40 trials, and 10 of its 12 failures are on the three kinds whose changes usually span more than one place (several sites; a new form and its use; changed arguments and their callers). In 12 of all 16 `edit` failures the project's tests still pass and only the check of the requested behaviour fails. In an agent loop the model would continue in the next turn; this protocol does not let it. A follow-up that tells the model it has a single response (E09b) was stopped at 146 of 320 trials when the slot was needed for the experiments of 7.7 and 7.8, and not resumed. On the trials it has, compared with the same items here: the three interfaces that work pass 99 of 111 instead of 89 (12 items gained, 2 lost; exact McNemar p = 0.013 — an incomplete, non-random half of the design and a comparison chosen after seeing it); `edit` without thinking passes 16 of 21 instead of 13 and still makes exactly one call per trial; `sexp` is not rescued (7 of 35 against 12). The hypothesis stays open: the instruction seems to make the single response more complete, not longer.
6. **Addressing a form by name (`form`) is no better than `edit`** and costs 67–80% more output, because the whole form is rewritten; 5 calls named a form that does not exist.
7. **Line ranges (`lines`) need the repair step**: 12 of the 68 passes exist only because of it — a replaced range that drops or duplicates the closing delimiters of the form around it. With repair it is level with `edit`.
8. **Whole-file `write` is the most reliable and the most expensive**: 78 of 80, at 5–12 times the output tokens of the others on files of this size (8 times `edit` with thinking, 12 times without), and the factor grows with the file.

Repair changed the result file in 28 of the 480 trials; 20 of those pass only because of it; in no trial did a result that passed without repair fail with it.

**What follows for the design** [J].

- Keep the harness's own text tools as the edit interface. For this model they are the interface with the best ratio of reliability to output, and they are what the harness's prompt, the model's training and its users already assume.
- Put the Clojure knowledge on the *result* side: repair what indentation decides, report what was changed, show what the linter and the tests say. This removes the one advantage structural editing has (results that always read) without asking the model for well-formed structural arguments.
- Do not build expression-level structural editing for this class of model. Offer form-level replacement at most as an optional tool. In the `full` configuration of E08, which offers form tools next to the text tools, the model replaced a form by name 29 times in 8 of 24 runs and inserted one 7 times; all 36 calls applied. It still made 117 exact-text edits (6 without a match), and the arm did not differ from `repl`, the same configuration without the form tools, in passes (20 against 21 of 24), turns or tokens (Section 7.1).

**The hard cases of structural editing** (brief §11), as the prototype's optional form tools treat them [M: unit tests and `formwork/test/scenarios/hard_cases.clj`; no model involved]:

| Case | Behaviour |
|---|---|
| Metadata, docstrings, multiple arities | a form is addressed by its name whatever precedes it (`(defn ^:private f …)` is `f`); the whole form is replaced, all arities at once |
| Multimethods | `defmulti` is `area`, each method is `area :circle`: distinct addresses |
| Protocols, records, custom defining forms | addressed by the name after the head (`defprotocol Store`, `defrecord Mem`, `defroute home`); `extend-protocol Store` shares its address with the protocol, and such an ambiguous address is refused with the candidates listed |
| Reader conditionals, discarded forms (`#_`), `comment` blocks at top level | listed in the outline, no address: they can only be changed with the text tools |
| Comments and whitespace | everything outside the replaced form is kept byte for byte, including the comment above it |
| Strings, comments, quoted and syntax-quoted code | expression matching works on parsed forms: a match inside a string or a comment is not a match; code inside a syntax quote is matched like any other |
| Ambiguous structural matches | an expression that occurs more than once is refused unless all occurrences are asked for |
| Unbalanced new code | repaired by the same rule as file edits, and reported; code that cannot be read is refused and the file is untouched |
| Stale revisions | none possible: every call reads the file as it is; there are no node identifiers to go stale |
| Namespace changes, multi-file refactorings | no dedicated operation; done with the conventional tools and validated by the diagnostics delta |

Not compared with the model: zipper paths, stable node identifiers, structural selectors, pattern-based rewriting, declarative edit programs and transactional multi-file edits. The one result that bears on them is finding 1: this model fails to deliver well-formed *expressions* as arguments in most attempts, and every one of those interfaces asks for at least that.

**The tool interface as a whole: the brief's list** (§14). What was varied, what was only observed, and what was left alone:

| Question | Evidence | Reading |
|---|---|---|
| Number of tools | 4 tools (1.9k characters of definitions, as the compact JSON that is sent), 6 (3.5k), 9 (5.5k), 7 with clojure-mcp's REPL profile (5.7k), 16 with all of clojure-mcp (30.5k); 7.1, 7.6, 7.7 [M] | the effect measured in 7.1 comes with **no** added tool; every added tool is used by some runs and ignored by others |
| High-level or low-level tools; combined operations | whole file, exact text, line range, form, expression, diff (this section); the edit that also repairs, lints and tests (7.1) [M] | the lowest-level interface the model already knows, with the combination done behind it |
| Tool names and descriptions | not varied. The names of the four conventional tools are those of Pi and Claude Code; the model called the form-replacement tool in 8, and either form-editing tool in 10, of the 24 runs that offered them [M] | [H] untested: other names or descriptions change how often optional tools are chosen |
| Schema complexity, parameter count, nesting, optional parameters | all tools flat, 1–4 parameters, code as raw text; 3,040 calls, none malformed (7.3) [M]. The interfaces that fail (expression, diff) fail on the *content* of an argument, not on the schema | nothing to gain from simpler schemas for this model; nesting and optional parameters were not varied |
| Native function calling, structured output, grammar-constrained invocation | native calling works without exception; a grammar collides with thinking on this server (Section 2) [M] | native calling; no grammar |
| Output format of results | [M] The same content as compact text, compact JSON and one-line EDN, counted by the server's tokenizer: the outline of a 33-form source file 968 / 1,170 / 1,301 tokens (pretty-printed JSON 2,063, EDN 1,588); six linter findings 97 / 176 / 205; a failing test run 3,021 tokens as the runner prints it, 1,064 condensed. The full counts are below the table. The effect of the format on what the model does next was not measured | compact text, one item per line: a fifth to a half fewer tokens than the cheapest structured form, and nothing in the measurements argues for structured output towards the model; never pretty-print |
| Error format | the wording of the notes was revised once after reading the first traces: a repair note names the smallest change per line ("line 206: added `)`" instead of "removed `]`, added `)]`"), a nesting note names the line and the form it is indented under [one design iteration, not a controlled comparison] | a note names the file, the line, what was changed or found, and nothing else |
| Discoverability, progressive disclosure, hierarchical discovery | not tested: with four to nine tools there is nothing to discover. clojure-mcp's sixteen definitions cost 30.5k characters in every request; 7.6 | [J] disclose by event (a note appears when it applies) rather than by catalogue |
| Batched operations | the model batches by itself: 9–16% of turns with calls carry more than one call, and 27–42% of edit calls, by arm, share a turn with another edit to the same file (38% in the baseline; Section 8) [M] | no batch tool needed; the checks run once per call and report per file |
| Automatic validation, context enrichment, error recovery | 7.1, 7.2 [M] | the core of the design |
| Many specialised tools or few powerful ones; clojure-mcp's tools unchanged, wrapped or selected | 7.6, 7.7 [M] | few: clojure-mcp's three-tool REPL profile changed nothing measurable on the standalone tasks and cut compute time on the larger project; its sixteen-tool set kept every project file readable and nearly doubled the output tokens (+90%, p = 0.004). [J] Take the mechanism (checks in the write path), not the catalogue |
| Declarative edit programs, direct access to Clojure data structures | not tested beyond the expression interface | finding 1 argues against: they require well-formed expressions as arguments |

Characters and tokens of those payloads (`bb scripts/format_tokens.clj`; counted by the server, no generation; the last column is relative to the first row of each block):

{{pre format-tokens.txt}}

**Limits.** One response per trial (finding 5); small files with the current text in the prompt, which favours exact matching and whole-file rewriting; one model; items from one code base written for this purpose; one trial per cell and item.
