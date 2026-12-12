# Releasing formwork

`main` is what users get: Pi installs follow it (unless pinned), and the Claude Code plugin
updates when the version number changes. Work happens on branches; `main` receives finished
changes.

## Checklist

1. **Tests**, on a machine with Babashka, clj-kondo and cljfmt (`formwork setup`):
   ```sh
   bb test && bb test:integration && bb test:pi
   clj-kondo --lint src test
   ```
   `bb test:pi` needs Node.js and Pi installed (`PI_PACKAGE` points at Pi's package if npm
   cannot find it).
   CI (`.github/workflows/test.yml`) runs the unit and end-to-end tests on Linux and macOS on
   every push. It had not run when this was written; macOS support should be claimed only once
   it passes there.
2. **Version**: the same number in `resources/formwork/VERSION`, `package.json` and
   `.claude-plugin/plugin.json` (`test/formwork/package_test.clj` checks this). Claude Code
   installs an update only when this number changes.
3. **CHANGELOG.md**: the section for the version, with the date.
4. **Overhead** (optional, when hooks or the snapshot changed): `bb test/perf/overhead.clj`;
   compare with `docs/DESIGN.md` §6.
5. **Plugin**: `claude plugin validate .` passes.
6. **Tag** the release commit `vX.Y.Z` and push the tag with the commit. Pinned installs use
   the tag: `pi install git:github.com/mapidentity/formwork@vX.Y.Z`,
   `claude plugin marketplace add mapidentity/formwork#vX.Y.Z`.

## Before the first public release

- **License.** There is none yet. The Claude Code plugin directory refuses plugins without one,
  and without one nobody may legally use or change the code. formwork vendors nothing: clj-kondo,
  cljfmt and Babashka (EPL-1.0) and zprint, rewrite-clj and cheshire (MIT) are fetched or
  provided at run time, so any common license fits. Add `LICENSE` and `"license"` (an SPDX id) to
  `.claude-plugin/plugin.json` and `package.json`. The delimiter inference implements the idea of
  parinfer's indent mode (Shaun Lebron, MIT) without its code; credit it in the README.
- **Repositories**: see `MIGRATION.md` in formwork-research.
