# Splitting the product from the research

Status: **prepared locally, not executed.** Every step that changes GitHub needs the owner's
approval. Nothing below deletes anything or force-pushes.

Goal: `mapidentity/formwork` holds the product (what is needed to install, run, understand and
maintain formwork); `mapidentity/formwork-research` holds the research with its complete history,
so every number in the report stays reproducible from the code that produced it. The installation
URL `github.com/mapidentity/formwork` must keep working for everyone who already installed.

## Where things are now

| | |
|---|---|
| `github.com/mapidentity/formwork`, `main` | 5c28815: research and product in one tree (formwork in `formwork/`, the Pi and Claude Code packaging at the root) |
| tag `v0.1.0` | 39f5e8e, the research-era package (before the project-first refactor) |
| local branch `product` (worktree `release/`, not pushed) | 5c28815 + 13 commits: formwork at the repository root, research removed from the tree; release 1.0.0 except for the license |
| local `main` | 5c28815 + one commit: this file and a pointer in `README.md` |

A clone of `main` is 22.2 MB (the research results are in the history); the product is 0.5 MB.
Pi clones the whole history on install and keeps it. Claude Code clones shallowly (about 200 KB),
so it is hardly affected either way.

## Options

**A. Fast-forward.** Copy the repository to a new `formwork-research` (`git push --mirror`), then
move `formwork`'s `main` forward to `product`. No history changes; `product` descends from the
published `main`.
- Existing installs: Pi follows (`5c28815 → product`), pinned `@v0.1.0` installs stay, Claude Code
  updates from 0.1.0 to 1.0.0 **[tested, below]**.
- Every new Pi install still downloads 22 MB of research history; the product repository keeps
  the research's files reachable in its history for good.

**B. Rename, then a new product repository (recommended).** Rename `formwork` to
`formwork-research` on GitHub, then create a new, empty `mapidentity/formwork` and push a
product-only history to it: the commits of `product`, filtered to the product's files (39 commits;
the research-era commits keep only `formwork/` and the packaging files).
- Nothing is deleted or rewritten in place: the renamed repository keeps every commit id, the
  original `v0.1.0`, issues, stars and settings. GitHub's redirect from the old name is replaced
  by the new repository, so `github.com/mapidentity/formwork` is the product **[GitHub's
  documented behaviour; not tested here]**.
- Existing installs: Pi follows to the new history (it fetches and resets), pinned installs stay,
  Claude Code updates to 1.0.0 **[tested, below]**. A *new* `@v0.1.0` install gets the filtered
  equivalent of v0.1.0 (same `formwork/` and `package.json`, new commit id) and works **[tested]**.
- A new Pi install downloads 257 KB.
- Cost: the new repository's commit ids differ from the old ones (a fork or a local clone of the
  old `formwork` would see unrelated history); issues and stars stay with the research
  repository. Both are close to nothing so soon after publishing, and grow with time.

**C. Force-push the filtered history over `formwork`.** The same result for users as B, but it
replaces published history in place, and the research repository would have to be created from a
copy first. Rejected: B gets the same result without destroying anything.

Recommendation: **B**, now, before the first stable release makes the old history more widely
used. A is the fallback if the rename is unwanted: safe, at the price of the clone size.

## Tested **[tested, 2026-12-12]**

A local git server (smart HTTP) held the published state (`main` = 5c28815, `v0.1.0`). Two
sandbox users with a home path containing a space installed from it: Pi 1.9.1 unpinned for the
user and pinned `@v0.1.0` for a project; Claude Code 2.1.346 marketplace and plugin. Then the
server was changed as each option would, and everything updated:

| | A (fast-forward) | B/C (filtered history at the same URL) |
|---|---|---|
| Pi, unpinned: `pi update --extensions` | 5c28815 → product tip; launcher prints `formwork 1.0.0` | 5c28815 → filtered tip (same tree, verified) |
| Pi, pinned `@v0.1.0` | stays at 39f5e8e | stays at 39f5e8e |
| Claude Code: `marketplace update`, `plugin update` | 0.1.0 → 1.0.0; the hook repairs a file | 0.1.0 → 1.0.0 |
| fresh clone | 22.2 MB | 257 KB |
| fresh `@v0.1.0` | 39f5e8e | filtered 0424092: package and launcher present |

Existing Pi clones keep their old objects (23 MB) until reinstalled.

## Steps for B

On GitHub (owner):
1. Settings → rename `mapidentity/formwork` to `mapidentity/formwork-research`.
2. Create an empty `mapidentity/formwork` (no README, no license: they come with the push).

Locally (from this checkout; `git-filter-repo` 2.47 or newer):
```sh
git clone --no-local --bare . /tmp/formwork-product.git
cd /tmp/formwork-product.git
git update-ref refs/heads/main refs/heads/product && git update-ref -d refs/heads/product
git filter-repo --force \
  --path formwork/ --path package.json --path .claude-plugin/ --path hooks/ --path .gitignore \
  --path README.md --path bb.edn --path bin/ --path src/ --path resources/ --path test/ \
  --path adapters/ --path docs/ --path commands/ --path .clj-kondo/ \
  --path CHANGELOG.md --path SECURITY.md --path RELEASING.md --path LICENSE
# check: the filtered tip has the product's tree, and no secrets
test "$(git rev-parse main^{tree})" = "$(git -C /workspace rev-parse product^{tree})" && echo same tree
git remote add origin https://github.com/mapidentity/formwork.git
git push origin main v0.1.0      # then, after tagging the release: git push origin v1.0.0
```

Research repository:
```sh
git remote set-url origin https://github.com/mapidentity/formwork-research.git
git push origin main             # this file and the README pointer
```

Then: install from GitHub once with each harness (`pi install git:github.com/mapidentity/formwork`,
`claude plugin marketplace add mapidentity/formwork`) and run `formwork doctor`.

## What stays where

| | product (`formwork`) | research (`formwork-research`) |
|---|---|---|
| formwork's code, tests, packaging, docs | yes (the root) | the research-era copy in `formwork/`, as the experiments used it |
| report, journal, results, benchmarks, harness runs, training pipeline, prior-art notes | links only | yes, unchanged |
| history | the product's commits | everything, with the original commit ids and `v0.1.0` |

The product's `docs/DESIGN.md` refers to research files by their path in the research repository.
