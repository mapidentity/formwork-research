# The separation of formwork from this research repository

On 2026-12-12 the repository that held both the research and the formwork package was split:

| | before | after |
|---|---|---|
| `github.com/mapidentity/formwork-research` | — | **this repository**: the repository previously named `mapidentity/formwork`, renamed. Every commit id, the tag `v0.1.0` and all research material are unchanged |
| `github.com/mapidentity/formwork` | research and package in one tree (`main` at `5c28815`) | a **new repository** with a product-only history, starting at formwork 0.2.0 |

## Why

The research and the product have different readers, licenses and lifecycles. In one
repository, everyone who installed formwork downloaded 22 MB (about 215 MB on disk: the history
and the results) to get 0.5 MB of tool; an installation of 0.2.0 is under 1 MB. The product repository now holds what is needed to install,
run, test and maintain formwork. This repository keeps everything needed to understand and
reproduce the research, unchanged.

Creating the new repository under the old name ended GitHub's redirect from
`mapidentity/formwork` to this one. That was intended: the installation URL
`github.com/mapidentity/formwork` now leads to the product.

## Where the versions are

| version | where |
|---|---|
| the research-era prototype, as the experiments ran it | `formwork/` in this repository; each run in `results/` records its commit |
| formwork 0.1.0, the packaged research-era prototype | tag `v0.1.0` here (commit `39f5e8e`) |
| the last combined state (`main` of the old repository) | commit `5c28815` here |
| the release preparation: project-first refactor, hardening, documentation | branch `product-preparation` here (from `5c28815` to the tree the product started from) |
| formwork 0.2.0 and later | [mapidentity/formwork](https://github.com/mapidentity/formwork), tag [`v0.2.0`](https://github.com/mapidentity/formwork/tree/v0.2.0) |

The Pi package and Claude Code plugin files at this repository's root (`package.json`,
`.claude-plugin/`, `hooks/`) stay, because the research-era harness scripts
(`formwork/test/harness/`) package the prototype from them. Installing from this repository
therefore installs the **historical prototype**, not the product. That is useful only to
reproduce the research, for example `pi install git:github.com/mapidentity/formwork-research@v0.1.0`.

## For people who installed formwork before the split

The product's [migration guide](https://github.com/mapidentity/formwork/blob/main/docs/migration.md)
covers the steps:
- remove the research-era installation;
- install the standalone product;
- clear stale package checkouts;
- update configuration that named the old paths.

## How the separation was checked

- **History preserved.** Before the new repository was created, this repository's history was
  checked on GitHub: 152 commits on `main`, `v0.1.0` at `39f5e8e`, a clean `git fsck` of a
  fresh mirror. A local bundle of all refs was kept as well.
- **Existing installs follow.** On a local git server, Pi and Claude Code installs made from
  the old combined repository were updated to a product-only history served under the same URL:
  - Pi resets its checkout to the new history;
  - pinned installs stay where they are;
  - Claude Code updates when the version number changes.

  A clean reinstall reclaims the space the old history takes in an existing Pi checkout.
- **Audit.** The whole history was reviewed for credentials and personal data, and the
  licensing of every part was recorded ([LICENSE.md](LICENSE.md)).
