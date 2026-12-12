# Changelog

## 1.0.0 — unreleased

The first stable release. Compared with 0.1.0 (the research version, tagged in the combined
research repository):

**Distribution**
- The repository holds the product only, with formwork at its root: the Pi package
  (`package.json`), the Claude Code plugin and marketplace (`.claude-plugin/`, `hooks/`,
  `commands/`), the launcher (`bin/formwork`). The research moved to
  [formwork-research](https://github.com/mapidentity/formwork-research).
- One version number for formwork, the Pi package and the plugin (`formwork version`).
- Babashka is the only requirement; `formwork setup` is the only command that downloads.
- `bin/formwork` is plain POSIX `sh`. Without Babashka it tells you once per session in a
  Clojure project and never blocks a hook.
- Pi: `/formwork [doctor|setup|trust|config|version]`; the extension starts Babashka directly
  and reads its settings again at every prompt. Claude Code: `/formwork:doctor`,
  `/formwork:setup`, `/formwork:trust`, and `formwork` on the agent's `PATH`.
- At session start formwork tells you, once per project, what keeps it from working.

**Safety**
- Automatic verification requested by a project's `.formwork.edn` needs `formwork trust`: a
  cloned repository cannot make your hooks run its commands.
- `.cljfmt.clj` is read without `#=` evaluation; the JVM REPL server reads requests as EDN.
- formwork's own tools act only inside the repository (or project) they run in.
- Repairs and formatting are written only if the file still holds the text that was checked;
  links stay links and permissions are kept.
- State is written atomically and locked per project; damaged or unwritable state is ignored.
- Test commands are stopped with all their child processes at the deadline (and when formwork
  itself is stopped); their output is capped.
- Nested git repositories are left alone; `node_modules`, `target` and caches are skipped.

**Diagnostics**
- A missing or extra string quote is located where the quotes stop pairing up, not where the
  reader gave up; a regex that does not compile is located. The measured clj-kondo filter stays
  the default.
- `formwork check` uses the configured lint settings.

**Performance**
- A hook outside a Clojure project returns in about 25 ms. Checks no longer re-read the whole
  project: in a 2,500-file project an edit check went from 2.4 s to 0.17 s, a session start
  from 36 s to under 1 s (the first analysis runs in the background).

**Removed**
- The stdio mode of the REPL servers, `replace-sexp`, the `:tiers`/`:levels` option names, the
  old Pi extension.

Exit status 3 now means "formwork itself failed" (it was 2, the usage-error status).
