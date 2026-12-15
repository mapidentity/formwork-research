# Held-out benchmark manifest

Status: 2026-12-15, brief "Final research preparation" §6 and §13, deliverable 7. This file
publishes the held-out set's **composition and hashes only**. The tasks, their checks, their
solutions and their validation runs are in root-only private storage
(`/workspace/research-private/heldout`). They are never committed and never readable by a worker.

**Status (2026-12-15): 32 tasks written; 22 sealed; 10 pending validation.**

| substrate | tasks | state |
|---|---|---|
| pantry | 11 | written, validated twice on 312b267 (loop-harness-4), sealed; validated once more on the loop-harness-5 candidate (03716dc), with the same levels and failing checks for every solution |
| conj-2026 | 11 | the same |
| parens-to-production | 10 | written and checked statically: every patch applies in the harness's order, every file reads. Not validated: its application cannot start until O10 is resolved (ISOLATION.md §10). Validation may change a check, and so a hash |

The set is final when the parens-to-production tasks are validated twice and sealed
(PROPOSAL.md §7.2 step 3). Until then the set's hash below is provisional.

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
- For parens-to-production the counts are the author's account of tasks nobody has run yet;
  validation tests them (each wrong solution must fail exactly what its author predicted).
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
| ho-p2p-1 | parens-to-production | source | none | written; validation pending (O10) | `499ab59220f9dbc3cc85299e87068264a0850c8678cda5898047c418c856683f` |
| ho-p2p-2 | parens-to-production | source | none | written; validation pending (O10) | `879268032150064131a0f65420743c68bd5782929bd0a5f30da4fb7d4aa40361` |
| ho-p2p-3 | parens-to-production | runtime | runtime | written; validation pending (O10) | `939c6605569db4e36c18a3288b9da59a2a5e75e05dd1f12895968af4ff748e83` |
| ho-p2p-4 | parens-to-production | runtime | runtime | written; validation pending (O10) | `2ec7f96e08044a112052294020a107b6179b2d5a034014fa8f96cc27bb0762fe` |
| ho-p2p-5 | parens-to-production | discrepancy | runtime | written; validation pending (O10) | `d15f5eb3560bf4fce8ace08b0dee8b4b11239529a5eabf72e2e75074db6580b1` |
| ho-p2p-6 | parens-to-production | discrepancy | none | written; validation pending (O10) | `d31fefdd2ac114648af30e375c71bf4eda1147c9f70eb99dca6f9115321a7f02` |
| ho-p2p-7 | parens-to-production | cross-file | loader | written; validation pending (O10) | `e9e3f0e2650df0eac561d13a3eb48aa23ae6a7b4bd622ffd6628f9e3752c69f4` |
| ho-p2p-8 | parens-to-production | cross-file | runtime | written; validation pending (O10) | `1bc44095ca01a6b3b6bb1fd9cbae8dcc39c0de405316600bee1b8f2db2798563` |
| ho-p2p-9 | parens-to-production | application-level | none | written; validation pending (O10) | `008492f5350cd93b9b43816bedb8f68f304ffe0e3c4b7dc645d860fb01bac926` |
| ho-p2p-10 | parens-to-production | application-level | runtime | written; validation pending (O10) | `047747941620b6a0f51303c9ff5f4030a5c74b3b318932000bb612e5d7c13631` |

- The 22 sealed tasks (pantry, conj-2026): `d7a105c5da51410f3fdd91117d36f96205b6f93fbdd6de4b7bde26ebc335c238`.
- All 32, provisional until the parens-to-production tasks are sealed:
  `11aea8cbb7caa29b5ce1c575a09a50e3a2729342e7060bcc0eb4394ed49e3e49`.

The same hashes are in `heldout/frozen.json` (`task-hashes`), which `infra_check.py` compares
with every run's `:task-hash`. The pantry and conj-2026 authors sealed their tasks themselves
(`bb -m loopbench.run seal`); the experimenter recomputed those hashes with `task_hashes.py`, and
they agree. The parens-to-production hashes are the experimenter's, of the tasks as written.


## 4. Frozen documents, analysis code and seeds

### 4.1 The apparatus

`heldout/frozen.json` (a candidate) holds the frozen values:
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
| `loop/PROTOCOL.md` | `ceaff26b304bd3cd8ebde8d8c4193d11cb6ff31021f725e4a0b94582590d59e9` |
| `loop/SAP.md` | `1fee77c535c345198f9444bdba787e023a37887be7dc49fe2538efe31a8fdd36` |
| `loop/CODING.md` | `f4424986ac8bb5e8789984b13b7bbd42bc8a1b75ea7980beab7e144027e6eaa8` |
| `loop/analysis/sap.py` | `5cb36c769978a1c89956ff4c0cd9df7f08abd5385eebd538f49e147b88b206ea` |
| `loop/analysis/coding_sample.py` | `140d5b5a976e4d0e3f79dcc01896ca74b91b3e5afd9f890203a062a242b2479f` |
| `loop/scripts/infra_check.py` | `9cc2d1388e6278ccb6cbfe892e273578a4d2230bfa820831c9e00e37caddbddf` |
| `loop/src/loopbench/verification.clj` | `0c6217aee5c98c978d73cf433f84e01d7a0294fee453b3e35e4c42c94313f7f4` |
| `loop/src/loopbench/analyze.clj` | `44406492dbf4ab6b59a2690de2bbbb091dc9a914d15cfe9b04d89e1818c52ebf` |
| `loop/heldout/frozen.json` | `e0b336b01cdb3c6e324178caf2c1ccf81ac4de4dbad5c959fd5d11e2963383b1` |

### 4.3 Seeds

Fixed on 2026-12-15, before any schedule or sample was drawn:
- the schedule: **20261220** (`loopbench.run exp --seed`, SAP.md §1);
- the coding sample: **20261221** (`analysis/coding_sample.py`, CODING.md §3).

The coding sample is drawn from the schedule before the batch (PROPOSAL.md §7.2 step 5). It is
stored privately, and its SHA-256 is added here then.

