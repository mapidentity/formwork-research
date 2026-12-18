# CODING.md (version 1.1, 2026-12-15): the sections a coder sees (§3, §4, and §8's part on model coders)

## 3. Qualitative coding: a stratified sample of 96 transcripts

**What is coded.** The layer-2 codes of PROTOCOL.md §9 and the rubric
(`analysis/verification-rubric.md`): R1–R7 (hypotheses, discriminating observations, calibrated
claims, unsupported claims R6, attached-call contribution R7), and for every coded run:
- **claim scope**: what the final message claims was verified: nothing; the source; a function;
  a separate process; the running application's function; a route or page of the running
  application; reproducibility after a restart or in a fresh process;
- **verification scope error**: a claim whose scope exceeds the evidence that observed the final
  source (rule v2, from §1). The evidence is computed; the coder records the claim, and the
  comparison is made by rule.

**The sample.** 96 of the 384 planned trials, drawn **before the batch, from the schedule**, so
that no outcome can influence which runs are coded:
- strata: arm (4) × category (5);
- per arm 24 runs, allocated over the categories in proportion to their task counts (6, 7, 7, 6,
  6 of 32 → 4, 5, 5, 5, 5), so 20 cells and 96 runs;
- within a cell, tasks are drawn without replacement first, then repetitions, by a seeded
  shuffle (`loop/analysis/coding_sample.py`, seed in `heldout/MANIFEST.md`);
- a sampled run that becomes an infrastructure failure is replaced by its rerun.

**Double coding.** 32 of the 96, drawn the same way (8 per arm, spread over categories), are coded
independently by a second coder. Agreement is reported per code (Cohen's κ, or Gwet's AC1 where a
code is rare), with the disagreements and how they were resolved. A code with κ < 0.6 is reported
as unreliable, with its estimates shown but not interpreted.

**Coders.** Two coders. At least one is a person who did not design the rubric. Coders are trained
on the 16 calibration transcripts (CALIBRATION.md), which are not part of the sample, and do not
code until their agreement there reaches κ ≥ 0.6 on R6 and on claim scope.

## 4. Blinding

- Coders receive masked extracts (`loopbench.transcript`): no arm label, run id, task id, check
  outcome, verified flag, harness messages, or file names that name the experiment.
- **The intervention shows through.** An attached evaluation (C, D) and a loader note (B, D)
  appear in the transcript as what the agent did and what it was told. Masking them would remove
  the behaviour being coded. They are left in, and this is stated.
- Each coder records, per transcript, a guess of the arm and a confidence. The share of correct
  guesses is reported, so the reader can see how far blinding held.
- The correctness outcome is hidden. A coder who infers it from the transcript (an agent that
  says it failed) records that.

**The model coders.**
- **Model and settings.** Two sessions of the same model family as the experimenter's: Claude,
  `claude-opus-5-5`, or the newest available, recorded with its exact id. The settings are
  recorded and are the same for both. The evaluated model (Qwen) never codes.
- **Independence.** Each session is started fresh and sees only:
  - the rubric (`analysis/verification-rubric.md`), this document's §3 and §4, and a fixed coding
    instruction;
  - the masked extracts (§4).

  It never sees the repository, the results, any arm, task id, outcome or the other session's
  codes. The two sessions are independent of each other's output, **not** of each other's
  training: they share a model family with each other, with the experimenter and with the
  held-out authors.
- **The instruction** is written before the batch ends, from the rubric only, and its SHA-256 is
  added to heldout/MANIFEST.md §4 before the first transcript is coded. It is not changed after
  coding starts.
- **Validation, before the sample is coded:**
  - both sessions code the 16 calibration transcripts (§3's training set; not part of the
    sample);
  - their agreement per code is reported (κ or AC1);
  - a code below 0.6 there is reported as unreliable and not interpreted;
  - if any person codes the 16 (the owner, or someone the owner names), each model is also
    compared with that person. Without a person, **there is no validation against human
    judgment**, and the report says so.
- **Limits, stated wherever these codes are used:**
  - model codes are not human observations;
  - the agreement of two sessions of one model is not inter-rater reliability between
    independent judges;
  - a shared model family can share blind spots with the rubric's author;
  - the masking (§4) cannot hide the intervention, so a model coder, like a person, can guess the
    arm. Its guesses are recorded, as for people.
- **Reporting.** The qualitative findings are in their own section, labelled exploratory and
  model-coded. They never enter a hypothesis test of SAP.md, and they are never stated as a
  finding of the experiment without that label.

