# Harness scenario scripts

Scripted checks of the benchmark harness's tool configurations, run by hand during development
(no model involved; they print tool results, which were read). They call the tools of a
configuration directly on a sandboxed copy of a task, as worker 9 (`agent9`), so they need root
and the benchmark's sandbox set-up. Run from `bench/`: `bb test/scenarios/<script> [config]`.

| script | what it exercises |
|---|---|
| `test_checked.clj`, `test_v2.clj` | checks after edits: repair, refusal, lint delta, several edits to one file in one turn, shell edits |
| `test_repl.clj`, `test_repl_stdio.clj`, `test_repl_tools.clj` | the evaluation server: reload of changed namespaces, output capture, errors with data, timeouts, restart |
| `test_struct.clj` | outline, form replacement and insertion |
| `test_guard.clj`, `test_guard2.clj`, `test_hang.clj` | the JVM guard and the hang watchdog: stalled, spinning and sleeping tests and evaluations |
| `test_verify.clj` | automatic verification: the 11-step scenario of the journal (first run, delta, no change, load error, the agent's own run, subset runs, all green) |
