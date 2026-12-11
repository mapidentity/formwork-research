## Appendix C. Experiment index

Every experiment that produced data, including those stopped early and those superseded. "Runs" are agent runs unless stated. Raw data: `results/<id>/`; record with all numbers and decisions: the journal entry of the same name.

| id | question | design | status | reported in |
|---|---|---|---|---|
| E00, E00b | what is the model, what does the server do | probes of every endpoint and request field | done | 2, Appendix B |
| E01 | single-shot competence by reasoning effort | 161 problems × none / low / high | done | 2 |
| E01c | how idiomatic are those solutions | offline metrics on E01's passing solutions | done | 7.5 |
| E02 | agentic baseline, conventional tools | 8 standalone tasks × 3 | done | 4 |
| E03 | can the model predict evaluation | 130 expressions × none / low / high | done | 2 |
| E04 | checks after every change, first version | `check`, 8 × 3 | **stopped after 13 of 24 runs** (tool defects: a repair note the model could not verify and therefore distrusted; checks after each of several edits of one turn judged states the model never intended) | 7.1 (history) |
| E05, E06, E07 | second version: + REPL tools, + form tools, checks alone | `repl`, `full`, `check`, 8 × 3 each | **stopped after 20, 20 and 16 of 24 runs** (a wrong repair by the inference library then in use; two code versions mixed across the three experiments; nesting notes that repeated) | 7.1 (history), 7.2 |
| repair-bench | accuracy of delimiter repair on synthetic damage | 400 files × 8 kinds of damage × 4 policies; no model | done (v4 with the final code) | 7.2 |
| E08 | the ablation, final tools | `conv`, `check`, `repl`, `full` × 8 × 3, interleaved | done (96 runs; paused and resumed once: the first 50 runs and the last 46 ran on two code versions) | 7.1 |
| E08b | does automatic verification add to it | `auto`, `auto-repl` × 8 × 3 | done (48 runs) | 7.1 |
| E09 | edit interfaces in isolation | 40 edit items × 6 interfaces × none / high; one request each | done (480 trials) | 7.4 |
| E09b | is E09 biased against interfaces that need several calls | 40 items × `edit`, `sexp`, `lines`, `form` × none / high, the model told that it has one response | **incomplete: 146 of 320 trials**; stopped when the slot was given to E17 and E18, not resumed; reported as partial | 7.4 |
| E09c | do the non-thinking sampling settings hurt exact-text edits | 40 items × `edit`, `write` × two sampling variants, thinking off | done (160 trials; one further trial, on a smoke item that a first start without item filter included, is in the file and not used) | 7.3 |
| E10 | does the Pi arm work | 2 smoke runs, stub scenarios | done (not evidence) | 7.6 |
| E11 | does clojure-mcp already solve it | `cmcp-repl`, `cmcp-full` × 8 × 2 (reduced from 3) | see the table of recorded runs below (paused once for server load) | 7.6 |
| E13 | does the effect carry over to an existing harness | Pi without / with the extension, 8 × 1 (reduced from 2, journal 15:05) | see the table below (the extension arm was restarted with the version that also runs the tests; 5 runs of the earlier version are kept but not compared) | 7.6 |
| E14 | which idiom intervention changes the code | the first 81 of the 161 problems (reduced, journal 15:05) × default / skill text / examples / lint feedback / review pass; one control replicate of the default variant (81 requests) was added when the first numbers were seen, its reading rule written first (journal 19:31) | see the table below | 7.5 |
| E15 | storefront pilot | 1 run recorded | stopped on purpose (pilot for load, not analysed) | — |
| E16 | can tooling substitute for reasoning | `conv` vs tooling arm × effort none / low, 8 × 2 | see the table below | 7.3 |
| E17 | larger project; project map; clojure-mcp again | 9 storefront development tasks × 2 × 6 arms (`conv`, `check`, `auto`, `auto-repl`, `auto-repl+map`, `cmcp-repl`); `check` was added before the start, as the arm the selection rule picked on the standalone tasks | see the table below | 7.7 |
| E18 | confirmation on tasks never used for design | 8 held-out storefront tasks × 3 × 2 arms | see the table below | 7.8 |
| E19 | do sampling settings matter | 161 problems × 3 sampling variants with thinking off and one at low effort | done (644 requests) | 7.3 |
| E20 | how much added context before a simple edit suffers | 40 items × exact-text `edit` with the whole project (about 33k tokens) added before the file, at default effort and, time allowing, with thinking off (reduced from four conditions, journal 15:05) | see the table below | 7.3 |
| retrieval (offline) | which retrieval method ranks the code to change first | 9 development-task prompts and 40 edit instructions × 8 methods; no model calls (one arm uses a local embedding model) | done | 7.9 |
| script review | are the analysis scripts right | independent recomputation on a snapshot; 14 findings, all fixed | done | 3.6 |
| Qwen Code | does the hook adapter work in a real harness | stub scenarios + 1 real-model session | done (verification, not a comparison) | 7.6 |

**Runs recorded for the last experiments**, counted from the data when the tables were generated. Five of them were reduced in advance when the model server's single slot turned out to be the limit (journal 15:05); none was extended, except that E14 received the one control replicate named above:

{{table status-table.txt}}

Not run, and why: fine-tuning (no training access, Section 10); grammar-constrained decoding in the agentic loop (collides with thinking on this server, Section 2); embedding retrieval *inside the agent* (the server's embeddings endpoint does not answer; offline, with a local embedding model, it is compared in Section 7.9, and the largest project fits a one-page map); OpenCode, ECA, Aider and Psi as harness arms (time; studied from source, Section 6).

**The brief's illustrative matrix (§20) and what stands for each row here.**

| Brief | Intervention | Here |
|---|---|---|
| A | conventional coding tools | `conv` (E02, E08, E17, E18) |
| B | A + idiomatic instructions | single requests only: the skill-text and examples variants of E14 |
| C | A + Clojure MCP REPL tools | `cmcp-repl` (E17, E11) |
| D | A + Clojure MCP structural editing | `cmcp-full` (E11) |
| E | + optimized tool interfaces | the edit-interface benchmark (E09) and `full` (E08) |
| F | + semantic code retrieval | offline comparison of eight methods (7.9); the project-map arm (E17) |
| G | + automatic validation | `check`, `auto` (E08, E08b, E17) |
| H | + optimized REPL workflows | `repl`, `auto-repl` (E08, E08b, E17) |
| I | best combination | the arm selected by the rule fixed in advance (E17 → E18) |
| J | I + optimized inference configuration | reasoning effort and sampling: E01, E19, E09c, E16 |
| K | I + LoRA adapter | not possible with the access given (Section 10) |
| L | best overall | Section 11 |
