# Publication audit and the publication-safe branch

Status: 2026-12-14, brief "Pilot review" §12 (deliverable 16); §1, §3 and §7 updated 2026-12-15 for
the brief "Final research preparation" §12. **Nothing is pushed.** The branch
`loop-research` stays local. A separate branch, `loop-public`, is prepared for review (owner
decision O8). Counts only: this document names no sensitive value.

## 1. What was audited

`loop/scripts/publication_audit.py` scans everything a push would send beyond `main`:
- every blob added by any commit, not only those in the final tree;
- every commit's author, committer and message.

It looks for:

| category | how |
|---|---|
| credentials | the model key, read from the root-only key file and `models.json`, compared in memory |
| private names and terms | a root-only list outside the repository (`/root/.config/loopbench/private-terms`): the owner's contact address and three private words |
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
| paths into root's home, the scratchpad | 19, 6 | agents' commands (`ls /root/.cache/ms-playwright`, `find /root/.m2`); a substrate's compose file; the scripts' own patterns | kept: tool-call arguments are never changed (§6) |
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
