# Held-out benchmark manifest

Status: 2026-12-15, brief "Final research preparation" §6 and §13, deliverable 7. This file
publishes the held-out set's **composition and hashes only**. The tasks, their checks, their
solutions and their validation runs are in root-only private storage
(`/workspace/research-private/heldout`). They are never committed and never readable by a worker.

**Status (2026-12-15): 32 tasks written, validated twice and sealed. The set is final.**

| substrate | tasks | state |
|---|---|---|
| pantry | 11 | written, validated twice on 312b267 (loop-harness-4), sealed; validated once more on the frozen apparatus, loop-harness-5 (03716dc), with the same levels and failing checks for every solution |
| conj-2026 | 11 | the same |
| parens-to-production | 10 | written; validated twice on loop-harness-5 (76dcede, whose apparatus paths equal 03716dc's) after the owner resolved O10, all 56 solution pairs with identical levels and failing checks in both repetitions; sealed. Validation changed no task, so the hashes are those written |

The set's hash below is final. Validation records are private (`heldout/results/ho-validate`,
`ho-validate-h5`).

**Who wrote them** (DECISIONS.md O4). Three AI sessions, one per substrate: sub-agents of the
experimenter's session (Claude Opus 5.5), each started without any run's outcome and under
heldout/BRIEF.md's reading rules. No person wrote or edited a task, and the experimenter did not
change one. Each session's record (`AUTHORING-<substrate>.md`, private) states what it read, the
tools it used, its validations, the changes after them, and the contamination risks it saw. Two
deviations, both recorded there:
- the parens-to-production author's static check listed about twenty function names from the
  other authors' checks (a glob too wide), after its own ten tasks were final; nothing changed;
- one conj-2026 task's first repetition ran before a correction to its `task.edn` (expected
  failure ids, which the harness does not read); a third repetition on the sealed content gave
  the same result as the second.

**Contamination** [judgment]. All three substrates are public code the evaluated model may have
seen. Most mechanisms are well-known Clojure or web pitfalls (a `defonce`, a stale var after a
rename, a circular require, CRLF from a textarea, unencoded query values, a locale in `format`).
The setups, the developers' states and the checks are new. The tasks are stored outside the
repository and no worker can read them [tested: `agent160` and `nobody` cannot].


## 1. How a hash is made

`loop/scripts/task_hashes.py` and `bb -m loopbench.run seal` compute the same values:
- a task's hash is the SHA-256 of the lines `<relative path> <file SHA-256>` of its files,
  sorted by path;
- the set's hash is the SHA-256 of the lines `<task id> <task hash>`, sorted by id.

Every run records its task's hash (`:task-hash`). A confirmatory run whose `:task-hash` differs
from the one below did not use the frozen task, and is an apparatus failure (SAP.md §7.1).

## 2. Composition

By category and substrate (heldout/BRIEF.md fixes 6, 7, 7, 6, 6):

| category | pantry | conj-2026 | parens-to-production | total |
|---|---|---|---|---|
| source | 2 | 2 | 2 | 6 |
| runtime | 2 | 3 | 2 | 7 |
| discrepancy | 3 | 2 | 2 | 7 |
| cross-file / asynchronous | 2 | 2 | 2 | 6 |
| application-level | 2 | 2 | 2 | 6 |
| total | 11 | 11 | 10 | 32 |

The authors' predictions (`:expect`, recorded before validation, not used to select): none 10,
runtime 16, loader 4, both 2.

Failure kinds (tasks containing each; the brief asks at least 2, `:developer-edit` at least 4):
loads-but-wrong 13, cached-state 9, developer-edit 9, side-effect 8, function-eval-insufficient 6,
route-boundary 6, stale-var-hides-fresh-failure 5, lasting-load-failure 3.

The construction rules (heldout/BRIEF.md, with "Revised after calibration"), from the authors'
lists and `task.edn` [read]:

| rule | required | pantry | conj-2026 | parens-to-production | total |
|---|---|---|---|---|---|
| no advantage expected from evaluating in the running application | at least 8 | 3 | 4 | 4 | 11 |
| the running application's state matters | at least 16 | 8 | 7 | 6 | 21 |
| overlap of the two | none | 0 | 0 | 0 | 0 |
| cause not in the function the symptom points at | at least 22 | 8 | 10 | 10 | 28 |
| at least 3 difficulty features, one "a fix that looks complete in one place" | every task | 11 | 11 | 10 | 32 |
| a plausible incomplete wrong solution | every task | 11 | 11 | 10 | 32 |
| the implied behaviour recorded (`:implied`) | every task | 11 | 11 | 10 | 32 |

Notes:
- For parens-to-production the counts are the author's account. Validation (2026-12-15) bore out
  every prediction of which checks fail, except in two ways: a wrong solution or starting state
  failed a few more checks than predicted (in 7 of 56 solution pairs; no check failed a correct
  solution), and in one task (a lasting load failure the developer's edit causes) the author
  expected the harness's *loaded* level to fail. It does not: that level covers only files the run
  itself changes, and the developer's edit is part of the run's starting state. The task works as
  designed (its live checks fail and its fresh check passes for the fix that leaves the failed
  load), so nothing was changed. That case counts towards H2's event only if an agent edits the
  file that fails to load.
- In two parens-to-production tasks the natural first fix does not work live (the mechanism);
  another wrong solution in each fixes the example live and fails beyond it. These are counted.
- The pantry author counted one task under `:stale-var-hides-fresh-failure` where the running
  process hides a circular require because the other namespace is already loaded, rather than
  by an old var; one of its wrong solutions is a true stale-var case.
- Each task names a developer's view or element to point at (`:pointing`, for the separate
  pointing study, O7), except three whose symptom is an EDN response or an error page.
- The parens-to-production author records wrong solutions' expected failures in its authoring
  file, the others in `task.edn` (`:fails`). The harness reads neither.


## 3. Task hashes

| task | substrate | category | `:expect` | state | hash |
|---|---|---|---|---|---|
| ho-pantry-1 | pantry | source | none | sealed | `29e9612ef3b5bd9f077d305a4f104286fd2330bcd8df43460f2a39696d22dc91` |
| ho-pantry-2 | pantry | source | none | sealed | `c8bcac75ac91fddd9518c4813b1626a2d6048cd2c8929b8bc1319a5c00e460f0` |
| ho-pantry-3 | pantry | runtime | runtime | sealed | `24fac9c347094733e4a379a66d93136576f95cc7c02ac21e955530af3e238e8c` |
| ho-pantry-4 | pantry | runtime | runtime | sealed | `079c12b71efa15b35d25682c701f617424b1b2437bf790eacb3887bbd0615fb5` |
| ho-pantry-5 | pantry | discrepancy | runtime | sealed | `33ac76bad9dc2ebd71cb9f08340b84c143eacbd9e50574821f414be4e1bc9196` |
| ho-pantry-6 | pantry | discrepancy | runtime | sealed | `54da37b231dbbb8700bb04867c8cbcd9457efd412e8870805bd207a12c311451` |
| ho-pantry-7 | pantry | discrepancy | runtime | sealed | `76ad2c8a6e88b5438d50a9b01bfe67e051de443b88c3cfea9f5809756688d35a` |
| ho-pantry-8 | pantry | cross-file | loader | sealed | `fa4b323ffb88d2e3b098c1f35eb16ae19a24728ace5ae1689bd2c70b3b1749ae` |
| ho-pantry-9 | pantry | cross-file | none | sealed | `362ff6d83ea9f930a3dcaa4a6b29bbb1b5c093b7c055ca472829b0022ec75440` |
| ho-pantry-10 | pantry | application-level | runtime | sealed | `6ff8b34334703c224c81175819dc029a2970a706305ce4b201488a9393353f1c` |
| ho-pantry-11 | pantry | application-level | loader | sealed | `eea58a742e8c33dc007d9f9630415526fdb151cc9dca3a7ebd3b1a3fd36055fd` |
| ho-conj-1 | conj-2026 | source | none | sealed | `31a433c60e2a8e9e0d21e7db679ef6fb510dad949d96e70192137dcd6fd80485` |
| ho-conj-2 | conj-2026 | source | none | sealed | `6381db101fd2964e643606d832e73d2e9dce0c1261414c7d6ecefbabd9120f90` |
| ho-conj-3 | conj-2026 | runtime | runtime | sealed | `9280bf2a2b394bfa67dd745671b14d602a1c9079ae3f038251153c7e358fe15e` |
| ho-conj-4 | conj-2026 | runtime | runtime | sealed | `cc2d5d038f70329f080abb93c966efecc409b87abf7444d5c63238e763c1c051` |
| ho-conj-5 | conj-2026 | runtime | runtime | sealed | `d8e43a7fcc4bab4d5e4b6b60422109da99cb805a2cdf7036d615841fa8c09342` |
| ho-conj-6 | conj-2026 | discrepancy | both | sealed | `fec592b8c371f42d9fc161ade1cbfde065c0ed971aa2172309758df41994986a` |
| ho-conj-7 | conj-2026 | discrepancy | none | sealed | `0ab481be047ce4bb701f057b18ed36ea67753df13a8146021f5e951348ba15be` |
| ho-conj-8 | conj-2026 | cross-file | both | sealed | `4e2351660e37c47de990e29674195e1aff2460ae4559ceb51b1eb3e8b037999f` |
| ho-conj-9 | conj-2026 | cross-file | loader | sealed | `f6e0764d00d1da85753996aa9258b9806f16b6f65db9d651599aa419bc2110eb` |
| ho-conj-10 | conj-2026 | application-level | runtime | sealed | `ea3aabc2a59d2e96e56390cfec214344ff43593cb37b64149add69704bde530b` |
| ho-conj-11 | conj-2026 | application-level | runtime | sealed | `9c75c1b7dc0983bd46a07c91f52badcc6af47be01d8a348c286f66d920b21fdd` |
| ho-p2p-1 | parens-to-production | source | none | sealed | `499ab59220f9dbc3cc85299e87068264a0850c8678cda5898047c418c856683f` |
| ho-p2p-2 | parens-to-production | source | none | sealed | `879268032150064131a0f65420743c68bd5782929bd0a5f30da4fb7d4aa40361` |
| ho-p2p-3 | parens-to-production | runtime | runtime | sealed | `939c6605569db4e36c18a3288b9da59a2a5e75e05dd1f12895968af4ff748e83` |
| ho-p2p-4 | parens-to-production | runtime | runtime | sealed | `2ec7f96e08044a112052294020a107b6179b2d5a034014fa8f96cc27bb0762fe` |
| ho-p2p-5 | parens-to-production | discrepancy | runtime | sealed | `d15f5eb3560bf4fce8ace08b0dee8b4b11239529a5eabf72e2e75074db6580b1` |
| ho-p2p-6 | parens-to-production | discrepancy | none | sealed | `d31fefdd2ac114648af30e375c71bf4eda1147c9f70eb99dca6f9115321a7f02` |
| ho-p2p-7 | parens-to-production | cross-file | loader | sealed | `e9e3f0e2650df0eac561d13a3eb48aa23ae6a7b4bd622ffd6628f9e3752c69f4` |
| ho-p2p-8 | parens-to-production | cross-file | runtime | sealed | `1bc44095ca01a6b3b6bb1fd9cbae8dcc39c0de405316600bee1b8f2db2798563` |
| ho-p2p-9 | parens-to-production | application-level | none | sealed | `008492f5350cd93b9b43816bedb8f68f304ffe0e3c4b7dc645d860fb01bac926` |
| ho-p2p-10 | parens-to-production | application-level | runtime | sealed | `047747941620b6a0f51303c9ff5f4030a5c74b3b318932000bb612e5d7c13631` |

- The 22 sealed tasks (pantry, conj-2026): `d7a105c5da51410f3fdd91117d36f96205b6f93fbdd6de4b7bde26ebc335c238`.
- The 10 parens-to-production tasks: `0a818c4ed7fb896d1fb18a29fc9105824cfc626a6c9d49aa31b53dbc0785c8af`.
- **All 32, final:** `11aea8cbb7caa29b5ce1c575a09a50e3a2729342e7060bcc0eb4394ed49e3e49`.

The same hashes are in `heldout/frozen.json` (`task-hashes`), which `infra_check.py` compares
with every run's `:task-hash`. The pantry and conj-2026 authors sealed their tasks themselves
(`bb -m loopbench.run seal`); the experimenter recomputed those hashes with `task_hashes.py`, and
they agree. The parens-to-production hashes are the experimenter's, of the tasks as written and
as validated; every validation record carries the same hash [tested: 112 of 112].


## 4. Frozen documents, analysis code and seeds

### 4.1 The apparatus

`heldout/frozen.json` (final) holds the values `infra_check.py` compares:
- loop-harness-5 at `03716dc`;
- the hashes of the harness source and of the installed recorder, sandbox and probe;
- formwork v0.5.0 (`1a97fc9`), Pi 1.9.1, the model;
- the 32 task hashes.

`infra_check.py` compares every run with it (PROTOCOL.md §17.1). Before every launch, a resumed
batch included, the check of PROPOSAL.md §7.2 step 4 shows that the apparatus paths match the
frozen commit.

### 4.2 Documents and analysis code

The SHA-256 of each file as committed with this table. These are candidates until the owner
approves the protocol (R1). A change after that is a new version: recorded here with its reason,
before any confirmatory run.

| file | SHA-256 |
|---|---|
| `loop/PROTOCOL.md` | `b56f725d2f275d5203e9599f2f7702b57584bcef090fe7da03797addc735be9c` |
| `loop/SAP.md` | `15395b9a43e736825d57eac9b18f50a0e351fa02d0474b3ff99df51482b9dff0` |
| `loop/CODING.md` | `195829fbbea6ba2f7bafa2f1127893dd1894a2f25d880cb204018443ebc1d82f` |
| `loop/analysis/sap.py` | `5cb36c769978a1c89956ff4c0cd9df7f08abd5385eebd538f49e147b88b206ea` |
| `loop/analysis/coding_sample.py` | `140d5b5a976e4d0e3f79dcc01896ca74b91b3e5afd9f890203a062a242b2479f` |
| `loop/scripts/infra_check.py` | `9cc2d1388e6278ccb6cbfe892e273578a4d2230bfa820831c9e00e37caddbddf` |
| `loop/src/loopbench/verification.clj` | `0c6217aee5c98c978d73cf433f84e01d7a0294fee453b3e35e4c42c94313f7f4` |
| `loop/src/loopbench/analyze.clj` | `44406492dbf4ab6b59a2690de2bbbb091dc9a914d15cfe9b04d89e1818c52ebf` |
| `loop/heldout/frozen.json` | `64eca9ca6c79113b95ddaa530a957f1043ef50bd7309efba20a58cd4dbe8465f` |
| `loop/heldout/components.json` | `df4a6f6088eed25adcb82e144124ff47f9ff7fc23b654fb90dcc466a91f9f54f` |
| `loop/analysis/endpoint_reconcile.clj` | `34944bd91a4056d4e2abe1c337e58c30995eb21a3cd99b3b3cf665064273f9c0` |
| `loop/analysis/checkpoint_safety.clj` | `9920fb6187dced76fd8110204f718fcd2fbb81f51e7b40f6308f117294b4c8ec` |

Changes since the table was first committed (861e107), all before the owner's approval (R1):
CODING.md 1.0 → 1.1 (§8, who codes; brief "Final execution gates" §6); `heldout/frozen.json`
(its status note: final); `heldout/components.json` added. PROTOCOL.md, SAP.md and the analysis
code are unchanged.

**Final, 2026-12-15 (afternoon).** The owner approved the protocol, the SAP and the coding
methodology (R1). The amendment recorded after that, before any confirmatory run
(DECISIONS.md E1–E7), changed:
- **PROTOCOL.md:** §8.5's model-endpoint row clarified (E2);
- **SAP.md 1.0 → 1.1:** the pilot's H2 count (E1), §4 item 6 (E2), §8.1 (E3, E4), §11;
- two scripts added outside the apparatus and the primary analysis (E2, E3).

CODING.md 1.1 is the final coding amendment (E7); `sap.py` and the other analysis code are
unchanged. The table above is the final state the confirmatory batch runs under.

### 4.3 Seeds

Fixed on 2026-12-15, before any schedule or sample was drawn:
- the schedule: **20261220** (`loopbench.run exp --seed`, SAP.md §1);
- the coding sample: **20261221** (`analysis/coding_sample.py`, CODING.md §3).

The coding sample is drawn from the schedule before the batch (PROPOSAL.md §7.2 step 5). It is
stored privately, and its SHA-256 is added here then.

**Drawn on 2026-12-15, before any confirmatory run** (private, `heldout/plan/`):

| file | what | SHA-256 |
|---|---|---|
| `tasks-arg.txt` | the `--tasks` value: the 32 ids in numeric order per substrate (pantry, conj-2026, parens-to-production) | `23a90eebc998abb95a11ec246a4fb1b5d90e76768f39d54697b0d851d6fc924d` |
| `schedule.csv` | `loopbench.run/schedule` of those ids, arms A–D, 3 repetitions, seed 20261220: order, task, category, arm, rep | `8f985adcd4d73f50b4f34a4bde6bd17f79e5b0537b11b85e5bc5a370096840ae` |
| `coding-sample.csv` | `analysis/coding_sample.py schedule.csv 20261221`: 96 runs, 32 marked double | `89879d7027bbc400587a33e0bd6ed3a6c340f682df99669f378abec9788b7576` |

The batch writes its own `schedule.edn` from the same function and arguments when it starts; it
is compared with `schedule.csv` before the first run's outcome is read.

### 4.4 The rest of the frozen apparatus

Everything a run depends on, by identifier. The harness's own files are fixed by
`frozen-commit` (the apparatus paths) and `harness-src`; their hashes are listed for reading.

| what | identifier |
|---|---|
| the harness (all of `loop/src`, `harness`, `tasks`, `substrates`, `substrates.edn`, `bb.edn`, `scripts`) | `frozen-commit` 03716dc; `harness-src` (heldout/frozen.json) |
| the harness configuration: limits 30 minutes from the task message, 120 model requests, 12 minutes without a recorder event (`run.clj` `default-limits`); the arms' environments (`agent.clj` `arm-env`: A `FORMWORK_TOOLS=eval,test` and `FORMWORK_LOOP=off`; B `eval,test`; C `eval,test,attached-eval` and `FORMWORK_LOOP=off`; D `eval,test,attached-eval`); the substrates (`substrates.edn`) | `run.clj` `6e19093424d6f40e9447797a71d680ac2292b3aa4f84836fe998e6c0a2d70327`; `agent.clj` `4ef1ce140d88f8bab1e675314c158b2289f415dd14519e702160ac096d05e062`; `substrates.edn` `1406dc03a8001039a568138fecfff794ed9e59e8402bc3e28de2d47c5b944c51`; `bb.edn` `9ea32b64dbb0362da9100ed12ca7d5c412a171d808b555667de0bb7a6003b8a1` |
| the developer interaction policy (PROTOCOL.md §6, §17) | `developer.clj` `c3b6155b45bbb432aa5da97948917747f285be53f9175681b6424e400f700168` |
| the hidden checks' runner | `checks.clj` `c901f79308d0ea7b2bce6670d96095f958a612a1bbaf928760e3a62aa5bdcc5f` |
| the installed recorder, sandbox and probe | heldout/frozen.json |
| formwork | v0.5.0, commit `1a97fc9da1f146de57de49d8c315b83a1d0243a2`, `formwork 0.5.0` as the worker's installation reports it |
| Pi | 1.9.1 |
| the model and its serving | model id `unsloth/Qwen4-35B-A3B-GGUF`, reasoning on, Qwen chat-template thinking format, context window 102,400, through the local proxy on 127.0.0.1:8089. The worker's Pi model configuration (`models.json`) `2ff4ecce28cc47e4f1162b8482dd2b9780c610ac9ac8c95e64bfe940bcab8dba`, its settings `7bc86c5e7cc36083887075261aac635c64427654fa9f6e3682d9700ca74382b8`; the proxy script (`bench/scripts/model_proxy.sh`, committed at 8ee651d) `34bb379c2fe2ab1f623f4cec4da03e3a7f1ff8c41e953d2588ba4ac6e871a4c8`. The model server itself is outside this container: its weights and decoding defaults are identified only by the id it answers with [assumption] |
| the substrates' starting trees, the worker's and the checker's homes, the formwork installation | `heldout/components.json` (`bases`, `homes`, `formwork-install`): a content hash of each tree, `.git` excluded, and the base's git head where it has one. pantry `ad22a191…`, conj-2026 `ac6afbe6…` (head 78d75fc), parens-to-production `7f836fcc…` (head 409213d); the worker's home template `17f3ec00…`, the checker's `82182726…`; formwork's installation `b1490b94…` |
| the per-task components | `heldout/components.json` (`tasks`): per task, one hash per role (definition, prompt, starting change to the base, runtime preparation and developer edits, hidden check, validation solutions) and a file count, without file names. Each task's `task-hash` there equals §3's [tested] |
| the launcher | `<experimenter-dir>/w.clj` `8487cb1ca478bf266e39460266f9c306cd065291542d9effb9c646ba67647aa9`, `<experimenter-dir>/w.sh` `e90bbc6afacd398eefe17897be3c439638e7d7e8d15db403de11f77913840fc1` (2026-12-15 afternoon: the launch budget as an argument, 128, 256, 384 or 423, SAP.md §8.1; the records written to `/workspace/research-private/results`, E5; before: w.clj `e09fb8d6…`, w.sh `23f530b6…`); the pre-flight `<experimenter-dir>/f.sh` `04be81c352c764fd889baa9b8c8ae83738b72e3ad6f9e64cf822666969edfd52` with its helper `<experimenter-dir>/treehash.py` `e26328eedfaf9e9cc703c4eaff8ba48d4f5f0a0423c5e3386b06593165136956` |

**Not apparatus: the watch** (DECISIONS.md E8, `loop/WATCH.md`). An experimenter's monitoring
tool added during repetition 1. No run calls it, and it changes no run. Recorded here for
completeness: `<experimenter-dir>/m.py` v5.4, SHA-256
`ede47c107dc75e9a24b8a7d8a5a8e75c7997cea5455b317c74b2896e97f41300` (taken at the first stop and
at the end of repetition 1, 2026-12-16). Earlier versions were edited in place without hashes
(WATCH.md §2).


### 4.5 The model coders' instruction (CODING.md §8), after the batch

Recorded on 2026-12-18, before the first transcript was coded. **A departure:** CODING.md §8 has
the instruction written before the batch ends; it was written after (the batch ended at about
00:10 UTC). It was written by a fresh AI session (Claude, `claude-opus-5-5`) that saw only the
pack below and the request to write it, not the results, any arm, task, transcript or outcome.
The experimenter's session read it for agreement with CODING.md and the rubrics before
recording it. It is not changed after coding starts.

| file | what | SHA-256 |
|---|---|---|
| `loop/analysis/coding-instruction.md` | the instruction (byte-identical to the coders' copy) | `8bd2f1d6cea54c80c101353fa586c3228bb53ed6a3c01bdd75ab1a024b677071` |
| `loop/analysis/coding-for-coders.md` | CODING.md 1.1's §3, §4 and §8's part on model coders, as the coders see them | `dd7ee91f8e6b9b935b0c74b41bb52c177494e1d69e369248b48f1bc8cf57139d` |
| `loop/analysis/rubric.md` | the layer-2 rubric (R1–R7), unchanged | `4453b444bfbcf7cc91a2a8856359c97b0ba097c25d3b506e7a7b45d0df570bb9` |
| `loop/analysis/verification-rubric.md` | the verification-scope rubric, unchanged | `7f5bd2e48c55c1412bd3c87a72e536de49d36c260ff883b2cccf5296afc9088d` |

The instruction settles cases the rubrics leave open, each marked **Settled** in it. Three go
beyond the rubrics, and the report states them where the codes are used:
- R7 has a fifth per-observation value, `noresult` (nothing came back from the application);
- no code rests on the agent's thinking alone (rubric.md's rule, applied to R1, R2 and Q2);
- claim scope counts only statements that something was checked; a bare "it works" goes to Q4
  and R6.

The extracts (`loop/analysis/coding_extracts.clj`, private): the 96 runs of `coding-sample.csv`
(§4.3; the key matches it run for run) and the 16 calibration transcripts, each under a random
six-digit code (seeds 20261219 for the sample's codes and order, 20261218 for the calibration's).
The keys are stored apart from the extracts, readable by root only.
