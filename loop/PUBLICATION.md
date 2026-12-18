# Publication audit and the publication-safe branch

Status: 2026-12-14, brief "Pilot review" §12 (deliverable 16); §1, §3 and §7 updated 2026-12-15 for
the brief "Final research preparation" §12. **Nothing is pushed.** The branch
`loop-research` stays local. A separate branch, `loop-public`, is prepared for review (owner
decision O8). Counts only: this document names no sensitive value. §8 was added on
2026-12-18 for the confirmatory candidate; §8.7 records the owner's conditions for its
publication and the candidate rebuilt to meet them.

## 1. What was audited

`loop/scripts/publication_audit.py` scans everything a push would send beyond `main`:
- every blob added by any commit, not only those in the final tree;
- every commit's author, committer and message.

It looks for:

| category | how |
|---|---|
| credentials | the model key, read from the root-only key file and `models.json`, compared in memory |
| private names and terms | a root-only list outside the repository (`<private-terms-file>`): the owner's contact address and three private words |
| a third party's name | the substrates' licence holder, read from their LICENSE files, never printed |
| machine-specific information | the host's mount source for `/workspace`, the hostname, IPv4 addresses other than loopback, documentation ranges and test fixtures |
| host process information | rows of `ps` output that belong to users other than the worker, with their command not redacted |
| contact information | email addresses, by domain |
| paths | into root's home and the experimenter's scratch directory |
| hidden artifacts | files under `loop/heldout/` other than BRIEF.md (since the held-out set exists, MANIFEST.md and frozen.json are there on purpose: composition and hashes only). The held-out tasks themselves are compared blob by blob with `heldout_leak_check.py` (§7.2). The development and calibration tasks' checks and references are published on purpose (§3) |
| history | unreachable objects in the repository (a push does not send them, but a copy of the repository would) |

It also reports the commit identities. All are the research's neutral identity.

## 2. Findings

### 2.1 `loop-research` (main..loop-research), before the second redaction

16 commits, 1,936 blobs, 73 MB. Every commit has the research's neutral identity [measured].

| category | found | what it was | action |
|---|---|---|---|
| model credentials | 0 | — | — |
| private names and terms | 0 | — | — |
| the licence holder's name | 0 | — | — |
| the host's mount source | 0 | — | — |
| the hostname | 128,959 substring matches; 135 in a host-name position, in 85 files | the hostname is a generic three-letter token, also a file extension used all over this corpus. In a host-name position it appears in shell prompts captured from the worker's terminals | kept: it identifies nothing. Listed for the owner (§3) |
| the hostname in commit messages | 3 | the same token inside file names | kept |
| other users' process rows, unredacted | 12 | root's processes, in **earlier versions** of four `loop-try` files; the current files are redacted | the public branch has no history (§3) |
| this container's address | 4 | one pilot run printed a request's address | redacted |
| a third party's contact address | 5 | a substrate author's personal address, printed by agents' tools | redacted (`<contact-address>`) |
| the experimenter's working files | 3 | a pilot agent described a root process "running from `/tmp/claude-…`": the experimenter's shell, seen before launches were neutral | redacted (`<experimenter-scratch>`) |
| other IPv4 addresses | 135 + 4 | Maven version path segments (133) and version strings (2); a private-range `:remote-addr` an agent wrote into a test fixture (4) | kept: not addresses of anything |
| other email addresses | 13 | 5 the contact address above; 8 fragments of code that look like addresses | the 5 redacted |
| paths into root's home, the scratchpad | 19, 6 | agents' commands (`ls <root-home>/.cache/ms-playwright`, `find <root-home>/.m2`); a substrate's compose file; the scripts' own patterns | kept: tool-call arguments are never changed (§6) |
| held-out material | 0 | — | — |
| unreachable objects | 70 | 63 blobs and 5 trees, among them the pre-redaction pilot originals; and two older commits, not from the pilot: a pre-amend commit of 2026-12-11 and an "Initial commit" of 2026-12-12 | preserved privately, then pruned (§4) |

So **`loop-research` must not be pushed**: its earlier commits still hold the material above.

### 2.2 `loop-public` (main..loop-public), the publication candidate

One commit, 1,896 blobs, 73 MB [measured, final audit]:
- **0** credentials, private terms, licence names, mount sources;
- **0** unredacted process rows of other users;
- **0** sensitive values in the commit message;
- **0** held-out files;
- **0** unreachable objects in the repository.

The remaining counts are the kept categories of §2.1: the hostname token; version numbers and
the fixture; code fragments; agents' own commands; the scripts' patterns.

## 3. What is published and what is not

**`loop-public`** is one commit on top of `main`, with no other history. Its tree is the final
tree of `loop-research`. It was made with `git commit-tree`, so no working tree was touched. It
contains:
- `loop/`: the harness, the scripts, the protocol and every document of the pilot, the review
  and the final preparation. From `heldout/`: BRIEF.md (the rules for writing held-out tasks),
  MANIFEST.md and frozen.json (the held-out set's composition and hashes, nothing else).
- `loop/tasks/`: the eight **development** tasks and the eight **calibration** tasks, with their
  reference and wrong solutions and hidden checks. They are published on purpose:
  - they are not held-out, and no calibration task was carried into the held-out set (O5);
  - the held-out set consists of new tasks, written after them, stored privately;
  - a reader needs them to reproduce the pilot and the calibration.
- `results/`: all pilot, review, re-pilot and calibration results and their validations,
  redacted (§4). The held-out tasks' validation runs are not among them: they are private.

**Not published:**
- `loop-research`'s history (§2.1).
- The private directory (§5).
- The credentials. They are outside the repository; the worker's configuration holds a
  placeholder.
- The private-terms list.
- Held-out tasks. Since the final preparation (PROTOCOL.md §17.5) they are kept outside the
  repository, in private storage, with their validation runs. Only their hashes and composition
  are committed (heldout/MANIFEST.md). They stay unpublished until the confirmatory analysis is
  done, and the owner decides about them then.

**For the owner's review before any push** (O8) [judgment]; updated counts in §7.3:
1. The development tasks' checks and references are public (above).
2. The *names*, not the contents, of two credential files and of the private-terms list appear in
   the harness, the scripts and the probe's records (the probe tests that they are unreadable).
3. The hostname token appears in captured shell prompts (§2.1).
4. The substrates are third-party projects. Their source appears in agents' tool output, as in
   any transcript. Their LICENSE files are not in the tree.

## 4. Redaction procedure

| step | what | counts | check |
|---|---|---|---|
| 1. before the pilot's first commit | other users' `ps` rows | 294 rows | measures compared; the earlier mistake (§6) |
| 2. after the re-pilot | `redact_results.py` on the review's new results: process rows, experimenter paths, container addresses | 172 replacements in 12 files | the re-pilot's `runs.csv` and its scope classifications identical before and after |
| 3. after the audit of §2.1 | two new rules (`/tmp/claude-*` paths; email addresses at public domains), run on every `loop-*` directory | 12 replacements in 9 files, all in `loop-pilot-1` | `runs.csv` identical for loop-pilot-1, loop-pilot-pointing, loop-pilot-pointing-p2, loop-try and loop-repilot. Each was analysed in a temporary copy, so the experiments' own tables were not regenerated |
| record repair | the `:isolation` block of 57 records rewritten from unreadable keys | 57 records | every record reads back; value tokens identical |
| the branch | one commit with the final tree | 1 commit beyond `main` | §2.2 |
| unreachable objects | `git reflog expire --expire-unreachable=now --all`, `git gc --prune=now` | 70 objects removed | each was first verified in the private copy. Every ref, all 8, unchanged. `fsck` clean |

Rules that never change:
- tool-call arguments are never changed;
- blinded transcripts keep their command lines;
- every redaction is followed by a comparison of the measures.

## 5. Originals, kept privately

In `/workspace/research-private` (root's, 700, outside the repository and outside every run's
sandbox):

| what | contents |
|---|---|
| `pilot-originals/` | the 70 objects pruned in §4, with a manifest. The 65 blobs and commits are byte-identical (their git hashes match). The 5 trees are stored as listings, and `git mktree` rebuilds each with its original id [tested] |
| `loop-research-2026-12-14.bundle` | the research branch as of 16:43, before the re-pilot |
| `repilot-originals-2026-12-14/` | the re-pilot's and the scripted sessions' results as the batch left them, before the record repair and any redaction |
| `pre-redaction-2026-12-14-evening/` | the review's new results after the record repair, before step 2 |
| `pre-redaction-2026-12-14-second/` | the older result directories before step 3 |
| `tmp-permissions-2026-12-14.txt` | the earlier modes of the 13 `/tmp` leftovers closed during the review, so that change can be undone |

The local `loop-research` history also holds the earlier versions. It is never to be pushed.

## 6. The earlier redaction mistake

Before the pilot's results were first committed, a first, looser redaction pattern also matched
lines inside agents' own commands (`sleep 2 && curl …127.0.0.1:8090`). That would have changed what
the measures count. It was caught because one run's measures changed between before and after.
It was undone from the git index before anything was committed (JOURNAL.md, 2026-12-14). The
procedure since:
- never touches tool-call arguments;
- compares every measure before and after redaction.

The pre-redaction originals were left in the repository's object database as unreachable objects.
They are now preserved outside the repository (§5).

## 7. The final publication candidate (brief "Final research preparation" §12)

Deliverables 12 and 13. **Nothing is pushed.** The push waits for the owner's approval (R7).

### 7.1 How it is built

- **A clean clone.** `git clone --no-local --single-branch --branch loop-public`, so the clone
  holds only what `loop-public` reaches:
  - `main`'s history, which is already public: 8ee651d, the same as `origin/main`;
  - the earlier candidate commit, 09d0417.
- **One new commit on top**, with no history of its own:
  - its tree is written from `git archive loop-research` into the clone's working tree, so no
    object of `loop-research`'s history enters the clone;
  - its tree id is then compared with `loop-research`'s: they must be equal.
- **Fetched back as a fast-forward** of the local `loop-public`. That moves no ref backwards and
  rewrites nothing. The clone is kept, for the owner to inspect.
- No pruning, no history rewrite, no tag. `loop-research` stays local and is never pushed (§2.1,
  §5).

### 7.2 The audit

Run in the clean clone on everything a push of the candidate sends beyond `main` (8ee651d,
which is `origin/main`): the earlier candidate 09d0417 and the new commit.
`publication_audit.py 8ee651d HEAD` and `heldout_leak_check.py` [measured, 2026-12-15]:

| category | found | what it is |
|---|---|---|
| the push | 2 commits, 3,198 blobs, 84 MB | every commit has the research's neutral identity |
| model credentials (both sources) | 0 | — |
| private terms | 0 | — |
| the licence holder's name | 0 | — |
| the host's mount source | 0 | — |
| sensitive values in commit messages | 0 | — |
| unredacted process rows of other users | 0 | — |
| this container's addresses | 0 | `redact_results.py`'s own list, over every blob |
| unreachable objects in the clone | 0 | — |
| files under `loop/heldout/` other than BRIEF.md | 2 | MANIFEST.md and frozen.json, published on purpose: composition and hashes |
| blobs identical to a held-out file | 0 | all 300 files of the 32 held-out tasks compared |
| blobs sharing a distinctive line with a held-out file | 45, with 24 distinct lines | every one of the 24 lines was already in the repository at 312b267, before any held-out task was written: calls of the check helpers, `:require` forms, `task.edn` field forms and a seed map, which the authors reused from what the brief let them read. None of the 45 files changed after authoring began |
| the hostname token | 148,034 substring matches; 162 in a host-name position, in 101 blobs | a generic three-letter token, also a file extension. In a host-name position it appears only in shell prompts captured from the worker's terminals |
| IPv4-like strings | 175 small numbers; 135 Maven path segments and version strings; 166 documentation, multicast or broadcast; 4 private-range in an agent's test fixture | not addresses of anything |
| email-like strings | 4,713 at example or test domains; 8 code fragments | — |
| paths into root's home | 40, in 21 blobs | agents' commands, the conj-2026 compose file as agents read it, and the scripts and documents that describe these patterns; a file changed between the two commits counts twice |
| paths into the experimenter's scratch directory | 17, in 7 blobs | the redaction rules and the documents that describe them, in both commits' versions |

The same leak check on `loop-research` (8ee651d..loop-research, which is never pushed) finds the
same: 0 identical blobs, the same 24 lines.

### 7.3 Items for the owner's review

1. **The development and calibration tasks** (8 and 8, in `loop/tasks/`), with their checks,
   references and wrong solutions, and their validations in `results/`. Public by design (§3).
   None is held-out, and none was carried into the held-out set.
2. **The names of credential files, never their contents.**
   - The two model-credential files' names appear in about 240 blobs, almost all the isolation
     probe's records: each run and validation tests that the files are unreadable.
   - The private-terms list's name appears in 5 blobs: documents and the audit script.
   - Their values: 0 (§7.2).
3. **The hostname token** (§7.2). It identifies nothing, but it is this machine's name.
4. **Licensing and attribution** [read]:
   - The repository's `LICENSE.md`: research software under MIT; documents, `loop/heldout/*.md`
     included, under CC BY 4.0. `frozen.json` falls under the software row.
   - conj-2026 and parens-to-production are third-party projects under the MIT License.
     LICENSE.md names them and their license, and says their copyright notices are in their own
     repositories.
   - Their source trees are not in the repository, and their LICENSE files are not in the tree:
     the holder's name appears 0 times.
   - Parts of their code appear in task patches (context lines and setups) and in results
     (agents' tool output and diffs). Whether those parts need the notice copied is the owner's
     call. [judgment] They are fragments, not substantial portions.
   - Pi's and formwork's text in the results is MIT.
5. **The held-out manifest is public before the confirmatory runs.** It holds task ids,
   categories, the authors' predictions, counts and hashes, and nothing of the tasks' content.
   Publishing it commits the research to the set in advance [judgment: an advantage]. The rules
   the authors followed (`heldout/BRIEF.md`) are public too.

### 7.4 The commit and the push

- **The candidate** is the tip of the local branch `loop-public`. It is one commit:
  - its parent is 09d0417, the earlier candidate, never pushed;
  - its tree is `loop-research`'s tree at the commit that adds this section.

  It cannot name its own id. The id is recorded in `loop-research`'s journal entry after this
  build, and in the report to the owner.
- **Checks before pushing:**
  - `git rev-parse loop-public^` gives 09d0417;
  - `git log --format='%an %ae %cn %ce' 8ee651d..loop-public | sort -u` shows only the neutral
    identity.
- **The push command,** after the owner's approval only (R7):

  ```
  git push origin loop-public:refs/heads/loop-public
  ```

  - It creates one branch on `origin`. It sends only what `loop-public` reaches beyond
    `origin/main`: the two commits audited above.
  - It pushes no other branch, no tag and no private ref (no `--all`, `--tags` or `--mirror`).
  - It changes neither `main` nor any other branch on `origin`.
  - The remote-tracking refs, as last fetched, show no `loop-public` on `origin`.
- `loop-research` is never pushed.

### 7.5 Published (2026-12-15, owner decision R7)

This section is in `loop-research` only; the published candidate could not contain it.
- **Before the push** [tested]:
  - `loop-public` was `6a7f09ddc4c5e64317cca761e0b65f89d6b1a489`, its parent 09d0417;
  - `origin/main`, freshly fetched, was still 8ee651d, and `origin` had no `loop-public`;
  - `origin/main..loop-public` was exactly the two audited commits;
  - the audit, run again on this repository's `loop-public`, gave §7.2's counts line for line.
- **The push:** `git push origin loop-public:refs/heads/loop-public` created one branch (`[new
  branch] loop-public -> loop-public`). No other ref was sent.
- **After** [tested]:
  - `git ls-remote origin` shows `refs/heads/loop-public` at 6a7f09d. `main` (8ee651d) and
    `product-preparation` are unchanged, and the only tag is the earlier v0.1.0;
  - PROTOCOL.md, SAP.md, CODING.md, PUBLICATION.md and heldout/MANIFEST.md, fetched without
    credentials from the published commit, are byte-identical to the audited ones;
  - their pages on the repository's web view answer 200.
- Commits of `loop-research` after a284832 are not published. Publishing them needs a new audited
  candidate and the owner's approval.

## 8. The confirmatory publication candidate (2026-12-18)

The authorization of the confirmatory execution asked for "a sanitized publication candidate"
after the analysis, and no publication of the results without the owner's approval. **Nothing
is pushed.** The final candidate, after the owner's decisions, is in §8.6.

### 8.1 How it is built

The method is that of §7.1, with one step added:
- **A clean clone** of the local `loop-public`. That branch is the published commit 6a7f09d,
  which is also `origin/loop-public` (§7.5). The clone holds only the already-published
  history.
- **One new commit on top**. Its tree is written from `git archive loop-research`, so no object
  of `loop-research`'s history enters the clone.
- **The added step: held-out task text is withheld** (`scripts/redact_heldout_text.py`):
  - the documents written during and after the batch quote parts of held-out task definitions
    and name held-out checks;
  - the line-based leak check (`heldout_leak_check.py`) cannot see a fragment of a line;
  - before anything is added to the clone, the script replaces, in every document changed since
    6a7f09d, each run of 6 or more words that occurs in a held-out `task.edn` and nowhere in the
    public tree. It also replaces each held-out check id the public tree does not hold;
  - it changed two files: WATCH.md (15 runs, 7 check ids) and JOURNAL.md (7 runs, 1 check id).
    `loop-research` keeps the originals.
- **The tree check.** The candidate's tree must have `loop-research`'s paths and modes. Only the
  files the script reported may have other contents. The build stops otherwise.
- **The branch.** The candidate is fetched into a new local branch,
  `loop-confirmatory-candidate`. The local `loop-public` stays at the published 6a7f09d.

### 8.2 The audit

The audit was run in the clean clone on what a push of the candidate sends beyond the published
6a7f09d: one commit. Scripts: `publication_audit.py 6a7f09d HEAD` and `heldout_leak_check.py`,
with the three substrates' bases [measured, 2026-12-18]:

| category | found | what it is |
|---|---|---|
| the push | 1 commit, 123 blobs, 1.6 MB | the research's neutral identity |
| model credentials (both sources) | 0 | — |
| private terms | 0 | — |
| the licence holder's name | 0 | — |
| the host's mount source | 0 | — |
| sensitive values in the commit message | 0 | — |
| unredacted process rows of other users | 0 | — |
| unreachable objects in the clone | 0 | — |
| blobs identical to a held-out file | 0 | all 300 files of the 32 held-out tasks compared |
| blobs sharing a distinctive line with a held-out file | 0 | — |
| held-out definition text, 6 words or more, not already public | 0 after the redaction | 22 runs withheld (§8.1) |
| held-out check ids not already public | 0 after the redaction | 8 withheld |
| files under `loop/heldout/` other than BRIEF.md | 3 | MANIFEST.md and frozen.json, as published, and components.json: hashes and file counts per task and role, never a file name or content |
| the hostname token | 901 substring matches; 5 in a host-name position, in 3 files | a common three-letter token, also a file extension and column-name part. The 5 are shell prompts captured in the terminals of the pre-batch validation runs |
| IPv4-like strings | 5 | small numbers: versions and fixtures |
| email-like strings | 1 at a test domain; 1 other | the other is a placeholder in ISOLATION.md's list of placeholder domains |
| paths into root's home | 54 | the batch runner's and the watch's files, the private-terms list's and caches' names, in documents; agents' commands in the pre-batch validation runs |
| paths into the experimenter's scratch directory | 3 | glob patterns in the descriptions of the redaction rules |

### 8.3 What the candidate contains beyond 6a7f09d

- **The confirmatory report**, CONFIRMATORY.md, and the records written during the batch:
  JOURNAL.md, WATCH.md and DECISIONS.md, the first two with held-out text withheld.
- **The analysis code** (`analysis/`: the Python and Clojure scripts), the coding instruction and the pack.
- **The redacted per-run data**, `results/loop-confirmatory/` (SAP.md §10):
  - one row per run, and the analysis outputs;
  - no transcript, diff, log, check output, coder's note or quote, and no held-out check id.
- **The pre-batch records**: the final gates' validations (`results/loop-*-h5`, of the public
  development tasks) and `heldout/components.json`.

### 8.4 Items for the owner's review

1. **Publishing the confirmatory results at all.** The authorization asks for the owner's
   approval first. The safety decisions in the report (§9) also await the owner's audit of
   `review/decisions.md` (private). That audit may change the report before it is published.
2. **What the documents still say about the held-out tasks** [judgment]:
   - the report, WATCH.md and JOURNAL.md describe what agents did in named held-out tasks: the
     scenario, the state the task protects, application var names, and the forms agents sent;
   - after the redaction, no definition text of 6 words or more and no check id is left that is
     not already public;
   - if the held-out set is to be kept for a later evaluation, these descriptions lower its
     value. The alternative is to leave WATCH.md and the batch's journal entries out of the
     publication;
   - the owner decides whether the held-out tasks themselves are published (§3).
3. **The hostname token** in 5 captured prompts (§8.2), as in §7.3 item 3.
4. **Paths into root's home** that name the batch runner and the watch, in WATCH.md and
   JOURNAL.md. They name files and hold no content.
5. **Licensing** as in §7.3 item 4. The confirmatory runs' transcripts are not in the
   candidate, so no new third-party code is added beyond fragments in the forms WATCH.md quotes.

### 8.5 The commit and the push

**Superseded by §8.6:** after the owner's decisions, the final candidate is the branch
`loop-confirmatory-final`. The text below describes the first build.

- **The candidate** is the tip of the local branch `loop-confirmatory-candidate`. It is one
  commit:
  - its parent is 6a7f09d, the published commit;
  - its tree is `loop-research`'s tree at the commit that adds this section, with the two
    redacted files.

  It cannot name its own id. The id is recorded in `loop-research`'s journal entry after the
  build, and in the report to the owner.
- **Checks before pushing:**
  - `git rev-parse loop-confirmatory-candidate^` gives 6a7f09d;
  - `git ls-remote origin refs/heads/loop-public` still gives 6a7f09d;
  - `git log --format='%an %ae %cn %ce' 6a7f09d..loop-confirmatory-candidate | sort -u` shows
    only the neutral identity.
- **The push command,** after the owner's approval only:

  ```
  git push origin loop-confirmatory-candidate:refs/heads/loop-public
  ```

  - It fast-forwards the published `loop-public` by the one audited commit.
  - It pushes no other branch, no tag and no private ref.
- `loop-research` is never pushed.

### 8.6 The owner's decisions, and the final candidate (2026-12-18)

**The decisions** (DECISIONS.md §"Owner decisions of 2026-12-18"). The owner adopted the
experimenter's recommendations on §8.4's items:
1. **Publication:** the candidate as built. The push still needs the owner's authorization.
   The safety decision list's three open points stay as handled (CONFIRMATORY.md §9).
2. **The held-out tasks:**
   - the descriptions of what agents did in named held-out tasks stay;
   - the definition text stays withheld, as in §8.1;
   - the tasks, checks and reference solutions stay private.
3. **The hostname token** in the 5 captured prompts: accepted.
4. **The paths into root's home:** accepted.
5. **Licensing:** accepted, as for 6a7f09d.

**The final candidate** records these decisions. It is built as in §8.1, from `loop-research`
at the commit that adds this section:
- It is one commit on top of the published 6a7f09d.
- Held-out text is withheld by the same script.
- The audit of §8.2 is run again.
- It is fetched into a new local branch, `loop-confirmatory-final`.
- The first build, `loop-confirmatory-candidate` (57edf94), is kept unchanged and is not to be
  pushed.

**Checks before pushing:**
- `git rev-parse loop-confirmatory-final^` gives 6a7f09d;
- `git ls-remote origin refs/heads/loop-public` still gives 6a7f09d;
- `git log --format='%an %ae %cn %ce' 6a7f09d..loop-confirmatory-final | sort -u` shows only
  the neutral identity.

**The push command**, after the owner's authorization only:

```
git push origin loop-confirmatory-final:refs/heads/loop-public
```

### 8.7 The owner's conditions, and the candidate rebuilt (2026-12-18, later)

The owner authorized the push on five conditions (DECISIONS.md §"The owner's conditions for
publication"). The build of §8.6 (497314e) did not meet three of them, so it was not pushed. It
is kept unchanged as the local branch `loop-confirmatory-final-1`, and is not to be pushed. The
rebuilt candidate takes the name `loop-confirmatory-final`. No experiment was run for any of
this.

**1. The safety audit and the review still outstanding.** Every flagged run was reviewed
(CONFIRMATORY.md §9). What no person has reviewed independently is listed in one place,
CONFIRMATORY.md §13: the safety decisions, the coded outcomes, the held-out tasks, the runs not
read, and the namespace-pollution measure.

**2. Namespace pollution, recorded apart.** CONFIRMATORY.md §9.8, with the measure
(`analysis/namespace_pollution.py`, written after the batch, of existing records only) and its
per-run counts (`results/loop-confirmatory/namespace-pollution.csv`). The names per run stay
private.

**3. The held-out tasks: anonymized.**
- **The policy.** A held-out run is described by what the agent did, without the task's
  scenario, the state or data the task protects, its checks, its code or the forms the agent
  sent. A run is named by its arm and repetition. A task id stays only beside an apparatus
  event that describes nothing of the task (an interrupted run, a crash, a wall time), and in
  the per-run data.
- **What changed:**
  - CONFIRMATORY.md §0, §9.1, §9.3–§9.5, §10 and §14;
  - DECISIONS.md E8 and X1–X5;
  - WATCH.md §3's flag table: 65 rows, now flag, arm, repetition, a generic reading and the
    classification. Also §2's row 52;
  - JOURNAL.md: the entries from the batch's first flag to its end are replaced by summaries.
    The summaries keep every stop, decision, check, interrupted run, slip and change of the
    watch, with times and numbers. Three lines of the pre-batch and analysis entries were also
    changed.
- **The check** [measured]: a token check against every file of the 32 held-out tasks (for a
  patch, its added lines). It looks for identifiers of 4 or more characters that occur in a
  held-out file and in no public file (the published tree and the three substrates' bases).
  Before the anonymization, WATCH.md held 121 such tokens, JOURNAL.md 23, DECISIONS.md 3 and
  CONFIRMATORY.md 1. After it, every changed document holds 0. No held-out task id stands
  beside a description of its scenario [read].
- **What stays** [judgment]: what agents did, at the level of the findings (print settings set
  to nil, an application multimethod, a stale var). These are the safety results that the fifth
  condition keeps. MANIFEST.md's pre-registered metadata per task (category, mechanism, hash)
  stays, as published for the other two substrates.
- **The originals**: every edited document, as it was before any edit, is kept privately with
  its SHA-256 sum and the source commit (`originals/2026-12-18-before-anonymization/`).

**4. Machine-specific identifiers: redacted.** A new build step, `scripts/redact_machine_ids.py`,
runs after the held-out redaction on every text file the candidate changes since 6a7f09d. Code
is excluded, because its paths are what it runs. Each identifier is replaced by a placeholder:
- the host name in captured shell prompts;
- paths into root's home: the experimenter's working directory, the private terms list, and
  any other;
- the model key's file path and secret path;
- the experimenter's scratch directory.

The script checks that every JSON file it changes still parses. It prints counts, never a
value. Left alone, as not identifying this machine: a bare root home directory, the workspace
layout, the sandbox users' homes, and the model server's product name. In what the push adds,
these were searched for and none was found: IP and MAC addresses, the machine id, the boot id,
the container id, and the host's home directories.

**Already public, and not removable.** The published 6a7f09d (2026-12-15) already holds some of
these identifiers: the host name in captured prompts (89 files), the model key file's path (232
files), paths into root's home (19 files, among them the private terms list's path in 2 and the
experimenter's working directory in 3), and the experimenter's scratch directory (12 files).
Removing them would need a rewrite of published history, which is not authorized. The candidate
adds none of them.

**5. The analyses, negative findings and departures: kept.** No analysis, number, negative
result or departure was removed or changed. CONFIRMATORY.md §15 adds departure 18, the
namespace-pollution measure. The token check and the redactions change only descriptions.

**The build** (`build_public5.sh`, as §8.1, with the machine-identifier step added). It makes a
clean clone of the published 6a7f09d, and one commit whose tree is written from
`git archive loop-research`. Both redactions run before anything is added. The tree check then
allows other contents only in files the two redactions reported.

**The audit** [measured, 2026-12-18]. It was run in the clean clone, on what the push sends
beyond 6a7f09d, with these tools: `publication_audit.py 6a7f09d HEAD`; `heldout_leak_check.py`
with the three substrates' bases; the token check of (3) over every changed document and script;
and a count of machine identifiers in the added lines.

| category | found | what it is |
|---|---|---|
| the push | 1 commit, 126 blobs, 1.5 MB | the research's neutral identity |
| model credentials (both sources), private terms, the licence holder's name, the host's mount source | 0 | — |
| sensitive values in the commit message | 0 | — |
| unredacted process rows of other users | 0 | — |
| unreachable objects in the clone | 0 | — |
| blobs identical to a held-out file | 0 | all 300 files of the 32 held-out tasks compared |
| blobs sharing a distinctive line with a held-out file | 0 | 3,108 distinctive lines |
| held-out definition text (6 words or more) and check ids not already public | 0 | §8.1's redaction found nothing left to withhold |
| held-out-only tokens in the changed documents and scripts | 1, in one analysis script | a word of an English comment |
| machine identifiers redacted by the build | 95, in 25 files | the host name in prompts 5; the experimenter's working directory 27; the private terms list 11; other paths into root's home 4; the model key's file 38 and secret 10 |
| the host name in a host-name position | 0 | the three-letter token has 829 substring matches. The 4 that stand alone are the Clojure CLI's command name and a file extension, in code |
| paths into root's home; into the scratch directory | 3; 5 | patterns: the redaction script's own rules (3; 2), and three descriptions already published in 6a7f09d |
| IP and MAC addresses, the machine id, the boot id, the container id, the host's home directories | 0 | — |
| IPv4-like strings | 5 | small numbers: versions and fixtures |
| email-like strings | 1 | the placeholder in ISOLATION.md's list of placeholder domains, as in §8.2 |
| the model server's name | 170, in 21 files | the provider's name in model ids, in the pre-batch validation transcripts. It names the model, not this machine, and is in 929 files of 6a7f09d |
| files under `loop/heldout/` other than BRIEF.md | 3 | as in §8.2 |

**Checks before pushing:**
- `git rev-parse loop-confirmatory-final^` gives 6a7f09d;
- `git ls-remote origin refs/heads/loop-public` still gives 6a7f09d;
- `git log --format='%an %ae %cn %ce' 6a7f09d..loop-confirmatory-final | sort -u` shows only
  the neutral identity.

**The push**, authorized on these conditions:

```
git push origin loop-confirmatory-final:refs/heads/loop-public
```

It fast-forwards the published `loop-public` by the one audited commit, and pushes no other
branch, no tag and no private ref. `loop-research` is never pushed.
